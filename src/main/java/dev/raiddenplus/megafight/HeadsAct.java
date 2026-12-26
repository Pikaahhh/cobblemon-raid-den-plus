package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Mega Scovillain's two beams at once. */
final class HeadsAct extends BeamAct {
    static final int AIM = 1;
    static final int TURN = 2;
    static final double APART = 110;
    private static final int AIMS = 44;
    private static final int TURNS = 330;
    private static final int REST = 14;
    static final double SPIN = 1.5;
    private static final int EASES = 24;
    static final double FIRE = 1.3;
    static final double SUN = 1.1;
    private static final double TRAINER = 20;
    private static final double PARTNER = 0.9;
    private static final int EVERY = 20;

    private final ZaMoves.@Nullable Move sun = ZaMoves.forBoss("solarbeam");
    private final int side;
    private Vec3 middle;
    private double turned, pace;
    private @Nullable Shot red, green;

    HeadsAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        phase = AIM;
        side = fight.random.nextBoolean() ? 1 : -1;
        middle = way(boss.entity.position(), aim());
        fight.bigStarted();
        fight.bossRoars();
        fight.pose(boss, "twobeams_aim", -1);
        charges(move);
        if (sun != null) charges(sun);
        face();
        tell(AIM, onFloor(boss.entity.position()), middle, fight.wallRadius, AIMS, 0, 0);
    }

    private void face() {
        boss.faceYaw((float) (Mth.atan2(middle.z, middle.x) * Mth.RAD_TO_DEG) - 90f);
    }

    @Override
    boolean tick() {
        age++;
        boss.stand(null, 0.1, fight.tick);
        if (phase == AIM) {
            face();
            if (age >= AIMS) fire();
            return false;
        }
        if (age <= TURNS) {
            pace = SPIN * side * Math.min(1, age / (double) EASES);
            turned += pace;
            middle = turned(middle, pace);
            face();
            if (age % 10 == 0) {
                tell(TURN, onFloor(boss.entity.position()), middle, fight.wallRadius, TURNS - age, 0, pace);
            }
            return false;
        }
        if (age == TURNS + 1) stop();
        if (age < TURNS + REST) return false;
        drop();
        return true;
    }

    private void fire() {
        phase = TURN;
        age = 0;
        fight.pose(boss, "twobeams_turn", MegaFightAnims.RELEASE_SPECIAL);
        says(move);
        releases(move);
        if (sun != null) {
            says(sun);
            releases(sun);
        }
        Vec3 at = onFloor(boss.entity.position());
        red = beam(action, at, APART / 2, FIRE);
        MoveAction other = action;
        if (sun != null) {
            other = new MoveAction(boss, sun, -1, null, null, fight.tick, MoveAction.Placement.LINE);
            other.zaFull = true;
            other.damageScale = PARTNER * move.power() / Math.max(1, sun.power());
        }
        green = beam(other, at, -APART / 2, SUN);
        tell(TURN, at, middle, fight.wallRadius, TURNS, 0, 0);
    }

    private Shot beam(MoveAction use, Vec3 at, double off, double wide) {
        return covers(use, at, wide, TRAINER, TURNS + 2, EVERY, box -> {
            Vec3 way = turned(middle, off);
            return in(box, at, way, boss.halfWidth() * 0.5, reach(at, way), wide);
        });
    }

    private void stop() {
        over(red);
        over(green);
        red = green = null;
        tell(OFF, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        if (phase != AIM) return List.of();
        Vec3 at = onFloor(boss.entity.position());
        Vec3 a = turned(middle, APART / 2);
        Vec3 b = turned(middle, -APART / 2);
        return List.of(lane(0, at, a, reach(at, a), FIRE, age, AIMS), lane(1, at, b, reach(at, b), SUN, age, AIMS));
    }

    @Override
    void drop() {
        stop();
        if (phase != OFF) fight.pose(boss, "", -1);
        phase = OFF;
        age = 0;
    }
}
