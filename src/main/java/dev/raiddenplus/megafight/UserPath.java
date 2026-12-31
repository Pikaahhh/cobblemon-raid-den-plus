package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

final class UserPath {
    static final int WHOLE_MOVE = 0;
    static final int GO_ONLY = 1;
    static final int COME_ONLY = 2;

    record Pose(double x, double y, double z, double pitch, double turn, double widthScale, double heightScale, double depthScale,
            boolean hidden) {
        static final Pose STILL = new Pose(0, 0, 0, 0, 0, 1, 1, 1, false);

        boolean isMoved() {
            return hidden || Math.abs(x) + Math.abs(y) + Math.abs(z) + Math.abs(Math.sin(pitch / 2)) + Math.abs(Math.sin(turn / 2))
                    + Math.abs(widthScale - 1) + Math.abs(heightScale - 1) + Math.abs(depthScale - 1) > 1e-4;
        }
    }

    // Some moves (like the ones that go down a hole) work out where the user is every frame instead of using legs
    record Motion(double right, double up, double ahead, double turn, double width, double height, double depth, boolean hidden) {
        static Motion at(double right, double up, double ahead) {
            return new Motion(right, up, ahead, 0, 1, 1, 1, false);
        }
    }

    private record Stop(double x, double y, double z, double pitch, double width, double height) {
        Stop withSize(double newWidth, double newHeight) {
            return new Stop(x, y, z, pitch, newWidth, newHeight);
        }
    }

    private record Leg(double start, double end, Stop from, Stop to, DoubleUnaryOperator easing, double arcHeight, boolean hidden) {}

    private static final DoubleUnaryOperator EASE_IN = k -> k * k;
    private static final DoubleUnaryOperator EASE_OUT = k -> 1 - (1 - k) * (1 - k);
    private static final DoubleUnaryOperator EASE_IN_OUT = MaxMoveFx::smooth;
    private static final DoubleUnaryOperator LINEAR = k -> k;

    // Times are in seconds and most of the distances are a share of the user's height
    private static final double LEAN_SHARE = 0.35;
    private static final double NOSE_UP = Math.toRadians(-70);
    private static final double NOSE_DOWN = Math.toRadians(62);
    private static final double SKY_HEIGHT = 10;
    private static final double CONTACT_SHARE = 0.8;

    private static final double BOUND_SECONDS = 0.33;
    private static final double BOUND_PAST_SECONDS = 0.34;
    private static final double BOUND_HOME_DELAY = 0.38;
    private static final double BOUND_HOME_END = 1.15;

    private static final double HOVER_ARRIVES_EARLY = 0.85;
    private static final double HOVER_RISE_SECONDS = 0.55;
    private static final double HOVER_FALL_SECONDS = 0.55;
    private static final double LEG_REACH = 0.53;

    private static final double STEP_SECONDS = 0.48;
    private static final double STEP_STAY_SECONDS = 0.3;
    private static final double STEP_HOME_SECONDS = 0.4;

    private static final double CUT_CLEARANCE = 2.4;
    private static final double CUT_SLIDE_SECONDS = 0.53;
    private static final double CUT_STAND_SECONDS = 1.2;
    private static final double CUT_HOME_SECONDS = 0.75;

    private static final double ROLL_REACH = 0.93;
    private static final double ROLL_STARTS_EARLY = 0.68;
    private static final double GRIND_SECONDS = 0.28;

    private static final double ROLL_BOUNCE_END = 0.5;
    private static final double ROLL_BOUNCE_SHARE = 0.34;
    private static final double ROLL_HOME_END = 1.0;
    private static final double NECK_REACH = 0.74;

    private static final double TOSS_SECONDS = 0.33;
    private static final double TOSS_HOME_SECONDS = 0.55;
    private static final double CHARGE_SECONDS = 0.5;
    private static final double RAM_SECONDS = 0.3;
    private static final double CHARGE_HOME_SECONDS = 0.433;

    private static final double CHARGE_REACH = 0.68;
    private static final double PRESS_JUMP_SECONDS = 0.3;
    private static final double PRESS_CROSS_SECONDS = 0.3;
    private static final double PRESS_FALL_SECONDS = 0.3;
    private static final double PRESS_CROSS_SHARE = 0.72;

    private static final double BELLY_HEIGHT = 0.3;
    private static final double PRESS_LIE_SECONDS = 0.13;
    private static final double PRESS_HOME_SECONDS = 0.6;

    private static final double SHROUD_SECONDS = 1.3;
    private static final double SHROUD_BREAKS_EARLY = 1.2;
    private static final double SHROUD_DASH_SECONDS = 0.3;
    private static final double SHROUD_FADE_DELAY = 0.4;
    private static final double SHROUD_RETURN_DELAY = 0.8;
    private static final double SHROUD_REACH = 0.63;
    private static final double SHROUD_RUN_UP = 0.3;

    private static final double DRILL_REACH = 1.3;
    private static final double BORE_SECONDS = 2.3;
    private static final double LUNGE_SECONDS = 0.24;

    private static final double LEAP_RISE_SECONDS = 0.45;
    private static final double LEAP_DIVE_SECONDS = 0.43;
    private static final double LEAP_HEIGHT = 0.85;
    private static final double LEAP_BACK_DISTANCE = 0.1;

    private static final double SNOUT_REACH = 0.5;
    private static final double PAW_HEIGHT = 0.12;
    private static final double FACE_HEIGHT = 0.15;

    private static final double BOLT_SECONDS = 0.37;
    private static final double BOLT_HEIGHT = 1.35;
    private static final double BOLT_RISE_SECONDS = 0.43;
    private static final double KICK_REACH = 0.54;
    private static final double SOLE_HEIGHT = 0.39;

    private static final double RUSH_SECONDS = 0.32;
    private static final double DASH_SECONDS = 0.28;
    private static final double TURN_BACK_DELAY = 0.75;

    private static final double DIVE_GAP = 0.25;
    private static final double LIFT_SECONDS = 0.6;
    private static final double SINK_SECONDS = 0.4;

