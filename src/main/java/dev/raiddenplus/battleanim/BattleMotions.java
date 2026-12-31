package dev.raiddenplus.battleanim;

import dev.raiddenplus.battleanim.gestures.Gesture;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.battleanim.ModelParts.*;

public final class BattleMotions {
    public static final int NONE = 0;
    public static final int THROW = 1;
    public static final int RECALL = 2;
    public static final int TRANSFORM = 3;

    static final double THROW_RELEASE = 0.72;
    static final double THROW_SECONDS = 1.5;
    static final double FLIGHT_SECONDS = 0.5;
    static final double RECALL_BALL_AWAY = 1.2;

    static final double RECALL_SECONDS = 1.45;
    private static final double STANCE_FADE_SECONDS = 0.25;
    private static final double ACT_FADE_SECONDS = 0.12;
    private static final double ACT_BLEND_SECONDS = 0.25;

    private static final double LEG_LENGTH = 12;
    private static final double HIP_OFFSET = 1.9;
    private static final double MAX_ARM_SWING = 45;
    private static final double MAX_HEAD_TIP = 30;
    private static final double GRIP_DOWN_ARM = 8.5;
    private static final double BIG_BALL_GAP = 0.3;
    static final double ORB_SCALE = 1.2;
    static final double ORB_RADIUS = 5 * 0.5 * ORB_SCALE;

    // How a trainer is standing. Arms are degrees on top of the lean and feet are pixels from the middle
    public static final class BodyPose {
        public double hipX, hipZ;
        public double upperBodyY;
        public double lean;
        public double twist;
        public double sideLean;
        public double headPitch, headYaw;
        public double headRoll;
        public double rightFootX, rightFootZ;
        public double leftFootX, leftFootZ;
        public double yaw;
        public double jumpHeight;
        public double gripStrength;
        public final double[] rightArm = new double[3];
        public final double[] leftArm = new double[3];
        public double bigBallRadius;
        public double bigBallX, bigBallY, bigBallZ;
        public double bigBallInPlace;
        public double leftArmLift;
        public double rightArmLift;
        public double rightFootLift;
        public double leftFootLift;
        public double rightFootTurn;
        public double leftFootTurn;
        public double feetPlanted;
        public double hipTurn;

        static BodyPose between(BodyPose from, BodyPose to, double weight) {
            if (weight <= 0) return from;
            if (weight >= 1) return to;

            BodyPose mixed = new BodyPose();
            for (int i = 0; i < 3; i++) {
                mixed.rightArm[i] = mixAngle(from.rightArm[i], to.rightArm[i], weight);
                mixed.leftArm[i] = mixAngle(from.leftArm[i], to.leftArm[i], weight);
            }
            mixed.lean = mixAngle(from.lean, to.lean, weight);
            mixed.twist = mixAngle(from.twist, to.twist, weight);
            mixed.sideLean = mixAngle(from.sideLean, to.sideLean, weight);
            mixed.headPitch = mixAngle(from.headPitch, to.headPitch, weight);
            mixed.headYaw = mixAngle(from.headYaw, to.headYaw, weight);
            mixed.headRoll = mixAngle(from.headRoll, to.headRoll, weight);
            mixed.yaw = mixAngle(from.yaw, to.yaw, weight);
            mixed.hipX = mix(from.hipX, to.hipX, weight);
            mixed.hipZ = mix(from.hipZ, to.hipZ, weight);
            mixed.upperBodyY = mix(from.upperBodyY, to.upperBodyY, weight);
            mixed.rightFootX = mix(from.rightFootX, to.rightFootX, weight);
            mixed.rightFootZ = mix(from.rightFootZ, to.rightFootZ, weight);
            mixed.leftFootX = mix(from.leftFootX, to.leftFootX, weight);
            mixed.leftFootZ = mix(from.leftFootZ, to.leftFootZ, weight);
            mixed.jumpHeight = mix(from.jumpHeight, to.jumpHeight, weight);
            mixed.gripStrength = mix(from.gripStrength, to.gripStrength, weight);
            mixed.bigBallRadius = mix(from.bigBallRadius, to.bigBallRadius, weight);
            mixed.bigBallX = mix(from.bigBallX, to.bigBallX, weight);
            mixed.bigBallY = mix(from.bigBallY, to.bigBallY, weight);
            mixed.bigBallZ = mix(from.bigBallZ, to.bigBallZ, weight);
            mixed.bigBallInPlace = mix(from.bigBallInPlace, to.bigBallInPlace, weight);
            mixed.leftArmLift = mix(from.leftArmLift, to.leftArmLift, weight);
            mixed.rightArmLift = mix(from.rightArmLift, to.rightArmLift, weight);
            // Everything else stays 0 since only the Mega scenes use it
            return mixed;
        }

