package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Chesnaught's Leech Seed, beside its attacks. */
final class SeedAct extends GuardAct {
    static final int THROW = 1;
    static final int GROW = 2;
    static final int WITHER = 3;
    static final int FEEDS = 4;
    static final int FLIES = 28;
    static final int STAYS = 320;
    static final int WITHERS = 30;
    static final int MANY = 11;
    static final double WIDE = 3.8;
    static final double APART = 1.2;
    private static final double HEALS = 0.0008;
    private static final double OF_LOST = 0.4;
    private static final int EVERY = 10;

    private final List<Vec3> spots = new ArrayList<>();
    private final double had;
    private double healed;

    SeedAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        had = boss.hp;
        phase = THROW;
        picks();
        says(move);
        releases(move, boss.centre());
        poses("leechseed", MegaActs.THROWN, 0, 6);
        shows(THROW, FLIES);
    }

    private void picks() {
        for (Fighter f : fight.fighters.values()) {
            Combatant c = f.active();
            if (c == null || spots.size() >= MANY - 1) continue;
            double turn = fight.random.nextDouble() * Math.PI * 2;
            fits(c.entity.position().add(Math.cos(turn) * 1.2, 0, Math.sin(turn) * 1.2));
        }
        for (int tries = 0; tries < 600 && spots.size() < MANY; tries++) {
            double turn = fight.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(fight.random.nextDouble()) * (fight.wallRadius - WIDE - 2);
            fits(fight.wallCentre.add(Math.cos(turn) * out, 0, Math.sin(turn) * out));
        }
    }

    private void fits(Vec3 at) {
        Vec3 in = fight.inside(at, WIDE);
        for (Vec3 o : spots) {
            if (Math.hypot(o.x - in.x, o.z - in.z) < 2 * WIDE + APART) return;
        }
        spots.add(in);
    }

    private void shows(int step, int ticks) {
        for (int i = 0; i < spots.size(); i++) {
            tell(step, spots.get(i), boss.centre(), WIDE, ticks, i, 0);
        }
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case THROW -> {
                if (age < FLIES) return false;
                phase = GROW;
                age = 0;
                for (Vec3 at : spots) {
                    sound(at, MegaFightSounds.impact(move, true), 0.5, 1);
                }
                shows(GROW, STAYS);
            }
            case GROW -> {
                if (age % EVERY == 0) feeds();
                if (age < STAYS) return false;
                phase = WITHER;
                age = 0;
                shows(WITHER, WITHERS);
            }
            default -> {
                if (age < WITHERS) return false;
                drop();
                return true;
            }
        }
        return false;
    }

    private void feeds() {
        double most = Math.max(0, (had - boss.hp + healed) / boss.maxHp) * OF_LOST - healed / boss.maxHp;
        double share = Math.min(HEALS * EVERY / 20, most);
        if (share <= 0) return;
        boolean any = false;
        for (Fighter f : fight.fighters.values()) {
            Combatant c = f.active();
            if (c == null) continue;
            Vec3 p = c.entity.position();
            for (Vec3 at : spots) {
                if (GuardShape.seeded(Math.hypot(p.x - at.x, p.z - at.z), c.halfWidth()) && p.y < at.y + 2.5) {
                    any = true;
                    tell(FEEDS, c.centre(), boss.centre(), 0, EVERY, 0, c.entity.getId());
                    break;
                }
            }
        }
        if (!any) return;
        double before = boss.hp;
        fight.bossHeals(share);
        healed += boss.hp - before;
    }
}