    private static final double SWAY_DISTANCE = 0.07;
    private static final double SWAY_ANGLE = 0.06;
    private static final double SWAYS_PER_SECOND = 0.55;
    // The bends when a Pokemon dashes in a zigzag. Time, distance, sideways, height
    private static final double[][] BOLT_BENDS = {{0.42, 0.76, 0.4, 0.3}, {0.64, 0.4, -0.3, 0.6}};

    private final List<Leg> legs = new ArrayList<>();

    private Stop lastStop = new Stop(0, 0, 0, 0, 1, 1);
    private double spinStart;
    private double spinEnd;
    private double spinTurns;
    private double flipTurns;
    private double behindStart;
    private double behindEnd;
    private double turnToUndo;
    private double turnBackStart;
    private double turnBackEnd;
    private double swayStart;
    private double swayEnd;
    private @Nullable DoubleFunction<Motion> motion;
    private double motionStart;
    private double motionSeconds;
    private boolean staysAway;
    boolean isFlying;
    double dashStart = -1;
    double dashSeconds;
    double[] dashFromPos;
    double[] dashToPos;
    double[] holePos;
    double[][] dashBends;
    double facingX, facingZ;

    private UserPath(@Nullable Body from, @Nullable Body to) {
        double[] direction = BattleStage.directionTo(from, to);
        facingX = direction[0];
        facingZ = direction[1];
    }

    static @Nullable UserPath create(BattleMove move, Body user, @Nullable Body target, double hitTime, double releaseTime, int movePart,
            boolean hits, boolean connects, int hitCount) {
        if (move.userMovement == BattleMove.UserMovement.NONE && move.spinTurns == 0 && move.flipCount == 0) return null;
        UserPath path = new UserPath(user, target);
        double targetDistance = 0;
        if (target != null) targetDistance = Math.hypot(target.x() - user.x(), target.z() - user.z());
        path.new LegBuilder(move, user, move.isAimed() ? target : null, targetDistance, hitTime, releaseTime, movePart, hits, connects,
                hitCount).addLegs();
        path.staysAway = movePart == GO_ONLY && move.userMovement.leavesField();
        path.isFlying = move.userMovement == BattleMove.UserMovement.FLY;
        if (move.spinTurns != 0 || move.flipCount != 0) path.addSpin(move, hitTime, releaseTime, movePart);
        return path;
    }

    private final class LegBuilder {
        private final BattleMove move;
        private final Body user;
        private final @Nullable Body target;
        private final double targetDistance;
        private final double hitTime;
        private final double releaseTime;
        private final int movePart;
        private final int hitCount;
        private final boolean goes;
        private final boolean returns;
        private final boolean hasTarget;
        private final boolean hits;
        private final boolean connects;
        private final double height;
        private final double depth;
        private final double skyHeight;
        private final double targetRise;
        private final double targetHeight, targetWidth;
        private final double contactDistance;
        private final double missOffset;
        private final double reach;
        private final double targetX;
        private final double targetZ;

        LegBuilder(BattleMove move, Body user, @Nullable Body target, double targetDistance, double hitTime, double releaseTime,
                int movePart, boolean hits, boolean connects, int hitCount) {
            this.move = move;
            this.user = user;
            this.target = target;
            this.targetDistance = targetDistance;
            this.hitTime = hitTime;
            this.releaseTime = releaseTime;
            this.movePart = movePart;
            this.hits = hits;
            this.connects = connects;
            this.hitCount = hitCount;
            goes = movePart != COME_ONLY;
            returns = movePart != GO_ONLY;
            hasTarget = target != null;
            height = user.height();
            depth = Math.max(height, user.width()) * 1.15 + 0.3;
            skyHeight = move.riseHeight > 0 ? move.riseHeight : SKY_HEIGHT + 2 * height;
            if (hasTarget) {
                targetRise = target.y() - user.y();
                targetHeight = target.height();
                targetWidth = target.width();
                contactDistance = (user.width() + targetWidth) / 2;
            } else {
                targetRise = 0;
                targetHeight = 0;
                targetWidth = 0;
                contactDistance = 0;
            }
            if (hits || !hasTarget) missOffset = 0;
            else missOffset = contactDistance + 0.4;
            if (move.hitsFromBehind && hasTarget) reach = targetDistance + contactDistance * CONTACT_SHARE;
            else reach = Math.max(0, targetDistance - contactDistance * CONTACT_SHARE);
            targetX = toWorldX(reach, missOffset);
            targetZ = toWorldZ(reach, missOffset);
        }

        void addLegs() {
            switch (move.userMovement) {
                case FLY -> flyUpAndDive();
                case LEAP -> leap();
                case BOUND -> boundPast();
                case STEP -> stepUpTo();
                case CLEAVE -> cutThrough();
                case ROLL -> rollInto();
                case CHARGE -> charge();
                case HOVER -> hoverOver();
                case LUNGE -> lunge();
                case BOLT -> kickFromAbove();
                case PRESS -> landOnTarget();
                case DIG -> dig();
                case SINK -> sink();
                case SHROUD -> dashOutOfShroud();
                case VANISH -> vanish();
                case HOLE -> jumpThroughHoles(user, target, hitTime);
                case DIVES -> diveForEveryHit(user, Math.max(0, targetDistance - contactDistance - DIVE_GAP * height), missOffset,
                        targetRise, depth, hitTime, hitCount, move.hitInterval);
                case BORE -> boreThrough();
                case RUSH, DASH -> runInto();
                case HOP -> hop();
                default -> {
                }
            }
        }