        // Turns the shortest way from one pose to the next. After a throw the arm would spin all the way back around without this
        private static double mixAngle(double from, double to, double weight) {
            return from + Math.IEEEremainder(to - from, 360) * weight;
        }
    }

    public static void applyStance(BodyPose body, double age) {
        double breath = wave(age, 4.4, 0);
        double shift = 0.65 * wave(age, 8.7, 0) + 0.35 * wave(age, 13.1, 1.3);
        body.lean = 6 - 0.8 * breath;
        body.upperBodyY = -0.25 * breath;
        body.twist = 12 + 1.2 * wave(age, 6.3, 0.7);
        body.hipZ = -0.5;
        body.hipX = 0.7 * shift;
        body.sideLean = -1.4 * shift;
        body.rightFootX = -1.9;
        body.leftFootX = 1.9;
        body.rightFootZ = 1.5;
        body.leftFootZ = -2.5;
        body.rightArm[0] = -17 + 1.5 * breath;
        body.rightArm[2] = 12 + 1.2 * breath;
        body.leftArm[0] = -30 + breath;
        body.leftArm[2] = -12 - 1.2 * breath;
        body.headPitch = 1 + 0.9 * wave(age, 5.3, 1);
        body.headYaw = 1.4 * wave(age, 6.1, 0) + 0.5 * wave(age, 2.7, 2);
        body.headRoll = 0.8 * shift;
    }

    private static double wave(double age, double seconds, double phase) {
        return Math.sin(age * 2 * Math.PI / seconds + phase);
    }

    private static void applyThrow(BodyPose body, double time, double aim) {
        double release = THROW_RELEASE;
        double end = THROW_SECONDS;
        if (time <= 0 || time >= end) return;

        body.twist += curve(time, 0, 0, 0.12, -4, 0.30, 12, 0.48, 38, 0.56, 35, 0.64, 8, release, -14, 0.86, -30, 1.0, -26, 1.2, -6, 1.38,
                2, end, 0);
        body.lean += curve(time, 0, 0, 0.12, 1.5, 0.30, -2, 0.48, -11, 0.60, -5, release, 8, 0.86, 14, 1.0, 11, 1.25, 2, 1.4, -0.8, end, 0);
        body.sideLean += curve(time, 0, 0, 0.30, -1, 0.48, -4, 0.62, 0, 0.86, 4, 1.1, 2, end, 0);
        body.hipZ += curve(time, 0, 0, 0.12, 0.2, 0.48, 1.4, 0.62, -0.6, 0.86, -2.4, 1.05, -2.2, 1.35, 0.15, end, 0);
        body.hipX += curve(time, 0, 0, 0.48, -0.9, 0.70, 0.2, 0.90, 0.8, end, 0);
        body.upperBodyY += curve(time, 0, 0, 0.12, 0.35, 0.30, -0.1, 0.48, 0.1, release, 0.35, 0.86, 0.5, 1.1, 0.2, end, 0);
        body.leftFootZ += curve(time, 0, 0, 0.40, 0.6, 0.50, 0.4, 0.62, -4.0, 0.66, -4.2, 1.05, -4.0, 1.25, -0.6, 1.4, 0.15, end, 0);
        body.leftFootX += curve(time, 0, 0, 0.62, -0.5, 1.05, -0.5, 1.4, 0, end, 0);
        body.rightArm[0] += curve(time, 0, 0, 0.12, 10, 0.32, 75, 0.48, 152, 0.60, 146, release, 192, 0.80, 258, 0.92, 318, 1.05, 338, 1.3,
                357, 1.42, 364, end, 360);
        body.rightArm[2] += curve(time, 0, 0, 0.12, 2, 0.32, 8, 0.50, 17, 0.57, 1, 0.63, -8, release, -18, 0.82, -19, 0.95, -24, 1.08, -22,
                1.3, -4, 1.42, 1, end, 0);
        body.leftArm[0] += curve(time, 0, 0, 0.12, 4, 0.30, -26, 0.48, -64, 0.58, -68, release, -16, 0.82, 29, 0.95, 42, 1.08, 38, 1.3, 4,
                1.42, -2, end, 0);
        body.leftArm[2] += curve(time, 0, 0, 0.12, 2, 0.30, -2, 0.48, -6, 0.58, -4, release, -10, 0.82, -12, 0.95, -8, 1.08, -6, 1.3, -1,
                1.42, 0.5, end, 0);
        body.headPitch += curve(time, 0, 0, 0.12, 2, 0.48, -1, 0.60, 1, release, -5, 0.86, -9, 1.0, 7, 1.08, 5, 1.3, 1, end, 0);
        body.headRoll += curve(time, 0, 0, 0.48, -2, 0.60, 3, release, 5, 0.86, 4, 1.05, 2, end, 0);
        double aimTurn = aim * curve(time, 0, 0, 0.30, 1, 1.1, 1, end, 0);
        body.twist += 0.5 * aimTurn;
        body.rightArm[1] += 0.5 * aimTurn * curve(time, 0, 1, 0.48, 1, 0.58, 0.2, 0.80, 0.2, 0.92, 1, end, 1);
        body.leftArm[1] += 0.5 * aimTurn;
        body.headYaw += aimTurn * curve(time, 0, 0.3, 0.50, 0.3, 0.62, 0.55, 0.84, 0.6, 1.0, 1.05, 1.1, 0.95, end, 1);
        body.headYaw += curve(time, 0, 0, 0.46, 0, 0.60, 15, 0.70, 7, 0.80, -4, 0.90, -6, 1.05, 0, end, 0);
    }

