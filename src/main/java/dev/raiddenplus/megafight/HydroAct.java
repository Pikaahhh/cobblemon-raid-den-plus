package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Blastoise's Hydro Pump. */
final class HydroAct extends BeamAct {
    static final int OUT = 1;
    static final int AIM = 2;
    static final int FIRE = 3;
    static final int BACK = 4;
    private static final int SHOTS = 3;
    private static final double BEYOND = 6.5;
    private static final double LEAP = 7;
    private static final int LEAPS = 28;
    private static final int FIRST = 48;
    private static final int AGAIN = 38;
    private static final int FIXED = 24;
    private static final int FIRES = 26;
    private static final int REST = 8;
    static final double WIDE = 1.7;
    private static final int LATE = 2;
    private static final double TRAINER = 32;
    private static final double PARTNER = 0.8;

    private Vec3 from;
    private Vec3 to;
    private Vec3 enters = Vec3.ZERO;
    private Vec3 way = Vec3.ZERO;
    private double across;
    private int fired, aims;
    private @Nullable Fighter target;
    private @Nullable Shot jet;

    HydroAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        fight.bigStarted();
        fight.bossRoars();
        from = boss.entity.position();
        Vec3 out = way(aim(), from);
        Vec3 edge = onFloor(from).add(out.scale(reach(onFloor(from), out)));
        out = new Vec3(edge.x - fight.wallCentre.x, 0, edge.z - fight.wallCentre.z).normalize();
        to = stands(fight.wallCentre.add(out.scale(fight.wallRadius + BEYOND)));
        leap(OUT, "hydropump_out");
    }

    private Vec3 stands(Vec3 at) {
        double y = fight.floor(at);
        double floor = floor();
        return new Vec3(at.x, Math.abs(y - floor) <= 1.5 ? y : floor, at.z);
    }

    private void leap(int which, String pose) {
        phase = which;
        age = 0;
        boss.stopSlide();
        fight.pose(boss, pose, MegaFightAnims.RELEASE_PHYSICAL);
        tell(which, to, Vec3.ZERO, 0, LEAPS, 0, 0);
    }

    @Override
    boolean away() {
        return phase != OFF
                && Math.hypot(boss.entity.getX() - fight.wallCentre.x, boss.entity.getZ() - fight.wallCentre.z) > fight.wallRadius - 1;
    }

    @Override
    boolean tick() {
        age++;
        switch (phase) {
            case OUT, BACK -> {
                double k = Mth.clamp((age - 6) / (double) (LEAPS - 6), 0, 1);
                fight.stepTo(boss, from.lerp(to, k).add(0, LEAP * 4 * k * (1 - k), 0));
                boss.aloft = true;
                boss.turnTo(phase == OUT ? fight.wallCentre : to.add(to.subtract(from)), 6);
                if (age < LEAPS) return false;
                if (phase == BACK) {
                    drop();
                    return true;
                }
                takeAim();
            }
            case AIM -> {
                hold();
                if (age < aims - FIXED) lay();
                boss.turnTo(boss.entity.position().add(way.scale(10)), 5);
                if (age >= aims) fire();
            }
            default -> {
                hold();
                if (age == FIRES) stop();
                if (age < FIRES + REST) return false;
                if (fired < SHOTS && fight.pickFocus() != null) {
                    takeAim();
                } else {
                    from = boss.entity.position();
                    Vec3 in = from.subtract(fight.wallCentre);
                    to = onFloor(fight.wallCentre.add(new Vec3(in.x, 0, in.z).normalize().scale(fight.wallRadius * 0.45)));
                    leap(BACK, "hydropump_back");
                }
            }
        }
        return false;
    }

    private void hold() {
        fight.stepTo(boss, to);
        boss.aloft = true;
    }

    private void takeAim() {
        phase = AIM;
        age = 0;
        aims = fired == 0 ? FIRST : AGAIN;
        target = fight.pickFocus();
        lay();
        fight.pose(boss, "hydropump_aim", -1);
        charges(move);
        tell(AIM, enters, way, WIDE, aims, 0, across);
    }

    private void lay() {
        Vec3 at = target == null ? null : fight.standing(target);
        Vec3 mine = boss.entity.position();
        Vec3 through = onFloor(at == null ? fight.wallCentre : at);
        way = way(mine, through);
        enters = through.subtract(way.scale(reach(through, way.scale(-1))));
        across = reach(enters.add(way.scale(0.01)), way);
    }

    private void fire() {
        phase = FIRE;
        age = 0;
        if (fired++ == 0) says(move);
        fight.pose(boss, "hydropump_fire", MegaFightAnims.RELEASE_SPECIAL);
        releases(move);
        Vec3 at = enters;
        Vec3 along = way;
        double far = across;
        jet = covers(action, at, WIDE, TRAINER, FIRES, 10000, box -> in(box, at, along, 0, far, WIDE));
        jet.starts += LATE;
        jet.pos = boss.entity.position();
        tell(FIRE, enters, way, WIDE, FIRES, 0, across);
    }

    private void stop() {
        over(jet);
        jet = null;
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != AIM) return List.of();
        return List.of(age < aims - FIXED ? lane(0, enters, way, across, WIDE, 0, 100000)
                : lane(0, enters, way, across, WIDE, age - aims + FIXED, FIXED));
    }

    @Override
    void drop() {
        stop();
        ActsShot.down(fight, boss);
        off();
    }
}