        private void flyUpAndDive() {
            double upTime = Math.min(0.7, (hitTime - 0.4) * 0.8);
            if (movePart == GO_ONLY) {
                upTime = move.leanScale == 0 ? 0.7 : 1.25;
            }

            double diveDistance = skyHeight * 0.35;

            if (goes) {
                squash(0, 0.13);
                if (move.carriesTarget && hasTarget) {
                    moveTo(0.13, getPickUpSeconds(movePart), targetX, targetRise + targetHeight, targetZ, 0, EASE_IN_OUT, 0.6);
                    upTime = getPickUpSeconds(movePart) + getRiseSeconds(movePart);
                }
                moveTo(0.13, upTime, lastStop.x + facingX * skyHeight * 0.12, skyHeight, lastStop.z + facingZ * skyHeight * 0.12,
                        NOSE_UP * move.leanScale, EASE_IN, 0);
            }

            hideAt(getLegsEnd());
            if (returns) {
                moveHiddenTo(hitTime - 0.4, targetX - facingX * diveDistance, skyHeight + targetRise, targetZ - facingZ * diveDistance,
                        NOSE_DOWN * move.leanScale);
                dashTo(user, hitTime - 0.4, hitTime, targetX, targetRise + (hits ? targetHeight * 0.4 : 0), targetZ,
                        NOSE_DOWN * move.leanScale, EASE_IN, 0);
                goHome(hitTime + 0.1, 0.55, 0.6 + 0.35 * height);
            }
        }

        private void leap() {
            if (move.hangTime > 0) {
                double diveStart = hitTime - LEAP_DIVE_SECONDS;
                double riseStart = Math.max(0.05, diveStart - move.hangTime);
                double stopDistance = 0;
                if (hasTarget) stopDistance = Math.max(0, targetDistance - targetWidth / 2 - SNOUT_REACH * height);
                moveTo(riseStart, Math.min(diveStart, riseStart + LEAP_RISE_SECONDS), -facingX * LEAP_BACK_DISTANCE * height,
                        move.riseHeight > 0 ? move.riseHeight : LEAP_HEIGHT * height, -facingZ * LEAP_BACK_DISTANCE * height, 0,
                        EASE_OUT, 0);
                dashTo(user, diveStart, hitTime, toWorldX(stopDistance, missOffset),
                        targetRise + Math.max(PAW_HEIGHT * height, targetHeight / 2 - FACE_HEIGHT * height),
                        toWorldZ(stopDistance, missOffset), 0, EASE_IN, 0);
                goHome(hitTime + 0.1, 0.47, 0.32 * height);
            } else {
                squash(0, 0.15);
                moveTo(0.15, hitTime - 0.3, targetX * 0.7,
                        Math.max(targetRise, 0) + (move.riseHeight > 0 ? move.riseHeight : 2.5 + height), targetZ * 0.7, 0,
                        EASE_OUT, 0);
                dashTo(user, hitTime - 0.3, hitTime, targetX, targetRise + (hits ? targetHeight * 0.4 : 0), targetZ,
                        Math.toRadians(80) * move.leanScale, EASE_IN, 0);
                goHome(hitTime + 0.1, 0.5, 0.5 + 0.3 * height);
            }
        }

        private void boundPast() {
            double boundStart = hitTime - BOUND_SECONDS;
            double riseStart = Math.max(0.05, boundStart - Math.max(0.3, move.hangTime));
            moveTo(riseStart, Math.min(boundStart, riseStart + 0.3), 0, move.riseHeight > 0 ? move.riseHeight : 2.5 + height, 0, 0,
                    EASE_OUT, 0);
            dashTo(user, boundStart, hitTime, targetX, targetRise, targetZ, 0, LINEAR, 0);
            moveTo(hitTime, hitTime + BOUND_PAST_SECONDS, targetX + facingX * (contactDistance + 2.2), targetRise,
                    targetZ + facingZ * (contactDistance + 2.2), 0, EASE_OUT, 0);
            goHome(hitTime + BOUND_HOME_DELAY, BOUND_HOME_END - BOUND_HOME_DELAY, Math.max(targetRise, 0) + targetHeight + 1.4);
        }

        private void stepUpTo() {
            double arriveTime = hitTime - move.hangTime;
            double stopsShortBy = Math.min(reach, LEG_REACH * height);
            dashTo(user, arriveTime - STEP_SECONDS, arriveTime, targetX - facingX * stopsShortBy, targetRise,
                    targetZ - facingZ * stopsShortBy, 0, EASE_IN_OUT, 0.35 + 0.2 * height);
            goHome(hitTime + STEP_STAY_SECONDS, STEP_HOME_SECONDS, 0.1 * height);
        }

        private void cutThrough() {
            double cutTime = hitTime - move.hangTime;
            double homeStart = hitTime + CUT_STAND_SECONDS;
            double standDistance = hasTarget ? targetDistance + contactDistance * CONTACT_SHARE + CUT_CLEARANCE : 0;
            dashTo(user, cutTime - STEP_SECONDS, cutTime, toWorldX(targetDistance, missOffset), targetRise,
                    toWorldZ(targetDistance, missOffset), 0, LINEAR, 0);
            moveTo(cutTime, cutTime + CUT_SLIDE_SECONDS, toWorldX(standDistance, missOffset), targetRise,
                    toWorldZ(standDistance, missOffset), 0, EASE_OUT, 0);
            goHome(homeStart, CUT_HOME_SECONDS, targetHeight + 0.4);
            spinTurns = 1;
            spinStart = homeStart;
            spinEnd = homeStart + CUT_HOME_SECONDS;
        }

        private void rollInto() {
            double rollDistance = 0;
            if (hasTarget) {
                rollDistance = Math.max(0, targetDistance - targetWidth / 2 * CONTACT_SHARE - ROLL_REACH * height);
            }
            double x = toWorldX(rollDistance, missOffset);
            double z = toWorldZ(rollDistance, missOffset);
            moveTo(0.15, 0.5, -facingX * 0.35 * height, 0, -facingZ * 0.35 * height, 0, EASE_IN_OUT, 0);
            dashTo(user, hitTime - ROLL_STARTS_EARLY, hitTime - GRIND_SECONDS, x, targetRise, z, 0, EASE_IN_OUT, 0);
            moveTo(hitTime - GRIND_SECONDS, hitTime, x + facingX * 0.1 * height, targetRise, z + facingZ * 0.1 * height, 0, LINEAR, 0);
            moveTo(hitTime + 0.05, hitTime + ROLL_BOUNCE_END, x * ROLL_BOUNCE_SHARE, 0, z * ROLL_BOUNCE_SHARE, 0, LINEAR,
                    1.25 * height);
            moveTo(hitTime + ROLL_BOUNCE_END, hitTime + ROLL_HOME_END, 0, 0, 0, 0, EASE_OUT, 0);
        }