    private static void applyRecall(BodyPose body, double time, double aim) {
        double caught = 0.6;
        double lowerStart = 0.9;
        double end = RECALL_SECONDS;
        if (time <= 0 || time >= end) return;

        body.rightArm[0] += curve(time, 0, 0, 0.08, 9, 0.30, -76, 0.42, -66, caught, -63, caught + 0.09, -80, caught + 0.22, -69, lowerStart,
                -68, 1.12, -16, 1.28, 6, end, 0);
        body.rightArm[2] += curve(time, 0, 0, 0.08, 2, 0.30, -6, 0.42, -5, lowerStart, -5, 1.12, -1, 1.28, 2, end, 0);
        body.leftArm[0] += curve(time, 0, 0, 0.30, 24, 0.42, 20, lowerStart, 20, 1.2, -4, end, 0);
        body.leftArm[2] += curve(time, 0, 0, 0.30, -12, 0.42, -10, lowerStart, -10, 1.2, 1, end, 0);
        body.twist += curve(time, 0, 0, 0.08, 3, 0.30, -12, 0.42, -9, lowerStart, -9, 1.12, 2, 1.28, 1, end, 0);
        body.lean += curve(time, 0, 0, 0.30, 4, 0.42, 3, caught, 4.5, caught + 0.08, 2, caught + 0.2, 4, lowerStart, 4, 1.12, -0.5, end, 0);
        body.upperBodyY += curve(time, 0, 0, 0.08, 0.25, 0.30, -0.15, 0.42, 0.05, caught, 0, caught + 0.08, -0.35, caught + 0.2, 0, end, 0);
        body.hipZ += curve(time, 0, 0, 0.30, -0.8, lowerStart, -0.8, 1.3, 0.1, end, 0);
        body.headPitch += curve(time, 0, 0, 0.30, 5, caught, 3, caught + 0.08, 1, lowerStart, 3, 1.2, -1, end, 0);
        double aimTurn = aim * curve(time, 0, 0, 0.30, 1, lowerStart, 1, 1.25, 0, end, 0);
        body.twist += 0.4 * aimTurn;
        body.rightArm[1] += 0.6 * aimTurn;
        body.headYaw += 0.7 * aimTurn;
    }

