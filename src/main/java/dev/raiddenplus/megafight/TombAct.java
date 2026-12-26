package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Mega Diancie's Rock Tomb. */
final class TombAct extends GuardAct {
    static final int WARN = 1;
    static final int SHUT = 2;
    static final int STORM = 3;
    static final int GONE = 4;
    static final int WARNS = 42;
    static final int FALLS = 14;
    static final int GATHERS = 28;
    static final int FLIES = 12;
    static final int STAYS = 12;
    static final double OUT = 3.45;
    static final double HALF = 0.62;
    static final double SHUTS = OUT - HALF - 0.3;
    static final int ROCKS = 18;
    static final double HIGH = 2;
    private static final double HURTS = 33;
    private static final double ABOVE = 13;

    private final @Nullable Fighter aim;
    private final Vec3 at;
    private final ZaMoves.Move storm;
    private final MoveAction second;
    private final List<Integer> stand = new ArrayList<>();
    private boolean shut;
    private final int[] stormIds = new int[ASIDE.length];
    private static final double[][] ASIDE = {{0, 0, 2}, {1.9, 0.5, 1.4}, {-1.7, -0.9, 1.4}, {0.3, 1.9, 1.2}};

    TombAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        ZaMoves.Move own = ZaMoves.forBoss("diamondstorm");
        storm = own != null ? own : move;
        second = new MoveAction(boss, storm, -1, null, null, fight.tick, MoveAction.Placement.FLYING);
        second.zaFull = true;
        aim = target();
        Vec3 p = aim == null ? null : fight.standing(aim);
        at = p == null ? middle() : fight.inside(p, 0.5);
        if (p == null) return;
        phase = WARN;
        fight.bigStarted();
        says(move);
        charges(move);
        poses("rocktomb", MegaActs.FIRED, FALLS, WARNS - FALLS);
        tell(WARN, at, Vec3.ZERO, OUT, WARNS, 0, 0);
    }

    @Override
    boolean step() {
        if (aim == null || phase == OFF) return true;
        age++;
        boss.stand(at, 0.05, fight.tick);
        switch (phase) {
            case WARN -> {
                if (age == WARNS - FALLS) releases(move, at);
                if (age >= WARNS) land();
            }
            case SHUT -> {
                if (age >= GATHERS) throwStorm();
            }
            case STORM -> {
                if (age >= FLIES) stormLands();
            }
            default -> {
                if (age >= STAYS) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private void land() {
        for (int i = 0; i < ROCKS; i++) {
            double turn = GuardShape.rockTurn(i);
            stand.add(fight.solids.add(at.add(Math.cos(turn) * OUT, 0, Math.sin(turn) * OUT), HALF, GuardShape.rockHigh(i)));
        }
        sound(at, MegaFightSounds.impact(move, true), 1, 0.9);
        Vec3 p = fight.standing(aim);
        shut = p != null && flat(p) < SHUTS;
        phase = shut ? SHUT : GONE;
        age = 0;
        Vec3 to = boss.entity.position().subtract(at).multiply(1, 0, 1).normalize();
        tell(phase, at, to, OUT, shut ? GATHERS : STAYS, 0, 0);
        if (!shut) return;
        charges(storm);
        poses("diamondstorm", MegaActs.THROWN, 0, GATHERS);
    }

    private double flat(Vec3 p) {
        return Math.hypot(p.x - at.x, p.z - at.z);
    }

    private int who() {
        ServerPlayer p = fight.player(aim);
        return p == null ? -1 : p.getId();
    }

    private void throwStorm() {
        phase = STORM;
        age = 0;
        Vec3 p = fight.standing(aim);
        Vec3 to = (p == null || flat(p) > SHUTS ? at : p).add(0, 1, 0);
        Vec3 from = to.add(boss.forward().scale(-0.6)).add(0, ABOVE, 0);
        says(storm);
        releases(storm, from);
        fight.fx(MegaFightNet.FX_CHARGE, second, who(), from, Vec3.ZERO, 2, 1, MegaFightNet.FX_FULL, 0);
        fight.fx(MegaFightNet.FX_RELEASE, second, who(), to, Vec3.ZERO, 2, FLIES, MegaFightNet.FX_FULL, 0);
        for (int i = 0; i < ASIDE.length; i++) {
            Vec3 off = new Vec3(ASIDE[i][0], 0, ASIDE[i][1]);
            stormIds[i] = new Shot(second, storm.attacks().getFirst(), storm.attacks().getFirst().bullets().getFirst(), from, Vec3.ZERO,
                    fight.tick, 2).id;
            fight.fx(MegaFightNet.FX_SHOT, second, stormIds[i], from.add(off), to.subtract(from).scale(1.0 / FLIES), ASIDE[i][2], FLIES,
                    MegaFightNet.FX_FULL, 0);
        }
    }

    private void stormLands() {
        Vec3 p = fight.standing(aim);
        for (int id : stormIds) {
            fight.fx(MegaFightNet.FX_SHOT_END, second, id, (p == null ? at : p).add(0, 1, 0), Vec3.ZERO, 0, 0, MegaFightNet.FX_FULL, 0);
        }
        if (p != null && flat(p) < SHUTS + 0.6) {
            aim.invulnerableUntil = Math.min(aim.invulnerableUntil, fight.tick);
            fight.hurtTrainer(aim, second, HURTS, boss.entity.position(), false, 0.2);
        }
        phase = GONE;
        age = 0;
        tell(GONE, at, Vec3.ZERO, OUT, STAYS, 0, 0);
    }

    @Override
    void drop() {
        if (!stand.isEmpty()) sound(at.add(0, 1, 0), SoundEvents.DRIPSTONE_BLOCK_BREAK, 1.2, 0.7);
        fight.solids.remove(stand);
        stand.clear();
        super.drop();
    }
}