        private void charge() {
            double stopsShortBy = Math.min(reach, Math.max(0,
                    CHARGE_REACH * height + targetWidth / 2 - contactDistance * CONTACT_SHARE));
            dashTo(user, hitTime - CHARGE_SECONDS, hitTime, targetX - facingX * stopsShortBy, targetRise,
                    targetZ - facingZ * stopsShortBy, 0, LINEAR, 0);
            moveTo(hitTime + RAM_SECONDS, hitTime + RAM_SECONDS + CHARGE_HOME_SECONDS, 0, 0, 0, 0, LINEAR, 0.2 + 0.15 * height);
        }

        private void hoverOver() {
            double arriveTime = Math.max(0.4, hitTime - HOVER_ARRIVES_EARLY);
            double riseStart = Math.max(0.05, arriveTime - HOVER_RISE_SECONDS);
            double fallStart = hitTime + move.hangTime;
            double topHeight;
            if (hasTarget) topHeight = targetRise + move.riseHeight * move.getScaleOverTarget(user, target) - height / 2;
            else topHeight = 2 + height;
            double sideOffset = hits || !hasTarget ? 0 : targetWidth / 2 + 0.8;
            motion = time -> {
                double riseProgress = clamp01((time - riseStart) / (arriveTime - riseStart));
                double fallProgress = clamp01((time - fallStart) / HOVER_FALL_SECONDS);
                double progress = smooth(riseProgress) - smooth(fallProgress);
                double currentHeight = topHeight * (time < fallStart ? 1 - Math.pow(1 - riseProgress, 3)
                        : 1 - Math.pow(fallProgress, 2.4));
                double swayStrength = smooth(Math.min(time - arriveTime, fallStart - time) / 0.3);
                double sway = swayStrength * 0.07 * Math.sin(2 * Math.PI * 0.9 * (time - arriveTime));
                return Motion.at(sideOffset * progress, currentHeight + sway, targetDistance * progress);
            };
            motionSeconds = fallStart + HOVER_FALL_SECONDS;
        }

        private void lunge() {
            double arriveTime = hitTime - move.hangTime;
            double stopsShortBy = Math.min(reach, LEG_REACH * height);
            dashTo(user, arriveTime - LUNGE_SECONDS, arriveTime, targetX - facingX * stopsShortBy, targetRise,
                    targetZ - facingZ * stopsShortBy, 0, LINEAR, 0.05 * height);
            goHome(hitTime + (move.hitCount - 1) * move.hitInterval + STEP_STAY_SECONDS, STEP_HOME_SECONDS, 0.12 * height);
        }

        private void kickFromAbove() {
            double boltStart = hitTime - BOLT_SECONDS;
            double riseStart = Math.max(0.05, boltStart - move.hangTime);
            double topHeight = move.riseHeight > 0 ? move.riseHeight : BOLT_HEIGHT * height;
            double stopDistance = 0;
            if (hasTarget) {
                stopDistance = Math.max(0, targetDistance - targetWidth / 2 * CONTACT_SHARE - KICK_REACH * height);
            }
            double x = toWorldX(stopDistance, missOffset);
            double y = targetRise + Math.max(0, targetHeight / 2 - SOLE_HEIGHT * height);
            double z = toWorldZ(stopDistance, missOffset);
            moveTo(riseStart, Math.min(boltStart, riseStart + BOLT_RISE_SECONDS), 0, topHeight, 0, 0, EASE_OUT, 0);
            setDash(user, boltStart, hitTime, x, y, z);
            dashBends = new double[BOLT_BENDS.length][];
            for (int i = 0; i < BOLT_BENDS.length; i++) {
                double[] bend = BOLT_BENDS[i];
                double bendX = x * bend[1] - facingZ * bend[2] * height;
                double bendY = topHeight + (y - topHeight) * bend[3];
                double bendZ = z * bend[1] + facingX * bend[2] * height;
                moveTo(boltStart, boltStart + BOLT_SECONDS * bend[0], bendX, bendY, bendZ, 0, LINEAR, 0);
                dashBends[i] = new double[]{bend[0], user.x() + bendX, user.y() + bendY, user.z() + bendZ};
            }
            moveTo(boltStart, hitTime, x, y, z, 0, LINEAR, 0);
            goHome(hitTime + 0.1, 0.47, 0.3 * height);
        }

        private void landOnTarget() {
            double pressStart = hitTime - PRESS_FALL_SECONDS;
            double jumpStart = Math.max(0.05, pressStart - PRESS_CROSS_SECONDS - PRESS_JUMP_SECONDS);
            double topHeight = Math.max(targetRise, 0) + targetHeight + 1.9 * height + 0.6;
            double x = toWorldX(targetDistance - 0.18 * height, missOffset);
            double z = toWorldZ(targetDistance - 0.18 * height, missOffset);
            double lyingHeight = (hits ? 1.02 * targetHeight : 0) - BELLY_HEIGHT * height;
            moveTo(jumpStart, jumpStart + PRESS_JUMP_SECONDS, 0, topHeight * 0.9, 0, 0, EASE_OUT, 0);
            moveTo(jumpStart + PRESS_JUMP_SECONDS, pressStart, x * PRESS_CROSS_SHARE, topHeight, z * PRESS_CROSS_SHARE, 0,
                    EASE_IN_OUT, 0);
            dashTo(user, pressStart, hitTime, x, targetRise + lyingHeight, z, 0, EASE_IN, 0);
            goHome(hitTime + PRESS_LIE_SECONDS, PRESS_HOME_SECONDS, 0.45 + 0.45 * height);
        }

