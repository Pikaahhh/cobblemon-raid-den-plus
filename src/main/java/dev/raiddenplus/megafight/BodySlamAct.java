package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mega Golurk's Body Slam. */
final class BodySlamAct extends LeapAct {
    static final int READY = 1;
    static final int RISE = 2;
    static final int HANG = 3;
    static final int FALL = 4;
    static final int DOWN = 5;
    static final int READIES = 18;
    static final int RISES = 24;
    static final int LEAST = 24;
    static final int MOST = 100;
    static final int FALLS = 17;
    static final int STAYS = 40;
    private static final int STRIKES = 24;
    private static final int BEFORE = STRIKES - FALLS;
    static final int DROPS = 6;
    static final int LANDS = 13;
    static final double HIGH = 20;
    static final double FAR = 0.55;
    static final double FAST = 0.34;
    static final double NEAR = 0.6;
    static final double WIDE = 3.2;
    static final double TRAINER = 70;
    private static final double PARTNER = 1.6;
    static final int HITS = 2;

    private Vec3 spot;
    private int caught;

    BodySlamAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        spot = onFloor(boss.entity.position());
        begin(READY);
    }

    @Override
    boolean away() {
        return phase == RISE && age > 6 || phase == HANG || phase == FALL && age < LANDS;
    }

    @Override
    void begun() {
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.bossRoars();
                fight.pose(boss, "bodyslam_rise", -1);
                tell(READY, spot, Vec3.ZERO, WIDE, READIES, 0, 0);
            }
            case RISE -> {
                spot = onFloor(from);
                looks(true, -1, spot, WIDE, 1);
                puff(spot);
                charges();
                tell(RISE, spot, Vec3.ZERO, WIDE, RISES, GROUND, 0);
            }
            case HANG -> tell(HANG, spot, Vec3.ZERO, WIDE, MOST, GROUND, 0);
            case FALL -> {
                fight.pose(boss, "bodyslam", -1);
                looks(true, -1, spot, WIDE, FALLS);
                sound(spot.add(0, 2, 0), MegaFightSounds.charge(move, true));
                tell(FALL, spot, Vec3.ZERO, WIDE, FALLS, GROUND, 0);
            }
            case DOWN -> {
                land(spot);
                says();
                strike(spot, WIDE, TRAINER, 0, HITS, 0);
                shows(MegaFightNet.FX_SHOT, true, 0, spot.add(0, 0.5, 0), WIDE, 8);
                releases(spot);
                sound(spot, MegaFightSounds.BOSS_BIG_RELEASE);
                tell(DOWN, spot, Vec3.ZERO, WIDE, STAYS, 0, 0);
            }
            default -> {
            }
        }
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case READY -> {
                stand(where());
                if (age >= READIES) begin(RISE);
            }
            case RISE -> {
                fly(spot.add(0, HIGH * Math.pow(age / (double) RISES, 1.6), 0));
                if (age >= RISES) begin(HANG);
            }
            case HANG -> {
                Vec3 at = under();
                if (at != null) {
                    spot = towards(spot, at, flat(spot, at) > 4 ? FAR : FAST);
                    boss.turnTo(at, 3);
                }
                fly(spot.add(0, HIGH, 0));
                if (caught == 0 && (at == null || age >= MOST - BEFORE || age >= LEAST && flat(spot, at) < NEAR)) {
                    caught = age;
                    fight.pose(boss, "bodyslam", MegaFightAnims.RELEASE_PHYSICAL, -1);
                }
                if (caught > 0 && age >= caught + BEFORE) begin(FALL);
            }
            case FALL -> {
                double k = Mth.clamp((age - DROPS) / (double) (LANDS - DROPS), 0, 1);
                if (k < 1) {
                    fly(spot.add(0, HIGH * (1 - k * k), 0));
                } else {
                    land(spot);
                }
                if (age >= FALLS) begin(DOWN);
            }
            case DOWN -> {
                stand(null);
                if (age >= STAYS) {
                    drop();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return switch (phase) {
            case HANG -> List.of(ring(spot, WIDE, 0, 0));
            case FALL -> List.of(ring(spot, WIDE, age, FALLS));
            default -> List.of();
        };
    }
}