    static void poseRig(Rig rig, BodyPose body) {
        double hipTurn = Math.toRadians(body.hipTurn);
        double legInset = HIP_OFFSET * (1 - Math.cos(hipTurn));
        double legShift = HIP_OFFSET * Math.sin(hipTurn);
        double[] rightSwing = getLegSwing(body.rightFootX - body.hipX - legInset, body.rightFootZ - body.hipZ - legShift);
        double[] leftSwing = getLegSwing(body.leftFootX - body.hipX + legInset, body.leftFootZ - body.hipZ + legShift);
        double[] hip = {body.hipX, 12 + LEG_LENGTH - mix(Math.max(rightSwing[2], leftSwing[2]), Math.min(rightSwing[2], leftSwing[2]),
                body.feetPlanted) - body.jumpHeight, body.hipZ};
        double lean = Math.toRadians(body.lean);
        double twist = Math.toRadians(body.twist);
        double side = Math.toRadians(body.sideLean);
        double[] torso = Quat.fromEuler(lean, twist, side);
        double[] neck = add(hip, Quat.rotate(torso, new double[]{0, -12, 0}));
        neck[1] += body.upperBodyY;
        setPart(rig.parts[BODY], neck, lean, twist, side);
        float[] head = rig.parts[HEAD];
        setPart(head, neck, head[X_ROT] + Math.toRadians(body.headPitch + body.lean * 0.4), head[Y_ROT] + Math.toRadians(body.headYaw),
                Math.toRadians(body.headRoll + body.sideLean * 0.5));
        for (int part = RIGHT_ARM; part <= LEFT_ARM; part++) {
            float[] arm = rig.parts[part];
            double[] armTurn = part == RIGHT_ARM ? body.rightArm : body.leftArm;
            double[] shoulder = add(hip, Quat.rotate(torso, new double[]{arm[X], arm[Y] - 12, 0}));
            shoulder[1] += body.upperBodyY;
            setPart(arm, shoulder, Math.toRadians(armTurn[0]) + lean, Math.toRadians(armTurn[1]) + twist,
                    Math.toRadians(armTurn[2]) + side);
            arm[Y] -= (float) (part == RIGHT_ARM ? body.rightArmLift : body.leftArmLift);
        }

        placeLeg(rig.parts[RIGHT_LEG], hip, legInset, legShift, rightSwing, body, body.rightFootLift, body.hipTurn + body.rightFootTurn);
        placeLeg(rig.parts[LEFT_LEG], hip, -legInset, -legShift, leftSwing, body, body.leftFootLift, body.hipTurn - body.leftFootTurn);
        if (body.yaw != 0) turnRig(rig, body.yaw);
        keepArmsOffHead(rig, body.gripStrength);
    }