        private void dig() {
            double risePitch = Math.toRadians(-35) * move.leanScale;
            if (goes) {
                moveTo(0.12, getHideTime(movePart, hitTime), facingX * 0.3, -depth, facingZ * 0.3, Math.toRadians(45) * move.leanScale,
                        EASE_IN, 0);
            }
            hideAt(getLegsEnd());
            if (returns) {
                moveHiddenTo(hitTime - 0.24, targetX, targetRise - depth, targetZ, risePitch);
                dashTo(user, hitTime - 0.24, hitTime, targetX, targetRise + 0.25 * height, targetZ, risePitch, EASE_OUT, 0);
                goHome(hitTime + 0.1, 0.5, 0.4 + 0.25 * height);
            }
        }

        private void sink() {
            if (goes) moveTo(0.12, getHideTime(movePart, hitTime), 0, -depth, 0, 0, EASE_IN, 0);
            hideAt(getLegsEnd());
            if (returns) {
                moveHiddenTo(hitTime - 0.34, targetX, targetRise - depth, targetZ, 0);
                dashTo(user, hitTime - 0.34, hitTime, targetX, targetRise, targetZ, 0, EASE_OUT, 0);
                moveTo(hitTime + 0.2, hitTime + 0.5, targetX, targetRise - depth, targetZ, 0, EASE_IN, 0);
                hideAt(hitTime + 0.5);
                moveHiddenTo(hitTime + 0.6, 0, -depth, 0, 0);
                moveTo(hitTime + 0.6, hitTime + 0.95, 0, 0, 0, 0, EASE_OUT, 0);
            }
        }

        private void dashOutOfShroud() {
            double hideTime;
            if (movePart == COME_ONLY) hideTime = 0;
            else if (movePart == GO_ONLY) hideTime = SHROUD_SECONDS;
            else hideTime = Math.max(0.2, Math.min(SHROUD_SECONDS, hitTime - SHROUD_BREAKS_EARLY - 0.5));
            hideAt(hideTime);
            if (returns) {
                double stopDistance = reach - Math.min(reach,
                        Math.max(0, SHROUD_REACH * height + targetWidth / 2 - contactDistance * CONTACT_SHARE));
                double runUp = stopDistance - Math.max(0, stopDistance - SHROUD_RUN_UP * height);
                double x = toWorldX(stopDistance, missOffset);
                double z = toWorldZ(stopDistance, missOffset);
                double appearTime = Math.max(movePart == COME_ONLY ? 0.05 : hideTime + 0.1, hitTime - SHROUD_BREAKS_EARLY);
                moveHiddenTo(hideTime, x - facingX * runUp, targetRise, z - facingZ * runUp, 0);
                moveTo(appearTime, appearTime + 0.05, lastStop.x, targetRise, lastStop.z, 0, LINEAR, 0);
                dashTo(user, hitTime - SHROUD_DASH_SECONDS, hitTime, x, targetRise, z, 0, EASE_IN, 0);
                hideAt(hitTime + SHROUD_FADE_DELAY);
                moveHiddenTo(hitTime + SHROUD_RETURN_DELAY, 0, 0, 0, 0);
                moveTo(hitTime + SHROUD_RETURN_DELAY, hitTime + SHROUD_RETURN_DELAY + 0.05, 0, 0, 0, 0, LINEAR, 0);
            }
        }

        private void vanish() {
            double vanishTime = hasTarget ? 0.35 : Math.max(0.2, releaseTime);
            double reappearTime = hasTarget ? hitTime - 0.25 : vanishTime + 0.9;
            stretchThin(vanishTime, vanishTime + 0.15, true);
            hideAt(vanishTime + 0.15);
            if (hasTarget) {
                moveHiddenTo(reappearTime, targetX, targetRise, targetZ, 0);
                stretchThin(reappearTime, reappearTime + 0.15, false);
                stretchThin(hitTime + 0.25, hitTime + 0.4, true);
                hideAt(hitTime + 0.4);
                if (move.hitsFromBehind) {
                    behindStart = reappearTime;
                    behindEnd = hitTime + 0.4;
                }
                reappearTime = hitTime + 0.55;
            }
            moveHiddenTo(reappearTime, 0, 0, 0, 0);
            stretchThin(reappearTime, reappearTime + 0.15, false);
        }

        private void boreThrough() {
            double frontDistance = user.width() / 2 + 0.2;
            double overshoot = hits ? 1 : 1.6;
            double sideOffset;
            if (hits || !hasTarget) sideOffset = 0;
            else sideOffset = (targetWidth / 2 + 0.8) * overshoot;
            double exitTime;
            if (connects) exitTime = hitTime + move.hangTime;
            else exitTime = releaseTime + Math.max(0.05, hitTime - releaseTime) * overshoot;
            double exitDistance = Math.max(0, frontDistance
                    + ((hasTarget ? targetDistance - targetWidth * 0.4 : 0) - frontDistance) * overshoot - DRILL_REACH * height);
            hideAt(releaseTime);
            moveHiddenTo(exitTime, toWorldX(exitDistance, sideOffset), Math.max(0, targetRise + (targetHeight - height) / 2),
                    toWorldZ(exitDistance, sideOffset), 0);
            goHome(exitTime, Math.max(0.5, releaseTime + BORE_SECONDS - exitTime), 0.5 + 0.7 * height);
        }

        private void runInto() {
            if (move.hangTime > 0) {
                double stopsShortBy = Math.min(reach, NECK_REACH * height);
                dashTo(user, hitTime - move.hangTime, hitTime, targetX - facingX * stopsShortBy, targetRise,
                        targetZ - facingZ * stopsShortBy, 0, EASE_IN, 0);
                goHome(hitTime + TOSS_SECONDS, TOSS_HOME_SECONDS, 0.08 * height);
            } else if (move.userMovement == BattleMove.UserMovement.RUSH) {
                addRun(user, hitTime, targetX, targetRise, targetZ, move.leanScale, RUSH_SECONDS);
                goHome(hitTime + 0.1 + (move.hitCount - 1) * move.hitInterval, 0.45, 0.25 + 0.15 * height);
            } else {
                double pastDistance = contactDistance * CONTACT_SHARE * 2 + 0.8;
                addRun(user, hitTime, targetX, targetRise, targetZ, move.leanScale, DASH_SECONDS);
                moveTo(hitTime, hitTime + 0.2, targetX + facingX * pastDistance, targetRise, targetZ + facingZ * pastDistance, 0,
                        EASE_OUT, 0);
                goHome(hitTime + 0.35, 0.55, targetHeight + 0.3);
            }
        }

