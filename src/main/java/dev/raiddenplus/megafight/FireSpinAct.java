package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class FireSpinAct extends GuardAct {
    static final int WALK_TO_MIDDLE = 1;
    static final int RAISE_STAFF = 2;
    static final int SLAM = 3;
    static final int SPIN_UP = 4;
    static final int ROLL_HOOPS = 5;
    static final int DIE_DOWN = 6;
    static final int HOOP_MOVED = 7;

    static final int MAX_WALK_TICKS = 80;
    static final int AFTER_SLAM_TICKS = 14;
    static final int SPIN_UP_TICKS = 30;
    static final int ROLL_TICKS = 230;
    static final int DIE_DOWN_TICKS = 12;
    static final int SLAM_HIT_TICKS = 3;

    static final int HOOP_COUNT = 6;
    static final int HOOP_HIT_INTERVAL = 24;
    private static final int SYNC_INTERVAL = 3;
    private static final int AIM_LOCKED_TICKS = 8;
    private static final int[] SLAM_WARNING_TICKS = FieldShape.SLAM_WARNING_TICKS;
    private static final double[] SLAM_RADII = FieldShape.SLAM_RADII;

    static final double HOOP_RADIUS = 1.7;
    static final double HOOP_THICKNESS = 0.4;
    static final double HOOP_SPEED = 0.25;
    static final double HOOP_START_MARGIN = 2.2;

    private static final double SLAM_DAMAGE = 28;
    private static final double SLAM_PARTNER_DAMAGE_SCALE = 4;
    private static final double HOOP_DAMAGE = 16;
    private static final double HOOP_PARTNER_DAMAGE_SCALE = 2.5;
    private static final double MAX_TURN_DEGREES = 1.5;
    private static final double SPREAD_DEGREES = 10;
    private static final double WALK_SPEED = 0.3;

    private static final class Hoop {
        Vec3 pos;
        Vec3 direction;
        Shot shot;
    }

    private final List<Hoop> hoops = new ArrayList<>();
    private int slamIndex;
    private Vec3 staffPos = Vec3.ZERO;

    FireSpinAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        phase = WALK_TO_MIDDLE;
    }

    private String slamAnimation() {
        return slamIndex == 0 ? "staffslam" : "staffslam2";
    }

    private void raiseStaff() {
        Vec3 nearest = findNearestTrainerPos();
        Vec3 direction = nearest == null ? boss.forward() : horizontalOffset(bossPos(), nearest);
        if (direction.lengthSqr() < 0.01) direction = boss.forward();
        staffPos = onFloor(bossPos().add(direction.normalize().scale(boss.halfWidth() + 0.8)));
        playChargeSound(move);
        playPose(slamAnimation(), MegaActs.CLOSE, 0, SLAM_WARNING_TICKS[slamIndex]);
        beginPhase(RAISE_STAFF, staffPos, Vec3.ZERO, SLAM_RADII[slamIndex], SLAM_WARNING_TICKS[slamIndex], slamIndex, 0);
    }

    @Override
    boolean step() {
        switch (phase) {
            case WALK_TO_MIDDLE -> {
                if (!walkToOrGiveUp(getArenaCentre(), WALK_SPEED, MAX_WALK_TICKS)) return false;
                startBigMove();
                logMove(move);
                raiseStaff();
            }
            case RAISE_STAFF -> {
                standFacing(null);
                if (phaseTicks < SLAM_WARNING_TICKS[slamIndex] - AIM_LOCKED_TICKS) boss.turnTo(staffPos, 2);
                if (phaseTicks < SLAM_WARNING_TICKS[slamIndex]) return false;
                addHit(createAction(move, SLAM_PARTNER_DAMAGE_SCALE), staffPos, SLAM_RADII[slamIndex], SLAM_HIT_TICKS, SLAM_DAMAGE);
                playStrikePose(slamAnimation(), MegaFightAnims.RELEASE_PHYSICAL);
                playSound(staffPos, MegaFightSounds.BOSS_BIG_RELEASE, 0.8, slamIndex == 0 ? 1.1 : 0.95);
                playSound(staffPos, MegaFightSounds.getImpactSound(move, true), 1, 0.8);
                beginPhase(SLAM, staffPos, Vec3.ZERO, SLAM_RADII[slamIndex], AFTER_SLAM_TICKS, slamIndex, 0);
            }
            case SLAM -> {
                standFacing(null);
                if (phaseTicks < AFTER_SLAM_TICKS) return false;
                if (++slamIndex < SLAM_WARNING_TICKS.length) {
                    raiseStaff();
                    return false;
                }
                playChargeSound(move);
                playPose("firespin", MegaActs.FIRED, 0, SPIN_UP_TICKS);
                beginPhase(SPIN_UP, staffPos, HOOP_RADIUS, SPIN_UP_TICKS);
            }
            case SPIN_UP -> {
                faceNearestTrainer();
                if (phaseTicks < SPIN_UP_TICKS) return false;
                enterPhase(ROLL_HOOPS);
                playReleaseSound(move);
                playStrikePose("firespin", MegaFightAnims.RELEASE_SPECIAL);
                releaseHoops();
            }
            case ROLL_HOOPS -> {
                faceNearestTrainer();
                if (phaseTicks == 12) playPose("firespinhold", -1, 0, 0);
                for (int i = 0; i < hoops.size(); i++) rollHoop(hoops.get(i), i);
                if (phaseTicks % 40 == 0) playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true), 0.4, 0.8);
                if (phaseTicks < ROLL_TICKS) return false;
                stopHits();
                beginPhase(DIE_DOWN, getArenaCentre(), HOOP_RADIUS, DIE_DOWN_TICKS);
            }
            default -> faceNearestTrainer();
        }
        return phase == DIE_DOWN && phaseTicks >= DIE_DOWN_TICKS && finish();
    }

    private void releaseHoops() {
        double startAngle = fight.random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < HOOP_COUNT; i++) {
            Hoop hoop = new Hoop();
            hoop.direction = directionFromAngle(startAngle + 2 * Math.PI * i / HOOP_COUNT);
            hoop.pos = onFloor(bossPos().add(hoop.direction.scale(boss.halfWidth() + HOOP_START_MARGIN)));
            hoop.shot = addHit(createAction(move, HOOP_PARTNER_DAMAGE_SCALE), hoop.pos, HOOP_RADIUS, ROLL_TICKS, HOOP_DAMAGE);
            hoop.shot.repeatEvery = HOOP_HIT_INTERVAL;
            hoop.shot.hitTest = box -> {
                Vec3 offset = bottomCentre(box).subtract(hoop.pos);
                return FieldShape.isInsideHoop(offset.x, offset.y, offset.z, hoop.direction.x, hoop.direction.z, box.getXsize() / 2);
            };
            hoops.add(hoop);
            showHoop(hoop, i);
        }
    }

    private void showHoop(Hoop hoop, int i) {
        sendPhase(HOOP_MOVED, hoop.pos, hoop.direction.scale(HOOP_SPEED), HOOP_RADIUS, ROLL_TICKS - phaseTicks, i, 0);
    }

    private void rollHoop(Hoop hoop, int i) {
        hoop.direction = turnTowardsTrainer(hoop, i);
        Vec3 nextPos = hoop.pos.add(hoop.direction.scale(HOOP_SPEED));
        Vec3 outwards = horizontalOffset(fight.wallCentre, nextPos);
        if (outwards.length() > fight.wallRadius - HOOP_RADIUS * 0.7 && outwards.dot(hoop.direction) > 0) {
            bounceBack(hoop, outwards.normalize());
            showHoop(hoop, i);
        } else {
            hoop.pos = onFloor(nextPos);
        }
        hoop.shot.pos = hoop.pos.add(0, 0.5, 0);
        if ((phaseTicks + i) % SYNC_INTERVAL == 0) showHoop(hoop, i);
    }

    private Vec3 turnTowardsTrainer(Hoop hoop, int i) {
        List<Vec3> trainers = getTrainerPositions();
        if (trainers.isEmpty()) return hoop.direction;
        Vec3 toTrainer = trainers.get(i % trainers.size()).subtract(hoop.pos);
        if (toTrainer.horizontalDistance() < 0.5) return hoop.direction;
        double wantedAngle = Math.toDegrees(Math.atan2(toTrainer.z, toTrainer.x)) + SPREAD_DEGREES * (i % 3 - 1);
        double currentAngle = Math.toDegrees(Math.atan2(hoop.direction.z, hoop.direction.x));
        return directionFromAngle(Math.toRadians(currentAngle
                + Mth.clamp(Mth.wrapDegrees(wantedAngle - currentAngle), -MAX_TURN_DEGREES, MAX_TURN_DEGREES)));
    }

    private void bounceBack(Hoop hoop, Vec3 outwards) {
        Vec3 targetPos = positionOf(pickTarget());
        Vec3 toTarget = (targetPos == null ? getArenaCentre() : targetPos).subtract(hoop.pos);
        Vec3 direction = directionFromAngle(Math.atan2(toTarget.z, toTarget.x)
                + Math.toRadians((fight.random.nextDouble() * 2 - 1) * SPREAD_DEGREES));
        if (direction.dot(outwards) > -0.3) {
            hoop.direction = direction.subtract(outwards.scale(direction.dot(outwards) + 0.5)).normalize();
        } else {
            hoop.direction = direction;
        }
    }
}