    private static double[] getLegSwing(double dx, double dz) {
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > 0.95 * LEG_LENGTH) {
            dx *= 0.95 * LEG_LENGTH / distance;
            dz *= 0.95 * LEG_LENGTH / distance;
        }
        double down = Math.sqrt(LEG_LENGTH * LEG_LENGTH - dx * dx - dz * dz);
        return new double[]{Math.asin(dz / LEG_LENGTH), Math.atan2(-dx, down), down};
    }

    private static void placeLeg(float[] leg, double[] hip, double legInset, double legShift, double[] swing, BodyPose body, double lift,
            double turn) {
        double y = mix(hip[1], 2 * LEG_LENGTH - LEG_LENGTH * Math.cos(swing[0]) * Math.cos(swing[1]) - body.jumpHeight, body.feetPlanted)
                - lift;
        setPart(leg, new double[]{leg[X] + hip[0] + legInset, y, hip[2] + legShift}, swing[0], 0, swing[1]);
        if (turn != 0) setRotation(leg, Quat.multiply(getRotation(leg), Quat.fromEuler(0, Math.toRadians(turn), 0)));
    }

    private static void setPart(float[] part, double[] pos, double x, double y, double z) {
        for (int i = 0; i < 3; i++) part[i] = (float) pos[i];
        part[X_ROT] = (float) x;
        part[Y_ROT] = (float) y;
        part[Z_ROT] = (float) z;
    }

    // Some poses put the arm through the head so this swings the arm out and tips the head away
    private static void keepArmsOffHead(Rig rig, double gripStrength) {
        for (int arm = RIGHT_ARM; arm <= LEFT_ARM; arm++) {
            if (getHeadOverlap(rig, arm) <= 0) continue;
            double strength = 1 - Math.max(0, Math.min(1, gripStrength));
            if (strength > 0) swingOut(rig, arm, strength);
            if (getHeadOverlap(rig, arm) > 0) tipHead(rig, arm);
        }
    }

    private static double[] getMiddle(Rig rig, int part) {
        if (part == HEAD) return getPointOnPart(rig.parts[HEAD], 0, -4, 0);
        return getPointOnPart(rig.parts[part], part == RIGHT_ARM ? -1 : 1, 6.5, 0);
    }

    private static double getHeadOverlap(Rig rig, int arm) {
        double[] offset = subtract(getMiddle(rig, HEAD), getMiddle(rig, arm));
        if (dot(offset, offset) > 136) return 0;

        double[][] armAxes = getAxes(rig.parts[arm]);
        double[][] headAxes = getAxes(rig.parts[HEAD]);
        double[] armHalfSize = {2, 3.5, 2};
        double[] headHalfSize = {4.1, 4.1, 4.1};
        // Checks if the arm goes through the head. They aren't touching if there's a gap along any of these
        double[][] gapAxes = new double[15][];
        for (int i = 0; i < 3; i++) {
            gapAxes[i] = armAxes[i];
            gapAxes[3 + i] = headAxes[i];
            for (int j = 0; j < 3; j++) gapAxes[6 + 3 * i + j] = cross(armAxes[i], headAxes[j]);
        }

        double smallestOverlap = Double.MAX_VALUE;
        for (double[] axis : gapAxes) {
            double length = getLength(axis);
            if (length < 1e-6) continue;
            double[] direction = scale(axis, 1 / length);
            double reach = 0;
            for (int i = 0; i < 3; i++) {
                reach += armHalfSize[i] * Math.abs(dot(armAxes[i], direction)) + headHalfSize[i] * Math.abs(dot(headAxes[i], direction));
            }
            double overlap = reach - Math.abs(dot(offset, direction));
            if (overlap < smallestOverlap) smallestOverlap = overlap;
        }
        return smallestOverlap;
    }

    private static double[][] getAxes(float[] part) {
        double[] rotation = getRotation(part);
        return new double[][]{Quat.rotate(rotation, new double[]{1, 0, 0}), Quat.rotate(rotation, new double[]{0, 1, 0}),
                Quat.rotate(rotation, new double[]{0, 0, 1})};
    }

    private static void swingOut(Rig rig, int arm, double strength) {
        double[] armRotation = getRotation(rig.parts[arm]);
        double[] armDirection = Quat.rotate(armRotation, new double[]{0, 1, 0});
        double[] awayFromHead = subtract(getMiddle(rig, arm), getMiddle(rig, HEAD));
        double[] axis = cross(armDirection, scale(awayFromHead, 1 / Math.max(1e-9, getLength(awayFromHead))));
        if (getLength(axis) < 0.3) {
            axis = cross(armDirection, Quat.rotate(getRotation(rig.parts[BODY]), new double[]{arm == RIGHT_ARM ? -1 : 1, 0, 0}));
        }
        if (getLength(axis) < 1e-6) return;
        axis = normalise(axis);
        turnAround(rig.parts[arm], armRotation, axis, findClearingTurn(rig, arm, arm, armRotation, axis, MAX_ARM_SWING) * strength);
    }

    private static void tipHead(Rig rig, int arm) {
        float[] head = rig.parts[HEAD];
        double[] headRotation = getRotation(head);
        double[] headUp = Quat.rotate(headRotation, new double[]{0, -1, 0});
        double[] toArm = subtract(getMiddle(rig, arm), new double[]{head[X], head[Y], head[Z]});
        double[] axis = cross(addScaled(toArm, headUp, -dot(toArm, headUp)), headUp);
        if (getLength(axis) < 1e-6) return;
        axis = normalise(axis);
        turnAround(head, headRotation, axis, findClearingTurn(rig, HEAD, arm, headRotation, axis, MAX_HEAD_TIP));
    }

    private static double findClearingTurn(Rig rig, int part, int arm, double[] rotation, double[] axis, double maxDegrees) {
        double low = 0;
        double high = maxDegrees;
        turnAround(rig.parts[part], rotation, axis, high);
        if (getHeadOverlap(rig, arm) > 0) return high;
        for (int i = 0; i < 16; i++) {
            double middle = (low + high) / 2;
            turnAround(rig.parts[part], rotation, axis, middle);
            if (getHeadOverlap(rig, arm) <= 0) high = middle;
            else low = middle;
        }
        return high;
    }

    private static void turnAround(float[] part, double[] rotation, double[] axis, double degrees) {
        double halfAngle = Math.toRadians(degrees) / 2;
        double[] turn = scale(axis, Math.sin(halfAngle));
        setRotation(part, Quat.multiply(new double[]{turn[0], turn[1], turn[2], Math.cos(halfAngle)}, rotation));
    }

    private static void turnRig(Rig rig, double yaw) {
        double angle = Math.toRadians(yaw);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double[] turn = Quat.fromEuler(0, angle, 0);
        for (float[] part : rig.parts) {
            double x = part[X], z = part[Z];
            part[X] = (float) (x * cos + z * sin);
            part[Z] = (float) (-x * sin + z * cos);
            setRotation(part, Quat.multiply(turn, getRotation(part)));
        }
    }

    // Mixes a pose into the model. The legs have their own weight since they might still be walking
    static void blend(Rig rig, BodyPose body, double upperWeight, double legWeight) {
        blendPose(rig, rig.copy(), body, upperWeight, legWeight);
    }

    public static void blendWithHead(Rig rig, BodyPose body, double weight) {
        Rig posed = rig.copy();
        posed.parts[HEAD] = new float[6];
        blendPose(rig, posed, body, weight, weight);
    }

    private static void blendPose(Rig rig, Rig posed, BodyPose body, double upperWeight, double legWeight) {
        poseRig(posed, body);
        for (int i = 0; i < 6; i++) {
            float[] from = rig.parts[i], to = posed.parts[i];
            double weight = i < RIGHT_LEG ? upperWeight : legWeight;
            if (weight <= 0) continue;
            if (weight >= 1) {
                rig.parts[i] = to;
                continue;
            }
            for (int k = X; k <= Z; k++) from[k] = (float) mix(from[k], to[k], weight);
            setRotation(from, Quat.slerp(getRotation(from), getRotation(to), weight));
        }
    }

    public static void gripBigBall(BodyPose body, double weight, double fromBelow) {
        if (weight <= 0 || body.bigBallRadius <= 0) return;

        body.gripStrength = Math.max(body.gripStrength, Math.min(1, weight));
        double lean = Math.toRadians(body.lean);
        double twist = Math.toRadians(body.twist);
        double side = Math.toRadians(body.sideLean);
        double[] torso = Quat.fromEuler(lean, twist, side);
        double[] centre = Quat.rotate(torso, new double[]{body.bigBallX, body.bigBallY - 12, body.bigBallZ});
        double gripRadius = body.bigBallRadius + BIG_BALL_GAP;
        for (int sign = -1; sign <= 1; sign += 2) {
            double[] arm = sign < 0 ? body.rightArm : body.leftArm;
            double[] armRotation = Quat.fromEuler(Math.toRadians(arm[0]) + lean, Math.toRadians(arm[1]) + twist,
                    Math.toRadians(arm[2]) + side);
            double[] toBall = subtract(centre, Quat.rotate(torso, new double[]{5 * sign, -10, 0}));
            double[] idealHand = addScaled(toBall, normalise(Quat.rotate(torso, new double[]{sign, fromBelow, -0.15})), gripRadius);
            double[] handDirection = normalise(Quat.rotate(armRotation, new double[]{-sign, GRIP_DOWN_ARM, 0}));
            double[] wantedDirection = normalise(findHandOnBall(toBall, idealHand, armRotation, gripRadius));
            double[] axis = cross(handDirection, wantedDirection);
            double[] turn = {axis[0], axis[1], axis[2], 1 + dot(handDirection, wantedDirection)};
            if (getLength(turn) < 1e-9) continue;
            double[] angles = Quat.toEuler(Quat.multiply(normalise(turn), armRotation));
            double[] wantedArm = {Math.toDegrees(angles[0] - lean), Math.toDegrees(angles[1] - twist), Math.toDegrees(angles[2] - side)};
            for (int i = 0; i < 3; i++) arm[i] += Math.IEEEremainder(wantedArm[i] - arm[i], 360) * Math.min(1, weight);
        }
    }

    private static double[] findHandOnBall(double[] toBall, double[] idealHand, double[] armRotation, double gripRadius) {
        double reach = Math.sqrt(1 + GRIP_DOWN_ARM * GRIP_DOWN_ARM);
        double distance = getLength(toBall);
        double[] axis = normalise(toBall);
        if (distance >= reach + gripRadius || distance <= Math.abs(reach - gripRadius)) return scale(axis, reach);
        double along = (distance * distance + reach * reach - gripRadius * gripRadius) / (2 * distance);
        double[] centre = scale(axis, along);
        double[] offset = subtract(idealHand, centre);
        offset = addScaled(offset, axis, -dot(offset, axis));
        if (getLength(offset) < 1e-9) offset = Quat.rotate(armRotation, new double[]{0, 0, 1});
        return addScaled(centre, offset, Math.sqrt(Math.max(0, reach * reach - along * along)) / Math.max(1e-9, getLength(offset)));
    }

    static double[] getBigBallPosition(float[] torso, float[] rightArm, boolean slim, BodyPose body) {
        double[] ballPos = getPointOnPart(torso, body.bigBallX, body.bigBallY, body.bigBallZ);
        if (body.bigBallInPlace >= 1) return ballPos;
        double[] palm = getPalmPosition(rightArm, slim);
        return addScaled(palm, subtract(ballPos, palm), Math.max(0, body.bigBallInPlace));
    }

    static double[] getPalmPosition(float[] arm, boolean slim) {
        return getPointOnPart(arm, slim ? -0.5 : -1, 10.5, -0.6);
    }

    static double[] getOrbPosition(float[] rightArm, boolean slim) {
        return getPointOnPart(rightArm, slim ? -0.5 : -1, 8 + ORB_RADIUS, 0);
    }

    static double[] getOrbFrontPosition(float[] rightArm, boolean slim) {
        return add(getOrbPosition(rightArm, slim), new double[]{0, 0, -ORB_RADIUS});
    }

    static double[] getStonePosition(float[] arm, boolean left, boolean slim) {
        int sign = left ? 1 : -1;
        return add(getPointOnPart(arm, sign * 3.75, 8, 0), new double[]{slim ? -0.5 * sign : 0, 0, 0});
    }

    static double[] toBlocks(double[] pixels, double bodyYaw, double scale) {
        double x = -pixels[0] / 16 * scale, z = pixels[2] / 16 * scale;
        double cos = -Math.cos(Math.toRadians(bodyYaw)), sin = Math.sin(Math.toRadians(bodyYaw));
        return new double[]{x * cos + z * sin, (1.501 - pixels[1] / 16) * scale, -x * sin + z * cos};
    }

    private static double[] getPointOnPart(float[] part, double x, double y, double z) {
        return add(new double[]{part[X], part[Y], part[Z]}, Quat.rotate(getRotation(part), new double[]{x, y, z}));
    }

    private static double[] getRotation(float[] part) {
        return Quat.fromEuler(part[X_ROT], part[Y_ROT], part[Z_ROT]);
    }

    private static void setRotation(float[] part, double[] rotation) {
        double[] angles = Quat.toEuler(rotation);
        for (int i = 0; i < 3; i++) part[X_ROT + i] = (float) angles[i];
    }

    private static double[] add(double[] a, double[] b) { return addScaled(a, b, 1); }
    private static double[] subtract(double[] a, double[] b) { return addScaled(a, b, -1); }
    private static double[] normalise(double[] a) { return scale(a, 1 / getLength(a)); }
    private static double getLength(double[] a) { return Math.sqrt(dot(a, a)); }

    private static double[] addScaled(double[] a, double[] b, double factor) {
        double[] sum = a.clone();
        for (int i = 0; i < a.length; i++) sum[i] += b[i] * factor;
        return sum;
    }

    private static double[] scale(double[] a, double factor) {
        double[] scaled = a.clone();
        for (int i = 0; i < a.length; i++) scaled[i] *= factor;
        return scaled;
    }

    private static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += a[i] * b[i];
        return sum;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static final class TrainerTimeline {
        private final double phase;
        private double battleStart = Double.NaN;
        private double battleEnd = Double.NaN;
        private StartedMotion current;
        private StartedMotion previous;

        private record StartedMotion(int kind, double start, double aim, Gesture gesture) {
            StartedMotion movedEarlier(double seconds) {
                return new StartedMotion(kind, start - seconds, aim, gesture);
            }

            double length() {
                if (kind == THROW) return THROW_SECONDS;
                return kind == RECALL ? RECALL_SECONDS : gesture.length();
            }

            void apply(BodyPose body, double now) {
                double time = now - start;
                switch (kind) {
                    case THROW -> applyThrow(body, time, aim);
                    case RECALL -> applyRecall(body, time, aim);
                    default -> {
                        body.gripStrength = 0;
                        gesture.apply(body, time, aim);
                    }
                }
            }
        }

        TrainerTimeline(double phase) { this.phase = phase; }
        private boolean isInBattle() { return !Double.isNaN(battleStart) && Double.isNaN(battleEnd); }
        double getSecondsSinceBattle(double now) { return now - battleEnd; }

        void setInBattle(boolean starting, double now) {
            if (starting == isInBattle()) return;
            if (starting) {
                // If it's still fading out this undoes smooth() to carry on from where it was
                battleStart = now - STANCE_FADE_SECONDS * (0.5 - Math.sin(Math.asin(1 - 2 * getStanceWeight(now)) / 3));
                battleEnd = Double.NaN;
            } else {
                battleEnd = now;
            }
        }

        void start(int kind, double now, double aim) { start(kind, now, aim, null); }

        void start(int kind, double now, double aim, @Nullable Gesture gesture) {
            previous = getCurrentKind(now) == NONE ? null : current;
            current = new StartedMotion(kind, now, Math.max(-45, Math.min(45, aim)), gesture);
        }

        void skipAhead(double seconds) {
            current = current.movedEarlier(seconds);
            if (previous != null) previous = previous.movedEarlier(seconds);
        }

        void changeHold(double holdSeconds, double now) {
            Gesture gesture;
            if (current == null || current.kind != TRANSFORM) gesture = null;
            else gesture = current.gesture.retimed(holdSeconds, now - current.start);
            if (gesture != null) current = new StartedMotion(TRANSFORM, current.start, current.aim, gesture);
        }

        int getCurrentKind(double now) {
            if (current != null && now - current.start < current.length()) return current.kind;
            return NONE;
        }

        double getActTime(double now) {
            if (current == null) return Double.NaN;
            return now - current.start;
        }
        double getActStart() { return current.start; }

        @Nullable Gesture getCurrentGesture(double now) {
            if (getCurrentKind(now) == TRANSFORM) return current.gesture;
            return null;
        }

        private double getStanceWeight(double now) {
            if (Double.isNaN(battleStart)) return 0;
            double fadedIn = smooth((now - battleStart) / STANCE_FADE_SECONDS);
            if (Double.isNaN(battleEnd)) return fadedIn;
            return Math.min(fadedIn, 1 - smooth((now - battleEnd) / STANCE_FADE_SECONDS));
        }

        double getWeight(double now) {
            double stanceWeight = getStanceWeight(now);
            if (getCurrentKind(now) == NONE) return stanceWeight;
            double time = now - current.start;
            return Math.max(stanceWeight, Math.min(smooth(time / ACT_FADE_SECONDS),
                    1 - smooth((time - (current.length() - ACT_FADE_SECONDS)) / ACT_FADE_SECONDS)));
        }

        boolean isDone(double now) {
            return !isInBattle() && getStanceWeight(now) <= 0 && getCurrentKind(now) == NONE;
        }

        BodyPose computeBody(double now) {
            BodyPose body = new BodyPose();
            applyStance(body, now + phase);
            if (previous != null) {
                double sinceStart = now - current.start;
                if (sinceStart < ACT_BLEND_SECONDS) {
                    BodyPose previousBody = new BodyPose();
                    applyStance(previousBody, now + phase);
                    previous.apply(previousBody, now);
                    body = BodyPose.between(previousBody, body, smooth(sinceStart / ACT_BLEND_SECONDS));
                } else {
                    previous = null;
                }
            }
            if (current != null) current.apply(body, now);
            return body;
        }
    }

    public static final class Quat {
        public static double[] fromEuler(double x, double y, double z) {
            double[] qx = {Math.sin(x / 2), 0, 0, Math.cos(x / 2)};
            double[] qy = {0, Math.sin(y / 2), 0, Math.cos(y / 2)};
            double[] qz = {0, 0, Math.sin(z / 2), Math.cos(z / 2)};
            return multiply(multiply(qz, qy), qx);
        }

        static double[] multiply(double[] a, double[] b) {
            return new double[]{a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                    a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0], a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                    a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
        }

        static double[] slerp(double[] a, double[] b, double t) {
            double dot = dot(a, b);
            double weightA = 1 - t;
            double weightB = t;
            if (Math.abs(dot) <= 0.9995) {
                double angle = Math.acos(Math.abs(dot));
                weightA = Math.sin((1 - t) * angle) / Math.sin(angle);
                weightB = Math.sin(t * angle) / Math.sin(angle);
            }
            return normalise(addScaled(scale(a, weightA), b, dot < 0 ? -weightB : weightB));
        }

        public static double[] rotate(double[] q, double[] v) {
            double[] t = scale(cross(q, v), 2);
            return add(addScaled(v, t, q[3]), cross(q, t));
        }

        static double[] toEuler(double[] q) {
            double x = q[0];
            double y = q[1];
            double z = q[2];
            double w = q[3];
            double sinY = 2 * (y * w - x * z);
            if (Math.abs(sinY) >= 0.99999) {
                return new double[]{Math.atan2(2 * (x * w - y * z), 1 - 2 * (x * x + z * z)), Math.copySign(Math.PI / 2, sinY), 0};
            }
            return new double[]{Math.atan2(2 * (y * z + x * w), 1 - 2 * (x * x + y * y)), Math.asin(sinY),
                    Math.atan2(2 * (x * y + z * w), 1 - 2 * (y * y + z * z))};
        }
    }
}