        private void hop() {
            squash(hitTime - 0.55, hitTime - 0.42);
            moveTo(hitTime - 0.42, hitTime - 0.2, 0, move.riseHeight > 0 ? move.riseHeight : 0.4 + 0.3 * height, 0, 0, EASE_OUT, 0);
            if (move.hangTime > 0) {
                swayStart = hitTime - 0.2;
                swayEnd = hitTime + move.hangTime + SINK_SECONDS;
                goHome(hitTime + move.hangTime, SINK_SECONDS, 0);
            } else {
                moveTo(hitTime - 0.2, hitTime, 0, 0, 0, 0, EASE_IN, 0);
            }
        }
    }

    private double toWorldX(double ahead, double right) { return facingX * ahead - facingZ * right; }
    private double toWorldZ(double ahead, double right) { return facingZ * ahead + facingX * right; }

    private static double getHideTime(int movePart, double hitTime) {
        if (movePart == GO_ONLY) return 0.75;
        return Math.min(0.6, hitTime * 0.5);
    }

    private void addSpin(BattleMove move, double hitTime, double releaseTime, int movePart) {
        boolean isOnTheSpot = move.userMovement == BattleMove.UserMovement.NONE || move.userMovement == BattleMove.UserMovement.SPIN;
        spinTurns = move.spinTurns;
        flipTurns = move.flipCount;
        spinStart = switch (move.userMovement) {
            case NONE, SPIN -> 0.2;
            case HOP -> hitTime - 0.42;
            case RUSH, DASH -> hitTime - 0.6;
            case LEAP -> 0.15;
            default -> movePart == GO_ONLY ? 0.13 : hitTime - 0.4;
        };

        spinEnd = isOnTheSpot ? hitTime + 0.2 : hitTime;
        if (spinTurns == Math.rint(spinTurns)) return;
        // If it strikes with its back it spins half a turn extra here, then turns around again later
        if (isOnTheSpot) {
            spinEnd = Math.max(0.4, Math.min(hitTime, releaseTime) - 0.05);
            spinStart = Math.max(0.1, spinEnd - 0.5);
        }

        turnBackStart = isOnTheSpot ? hitTime + TURN_BACK_DELAY : spinEnd + 0.15;
        turnBackEnd = Math.max(turnBackStart + (isOnTheSpot ? 0.4 : 0.3), getLegsEnd());
    }

    private void jumpThroughHoles(Body user, @Nullable Body target, double hitTime) {
        double height = user.height();
        double holeSize = height / 0.91;
        double holeDepth = 1.15 * holeSize;
        double sideAngle = Math.toRadians(100);
        double sideShare = Math.sin(sideAngle);
        double aheadShare = -Math.cos(sideAngle);
        double targetDistance = 0, exitDistance = 0;
        double targetRise = target == null ? 0 : target.y() - user.y();
        if (target != null) {
            targetDistance = Math.hypot(target.x() - user.x(), target.z() - user.z());
            exitDistance = target.width() / 2 + user.width() / 2 + holeSize;
        }

        double right = exitDistance * sideShare;
        double ahead = targetDistance + exitDistance * aheadShare;
        double exitTurn = Math.atan2(sideShare, -aheadShare);
        double hideTime = Math.min(0.7, hitTime * 0.45);
        double exitTime = hitTime - Math.min(0.95, hitTime - hideTime - 0.1);
        double jumpTime = Math.min(0.3, hideTime * 0.4);
        double exitSeconds = Math.min(0.36, (hitTime - exitTime) * 0.6);
        double returnTime = hitTime + 0.72;
        double homeTime = hitTime + 0.98;
        double holeAhead = ahead + holeDepth * aheadShare;
        double holeRight = right + holeDepth * sideShare;
        holePos = new double[]{user.x() + facingX * holeAhead - facingZ * holeRight, user.y() + targetRise,
                user.z() + facingZ * holeAhead + facingX * holeRight, facingZ * sideShare - facingX * aheadShare,
                -facingX * sideShare - facingZ * aheadShare};
        motion = time -> {
            if (time < hideTime) {
                double depthProgress = easeIn((time - jumpTime) / (hideTime - jumpTime));
                return moveInHole(height, 0, 0, holeDepth * depthProgress, 0, depthProgress, false);
            }
            if (time < (hideTime + exitTime) / 2) return moveInHole(height, 0, 0, holeDepth, 0, 1, true);
            if (time >= exitTime && time < returnTime) {
                double depthProgress = 1 - easeOut((time - exitTime) / exitSeconds) + easeIn((time - returnTime + 0.36) / 0.36);
                return moveInHole(height, right + depthProgress * holeDepth * sideShare, targetRise,
                        ahead + depthProgress * holeDepth * aheadShare, exitTurn, depthProgress, false);
            }
            if (time < (returnTime + homeTime) / 2) return moveInHole(height, holeRight, targetRise, holeAhead, exitTurn, 1, true);
            double depthProgress = time < homeTime ? 1 : 1 - easeOut((time - homeTime) / 0.36);
            return moveInHole(height, 0, 0, -holeDepth * depthProgress, 0, depthProgress, time < homeTime);
        };
        motionSeconds = homeTime + 0.36;
    }

    private static Motion moveInHole(double height, double right, double up, double ahead, double turn, double depthProgress,
            boolean hidden) {
        double size = 0.4 + 0.6 * (1 - depthProgress * depthProgress * depthProgress);
        return new Motion(right, up + (1 - size) * height * 0.6, ahead, turn, size, size, size, hidden);
    }

    private static double easeIn(double progress) { return EASE_IN.applyAsDouble(Math.max(0, progress)); }
    private static double easeOut(double progress) { return EASE_OUT.applyAsDouble(Math.min(1, progress)); }

