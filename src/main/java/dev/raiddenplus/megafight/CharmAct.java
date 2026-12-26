package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

/** Mega Lopunny's Charm, beside its attacks: a large heart drifts after each trainer, slower than they run. */
final class CharmAct extends MindAct {
    static final int BLOWS = 1;
    static final int CHARMED = 2;
    static final int WINDS = 18;
    static final int LASTS = 150;
    static final int FADES = 20;
    static final double SPEED = 0.22;
    static final double BENDS = 2.4;
    static final double WIDE = 0.8;
    static final double HIGH = 1.1;
    static final int CHARMS = 600;
    static final double LEFT = 0.75;

    private final MindDrifts hearts;

    CharmAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        hearts = new MindDrifts(this, WIDE, HIGH, false, this::charms);
        charges(move);
        fight.pose(boss, "charm", MegaFightAnims.STATUS);
        begins(BLOWS, boss.entity.position(), Vec3.ZERO, 0, WINDS, 0, 0);
    }

    private boolean charms(Fighter f, Combatant pokemon) {
        f.ails.weaken(fight.tick, CHARMS, LEFT);
        Vec3 at = fight.standing(f);
        sound(at, MegaFightSounds.impact(move, true), 1, 1);
        on(CHARMED, fight.player(f).getId(), at, CHARMS);
        return true;
    }

    @Override
    boolean step() {
        age++;
        if (age < WINDS) return false;
        if (age == WINDS) {
            says(move);
            releases(move, boss.centre());
            Vec3 from = boss.entity.position();
            for (Fighter f : fight.fighters.values()) {
                Vec3 p = fight.standing(f);
                if (p == null) continue;
                Vec3 way = towards(from, p);
                hearts.send(from.add(way.scale(boss.halfWidth() + 0.4)), way, SPEED, BENDS, LASTS, FADES, f, false);
            }
        }
        hearts.tick();
        if (!hearts.none()) return false;
        drop();
        return true;
    }

    @Override
    void drop() {
        hearts.clear();
        super.drop();
    }
}
