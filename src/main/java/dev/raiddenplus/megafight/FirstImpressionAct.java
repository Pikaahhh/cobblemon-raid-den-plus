package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Mega Golisopod's First Impression, the first thing it does in a fight. */
final class FirstImpressionAct extends LeapAct {
    static final int CALM = 1;
    static final int WARN = 2;
    static final int DASH = 3;
    static final int END = 4;
    static final int CALMS = 30;
    static final int WARNS = 60;
    static final int FIXED = 22;
    static final int ENDS = 30;
    static final double FAST = 1.6;
    private static final int EASE = 2;
    static final double WIDE = 1.7;
    static final double PAST = 5;
    static final double SHORTEST = 10;
    static final double TRAINER = 100;
    private static final double PARTNER = 1.8;

    private Vec3 way = Vec3.ZERO;
    private Vec3 spot = Vec3.ZERO;
    private double whole, gone;
    private boolean met;

    FirstImpressionAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        begin(CALM);
    }

    @Override
    void begun() {
        switch (phase) {
            case WARN -> {
                fight.bossRoars();
                aim();
                looks(false, targetId(), spot, WIDE, WARNS);
                charges();
                fight.pose(boss, "firstimpression_wind", MegaActs.packed(MegaActs.RUSH, (int) Math.ceil(whole / FAST)), WARNS);
                tell(WARN, from, way, WIDE, WARNS, 0, 0);
            }
            case DASH -> {
                says();
                fight.pose(boss, "firstimpression_dash", -1);
                int takes = (int) Math.ceil(whole / FAST) + EASE;
                boss.faceYaw((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90f);
                shows(MegaFightNet.FX_DASH, false, targetId(), from.add(way.scale(whole)), WIDE, takes);
                releases(boss.centre());
                sweep(WIDE, TRAINER, 4 * takes);
                tell(DASH, from, way, WIDE, takes, STILL, 0);
            }
            default -> tell(phase, from, Vec3.ZERO, 0, CALMS, 0, 0);
        }
    }

    @Override
    boolean tick() {
        age++;
        Vec3 at = where();
        switch (phase) {
            case CALM -> {
                stand(at);
                if (at == null) age = 0;
                if (age >= CALMS) begin(WARN);
            }
            case WARN -> {
                if (age < WARNS - FIXED) aim();
                stand(boss.entity.position().add(way.scale(10)));
                if (age >= WARNS) begin(DASH);
            }
            case DASH -> {
                gone = Math.min(whole, gone + FAST * Math.min(1, age / (double) EASE));
                Vec3 on = from.add(way.scale(gone));
                fight.stepTo(boss, new Vec3(on.x, fight.floor(on), on.z));
                swept();
                if (!met && gone >= flat(from, spot) - boss.halfWidth() - 1) {
                    met = true;
                    fight.pose(boss, "firstimpression", -1);
                    shows(MegaFightNet.FX_SHOT, false, 0, spot.add(0, 0.5, 0), WIDE, 4);
                }
                if (gone >= whole) begin(END);
            }
            default -> {
                swept();
                if (age > SEEN + 1) stopShot();
                stand(age > ENDS / 2 ? at : null);
                if (age >= ENDS) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private void aim() {
        Vec3 here = boss.entity.position();
        Vec3 at = where();
        spot = onFloor(at == null ? here.add(boss.forward().scale(SHORTEST)) : at);
        Vec3 off = new Vec3(spot.x - here.x, 0, spot.z - here.z);
        double far = off.length();
        way = far < 0.1 ? boss.forward() : off.scale(1 / far);
        whole = flat(here, fight.inside(here.add(way.scale(Math.max(SHORTEST, far + PAST))), boss.halfWidth()));
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != WARN && phase != DASH) return List.of();
        int left = WARNS - age;
        return List.of(lane(from, way, whole + boss.halfWidth(), WIDE, phase == DASH ? FIXED : FIXED - left,
                phase == WARN && left > FIXED ? 0 : FIXED));
    }
}