    private void diveForEveryHit(Body user, double ahead, double missOffset, double targetRise, double depth, double hitTime, int hitCount,
            double every) {
        double riseLead = 0.62;
        double lastHit = hitTime + (hitCount - 1) * every;
        double hideTime = Math.min(0.42, hitTime - riseLead - 0.1);
        double staySeconds = 0.17;
        double sinkSeconds = 0.24;
        double homeDelay = 0.62;
        holePos = new double[]{user.x() + facingX * ahead - facingZ * missOffset, user.y() + targetRise,
                user.z() + facingZ * ahead + facingX * missOffset, facingX, facingZ};
        motion = time -> {
            if (time < hideTime) return Motion.at(0, -depth * easeIn((time - 0.1) / (hideTime - 0.1)), 0);
            if (time >= lastHit + homeDelay) return Motion.at(0, -depth * (1 - easeOut((time - lastHit - homeDelay) / 0.34)), 0);
            double sinceFirstRise = time - hitTime + riseLead;
            double sinceRise = sinceFirstRise - every * Math.max(0, Math.min(hitCount - 1, Math.floor(sinceFirstRise / every)));
            double depthProgress;
            if (sinceRise < 0) depthProgress = 1;
            else if (sinceRise < riseLead) depthProgress = 1 - easeOut(sinceRise / 0.24);
            else depthProgress = easeIn(Math.min(1, (sinceRise - riseLead - staySeconds) / sinkSeconds));
            boolean isAtHome = sinceRise < 0 && time < (hideTime + hitTime - riseLead) / 2
                    || time > lastHit + (staySeconds + sinkSeconds + homeDelay) / 2;
            boolean isHidden = depthProgress >= 1;
            if (isAtHome) return new Motion(0, -depth * depthProgress, 0, 0, 1, 1, 1, isHidden);
            return new Motion(missOffset, targetRise - depth * depthProgress, ahead, 0, 1, 1, 1, isHidden);
        };
        motionSeconds = lastHit + homeDelay + 0.34;
    }

    static UserPath createRun(Body user, Body target, double hitTime, boolean hits) {
        UserPath path = new UserPath(user, target);
        double contactDistance = (user.width() + target.width()) / 2;
        double missOffset = hits ? 0 : contactDistance + 0.4;
        double reach = Math.max(0, Math.hypot(target.x() - user.x(), target.z() - user.z()) - contactDistance * CONTACT_SHARE);
        path.addRun(user, hitTime, path.toWorldX(reach, missOffset), target.y() - user.y(), path.toWorldZ(reach, missOffset), 1,
                RUSH_SECONDS);
        path.goHome(hitTime + 0.1, 0.45, 0.25 + 0.15 * user.height());
        return path;
    }

    private void addRun(Body user, double hitTime, double x, double y, double z, double lean, double seconds) {
        double runStart = hitTime - seconds;
        double drawBack = Math.min(0.5, 0.15 + 0.12 * user.width());
        moveTo(Math.max(0.1, runStart - 0.35), runStart, -facingX * drawBack, 0, -facingZ * drawBack, Math.toRadians(-6) * lean,
                EASE_IN_OUT, 0);
        dashTo(user, runStart, hitTime, x, y, z, Math.toRadians(14) * lean, EASE_IN, 0);
    }

    private static double getPickUpSeconds(int movePart) {
        return movePart == GO_ONLY ? 0.55 : 0.4;
    }

    private static double getRiseSeconds(int movePart) {
        return movePart == GO_ONLY ? 0.55 : 0.3;
    }

    static UserPath createLifted(double height, Body user, Body target, double start, double end) {
        UserPath path = new UserPath(target, user);
        path.moveTo(start, start + LIFT_SECONDS, 0, height, 0, 0, EASE_IN_OUT, 0);
        path.goHome(end, SINK_SECONDS, 0);
        path.swayStart = start;
        path.swayEnd = end + SINK_SECONDS;
        return path;
    }

    static UserPath createMoved(DoubleFunction<Motion> motion, double start, double seconds, Body user, Body target) {
        UserPath path = new UserPath(target, user);
        path.motion = motion;
        path.motionStart = start;
        path.motionSeconds = seconds;
        return path;
    }

    static UserPath createTwirl(Body user, Body target, double start) {
        UserPath path = new UserPath(target, user);
        path.moveTo(start, start + 0.1, 0, 0, 0, 0, LINEAR, 0);
        path.spinTurns = 1;
        path.spinStart = start;
        path.spinEnd = start + 0.6;
        return path;
    }

    static UserPath createCarried(BattleMove move, Body user, double hitTime, int movePart) {
        UserPath path = new UserPath(null, null);
        double skyHeight = move.riseHeight > 0 ? move.riseHeight : SKY_HEIGHT + 2 * user.height();
        if (movePart != COME_ONLY) {
            path.moveTo(getPickUpSeconds(movePart), getPickUpSeconds(movePart) + getRiseSeconds(movePart), 0, skyHeight, 0, 0, EASE_IN, 0);
        }
        path.hideAt(path.getLegsEnd());
        path.staysAway = movePart == GO_ONLY;
        if (!path.staysAway) {
            path.moveHiddenTo(hitTime - 0.4, 0, skyHeight, 0, 0);
            path.moveTo(hitTime - 0.4, hitTime, 0, 0, 0, 0, EASE_IN, 0);
        }
        return path;
    }

    // Brings the Pokemon back from where a move took it. The offsets are how far it's really walked since then
    UserPath createWayBack(double time, double offsetX, double offsetY, double offsetZ) {
        Pose current = getPose(time);
        UserPath path = new UserPath(null, null);
        path.facingX = facingX;
        path.facingZ = facingZ;
        path.isFlying = isFlying;
        double y = current.y + offsetY;
        Stop start;
        if (current.hidden) {
            start = new Stop(0, y, 0, 0, Math.abs(y) < 0.1 ? 0.02 : 1, 1);
        } else {
            start = new Stop(current.x + offsetX, y, current.z + offsetZ, current.pitch, current.widthScale, current.heightScale);
            path.turnToUndo = Math.IEEEremainder(current.turn, 2 * Math.PI);
        }

        double distance = Math.sqrt(start.x * start.x + start.y * start.y + start.z * start.z);
        double seconds = Math.max(0.25, Math.min(0.6, distance * 0.05 + 0.15));
        path.legs.add(new Leg(0, seconds, start, path.lastStop, current.hidden ? EASE_OUT : EASE_IN_OUT, 0, false));
        return path;
    }

