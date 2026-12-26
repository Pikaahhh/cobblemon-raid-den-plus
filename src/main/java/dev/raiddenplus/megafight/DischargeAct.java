package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Mega Manectric's Discharge: a dome of lightning all round it, as far as was marked, that goes with it as it walks at a trainer. */
final class DischargeAct extends GuardAct {
    static final int CHARGES = 1;
    static final int FIELD = 2;
    static final int OUT = 3;
    static final int SEEK = 4;
    private static final double ROOM = 4;
    private static final double BACKS = 0.34;
    private static final int BACK = 40;
    static final int WARNS = 64;
    static final int LASTS = 170;
    static final int GOES = 12;
    static final double HURTS = 7;
    private static final double PARTNER = 1.8;
    private static final double LENIENT = 0.3;
    static final int EVERY = 14;
    static final double WALKS = 0.1;
    private static final double NEAR = 3;
    private static final double OFF_THEM = 1.5;

    private Shot field;
    private @Nullable Fighter after;

    DischargeAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = SEEK;
    }

    private void begins() {
        phase = CHARGES;
        age = 0;
        fight.bigStarted();
        fight.bossRoars();
        says(move);
        charges(move);
        poses("discharge", MegaActs.CLOSE, 0, WARNS);
        shows(WARNS);
    }

    private double wide() {
        return FieldShape.field(fight.wallRadius);
    }

    private void shows(int ticks) {
        tell(phase, onFloor(boss.entity.position()), Vec3.ZERO, wide(), ticks, 0, 0);
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case SEEK -> {
                Vec3 who = nearest();
                boolean there = who == null || stepsTo(roomFrom(who, front() + ROOM), who, BACKS);
                if (there && faced() || age >= BACK) begins();
            }
            case CHARGES -> {
                faces();
                if (age < WARNS) return false;
                phase = FIELD;
                age = 0;
                releases(move, boss.centre());
                sound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, 0.7, 1.1);
                struck("discharge", MegaFightAnims.RELEASE_SPECIAL);
                field = hit(use(move, PARTNER), onFloor(boss.entity.position()).add(0, 0.5, 0), Vec3.ZERO, wide() - LENIENT, LASTS, HURTS);
                field.repeatEvery = EVERY;
                field.soft = true;
                shows(LASTS);
            }
            case FIELD -> {
                if (after == null || fight.standing(after) == null || age % 60 == 0) after = target();
                Vec3 to = after == null ? null : fight.standing(after);
                Vec3 at = boss.entity.position();
                if (age < 16 || to == null || to.subtract(at).horizontalDistance() < Math.max(NEAR, front() + OFF_THEM)) {
                    boss.stand(to, 0.05, fight.tick);
                } else {
                    walked(to, WALKS, LASTS);
                }
                field.pos = onFloor(boss.entity.position()).add(0, 0.5, 0);
                if (age % 26 == 0) sound(boss.centre(), MegaFightSounds.release(move, true), 0.5, 1.1);
                if (age < LASTS) {
                    if (age % 2 == 0) shows(LASTS);
                    return false;
                }
                stopHits();
                phase = OUT;
                age = 0;
                shows(GOES);
            }
            default -> {
                faces();
                if (age < GOES) return false;
                drop();
                return true;
            }
        }
        return false;
    }
}