    private double getLegsEnd() { return legs.stream().mapToDouble(Leg::end).reduce(0, Math::max); }

    private void addLeg(double start, double end, Stop to, DoubleUnaryOperator easing, double arcHeight) {
        legs.add(new Leg(start, end, lastStop, to, easing, arcHeight, false));
        lastStop = to;
    }

    private void moveTo(double start, double end, double x, double y, double z, double pitch, DoubleUnaryOperator easing,
            double arcHeight) {
        double legStart = Math.max(start, getLegsEnd());
        addLeg(legStart, Math.max(legStart + 0.05, end), new Stop(x, y, z, pitch, 1, 1), easing, arcHeight);
    }

    private void hideAt(double at) { legs.add(new Leg(at, at, lastStop, lastStop, LINEAR, 0, true)); }

    private void moveHiddenTo(double at, double x, double y, double z, double pitch) {
        lastStop = new Stop(x, y, z, pitch, lastStop.width, lastStop.height);
        hideAt(Math.max(at, getLegsEnd()));
    }

    private void squash(double start, double end) {
        addLeg(Math.max(0, start), end, lastStop.withSize(1.06, 0.86), EASE_IN_OUT, 0);
    }

    private void stretchThin(double start, double end, boolean vanishes) {
        if (vanishes) addLeg(start, end, lastStop.withSize(0.02, 1.25), EASE_IN, 0);
        else addLeg(start, end, lastStop.withSize(1, 1), EASE_OUT, 0);
    }

    private void dashTo(Body user, double start, double end, double x, double y, double z, double pitch, DoubleUnaryOperator easing,
            double arcHeight) {
        setDash(user, start, end, x, y, z);
        moveTo(start, end, x, y, z, pitch, easing, arcHeight);
    }

    private void setDash(Body user, double start, double end, double x, double y, double z) {
        dashStart = start;
        dashSeconds = end - start;
        dashFromPos = new double[]{user.x() + lastStop.x, user.y() + lastStop.y, user.z() + lastStop.z};
        dashToPos = new double[]{user.x() + x, user.y() + y, user.z() + z};
    }

    private void goHome(double start, double seconds, double arcHeight) {
        moveTo(start, start + seconds, 0, 0, 0, 0, EASE_IN_OUT, arcHeight);
    }

    Pose getPose(double time) {
        if (motion != null) {
            if (time < motionStart || time >= motionStart + motionSeconds) return Pose.STILL;
            Motion now = motion.apply(time - motionStart);
            return new Pose(toWorldX(now.ahead, now.right), now.up, toWorldZ(now.ahead, now.right), 0, now.turn,
                    Math.max(0.02, now.width), Math.max(0.02, now.height), Math.max(0.02, now.depth), now.hidden);
        }

        double spinProgress = spinEnd > spinStart ? smooth((time - spinStart) / (spinEnd - spinStart)) : 0;
        double turn = 2 * Math.PI * spinTurns * spinProgress;
        double flip = 2 * Math.PI * flipTurns * spinProgress;
        if (turnBackEnd > turnBackStart) turn += Math.PI * smooth((time - turnBackStart) / (turnBackEnd - turnBackStart));
        if (time >= behindStart && time < behindEnd) turn += Math.PI;
        if (turnToUndo != 0) turn += turnToUndo * (1 - smooth(time / getLegsEnd()));
        Leg current = null;
        for (Leg leg : legs) if (time >= leg.start) current = leg;
        if (current == null) return new Pose(0, 0, 0, flip, turn, 1, 1, 1, false);
        double progress;
        if (current.end - current.start < 1e-6) progress = 1;
        else progress = Math.min(1, (time - current.start) / (current.end - current.start));
        double swayPhase = 2 * Math.PI * SWAYS_PER_SECOND * (time - swayStart);
        double swayStrength = 0;
        if (swayEnd > swayStart) swayStrength = smooth(Math.min(time - swayStart, swayEnd - time) / SINK_SECONDS);
        double sideSway = swayStrength * SWAY_DISTANCE * Math.sin(swayPhase);
        double upSway = swayStrength * SWAY_DISTANCE * 0.6 * Math.sin(1.7 * swayPhase);
        double pitchSway = swayStrength * SWAY_ANGLE * Math.sin(1.3 * swayPhase);

        Stop from = current.from, to = current.to;
        double eased = current.easing.applyAsDouble(progress);
        double x = MaxMoveFx.lerp(from.x, to.x, eased) - facingZ * sideSway;
        double y = MaxMoveFx.lerp(from.y, to.y, eased) + current.arcHeight * 4 * progress * (1 - progress) + upSway;
        double z = MaxMoveFx.lerp(from.z, to.z, eased) + facingX * sideSway;
        double pitch = MaxMoveFx.lerp(from.pitch, to.pitch, smooth(progress / LEAN_SHARE)) + flip + pitchSway;
        double width = MaxMoveFx.lerp(from.width, to.width, eased);
        double height = MaxMoveFx.lerp(from.height, to.height, eased);
        return new Pose(x, y, z, pitch, turn, width, height, width, current.hidden);
    }

    boolean isAway() { return staysAway; }

    static double getSecondsAfterHit(BattleMove.UserMovement movement) {
        return switch (movement) {
            case CLEAVE -> CUT_STAND_SECONDS + CUT_HOME_SECONDS;
            case CHARGE -> RAM_SECONDS + CHARGE_HOME_SECONDS;
            default -> 0.6;
        };
    }

    double getEndTime() {
        return Math.max(motionStart + motionSeconds, Math.max(getLegsEnd(), Math.max(spinEnd, turnBackEnd)));
    }
}
