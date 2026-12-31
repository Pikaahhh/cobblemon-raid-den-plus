package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;
import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.*;
import static dev.raiddenplus.battleanim.gestures.Gestures.bend;

public final class DynamaxGesture {
    public static final double BEAM_START = 0.10;
    public static final double BEAM_REACHES = 0.30;
    public static final double CAUGHT = 0.65;
    public static final double GRIPPED = 1.30;

    public static final double GROW_START = 1.30;
    public static final double GROW_END = 2.40;
    public static final double WINDUP_START = 2.85;

    public static final double RELEASE = 3.82;
    public static final double BIG_BALL_RADIUS = 5.0;
    static final double END = 5.0;
    private static final double GRIP_START = 1.02;
    private static final double LET_GO = 3.95;
    private static final double SMALL_BALL_RADIUS = 4 * 0.54;

    public static double getBallRadius(double time) {
        if (time >= LET_GO) return 0;
        return mix(SMALL_BALL_RADIUS, BIG_BALL_RADIUS, getGrowth(time));
    }

    public static double getGrowth(double time) {
        return smooth((time - GROW_START) / (GROW_END - GROW_START));
    }

    static void apply(BodyPose body, double time, double aim) {
        double lowerStart = 0.90;
        double windupEnd = 3.40;
        double swingStart = 3.60;
        if (time <= 0 || time >= END) return;
        double still = curve(time, 0, 0, 0.55, 0, GRIP_START, 1, 4.3, 1, END, 0);
        BodyPose stance = new BodyPose();
        BattleMotions.applyStance(stance, 0);
        bend(body.rightArm, still, stance.rightArm);
        bend(body.leftArm, still, stance.leftArm);
        body.bigBallRadius = getBallRadius(time);
        body.bigBallX = curve(time, 0, -2, GROW_START, -1, GROW_END, 0, WINDUP_START, 0);
        body.bigBallY = curve(time, 0, 6, GROW_START, 6.5, 1.9, 7.2, GROW_END, 8.2, 2.5, 9.0, 2.62, 8.4, WINDUP_START, 8.5);
        body.bigBallZ = curve(time, 0, -6.5, GROW_START, -7.2, GROW_END, -8.3, WINDUP_START, -8.3);
        double lean = curve(time, 0, 0, 0.30, 4, 0.42, 3, CAUGHT, 4.5, CAUGHT + 0.08, 2, CAUGHT + 0.2, 4, lowerStart, 4, GROW_START, 1, 1.9,
                -2, GROW_END, -4, 2.5, -2.5, WINDUP_START, -3, 3.10, 12, windupEnd, 31, 3.50, 32.5, swingStart, 32.5, 3.70, 31, 3.76, 27,
                3.79, 20, RELEASE, 12, 3.86, 7, 3.92, 6.5, 4.0, 10, 4.1, 16, 4.4, 9, 4.8, 1, END, 0);
        if (time > WINDUP_START) {
            double ballAngle = curve(time, WINDUP_START, 0, 3.10, -13, windupEnd, -35, 3.50, -36, swingStart, -36, 3.68, -35.7, 3.73, -35.4,
                    3.78, -31, 3.86, 38, 3.90, 52, 3.96, 58, 4.05, 60);
            double swing = Math.toRadians(Math.toDegrees(Math.atan2(8.3, 6.5)) + ballAngle + lean + 3);
            double reach = curve(time, WINDUP_START, Math.hypot(8.3, 6.5), windupEnd, 10.6, END, 10.6);
            body.bigBallY = 2 + reach * Math.cos(swing);
            body.bigBallZ = -reach * Math.sin(swing);
        }

        if (time < RELEASE) body.bigBallInPlace = smooth((time - (GRIP_START + 0.06)) / (GROW_START - GRIP_START));
        else body.bigBallInPlace = 0;
        body.rightArm[0] += curve(time, 0, 0, 0.08, 9, 0.30, -76, 0.42, -66, CAUGHT, -63, CAUGHT + 0.09, -80, CAUGHT + 0.22, -69,
                lowerStart,
                -68, 1.15, -42, GROW_START, -30, 1.9, -26, GROW_END, -22, 2.55, -20, WINDUP_START, -22, windupEnd, -4, swingStart, -4, 3.77,
                -24, RELEASE, -50, 3.86, -86, 3.93, -104, 4.05, -110, 4.35, -96, 4.7, -30, END, 0);
        body.rightArm[1] += curve(time, 0, 0, lowerStart, 0, GROW_START, 10, GROW_END, 14, WINDUP_START, 14, windupEnd, 12, RELEASE, 12,
                4.05, 10, 4.35, 8, END, 0);
        body.rightArm[2] += curve(time, 0, 0, 0.08, 2, 0.30, -6, 0.42, -5, lowerStart, -5, 1.15, -26, GROW_START, -30, GROW_END, -22,
                WINDUP_START, -22, windupEnd, -16, swingStart, -16, RELEASE, -16, 4.05, -14, 4.35, -12, 4.7, -2, END, 0);
        body.leftArm[0] += curve(time, 0, 0, 0.30, 24, 0.42, 20, lowerStart, 20, 1.15, -10, GROW_START, -20, GROW_END, -14, WINDUP_START,
                -14, windupEnd, 6, swingStart, 6, 3.77, -12, RELEASE, -38, 3.86, -74, 3.93, -92, 4.05, -98, 4.35, -84, 4.7, -24, END, 0);
        body.leftArm[1] += curve(time, 0, 0, lowerStart, 0, GROW_START, -10, GROW_END, -14, WINDUP_START, -14, windupEnd, -12, RELEASE, -12,
                4.05, -10, 4.35, -8, END, 0);
        body.leftArm[2] += curve(time, 0, 0, 0.30, -12, 0.42, -10, lowerStart, -10, 1.15, 24, GROW_START, 34, GROW_END, 30, WINDUP_START,
                30, windupEnd, 26, swingStart, 26, RELEASE, 26, 4.05, 22, 4.35, 18, 4.7, 2, END, 0);
        body.twist += curve(time, 0, 0, 0.08, 3, 0.30, -12, 0.42, -9, lowerStart, -9, GROW_START, -11, GROW_END, -11, WINDUP_START, -10,
                4.4, -10, END, 0);
        double square = curve(time, 0, 0, 2.45, 0, WINDUP_START, 1, 4.4, 1, END, 0);
        body.twist *= 1 - square;
        body.sideLean *= 1 - square;
        body.hipX *= 1 - square;
        body.lean += lean;
        body.upperBodyY += curve(time, 0, 0, 0.08, 0.25, 0.30, -0.15, 0.42, 0.05, CAUGHT, 0, CAUGHT + 0.08, -0.35, CAUGHT + 0.2, 0,
                lowerStart, 0, GROW_START, 0.1, 1.9, 0.3, GROW_END, 0.55, 2.5, 0.95, 2.65, 0.45, WINDUP_START, 0.5, windupEnd, 1.6, 3.50,
                1.75, swingStart, 1.75, 3.70, 1.55, 3.76, 1.25, 3.79, 0.9, RELEASE, 0.05, 3.88, -0.3, 4.15, 0.45, 4.5, 0.25, END, 0);
        body.hipZ += curve(time, 0, 0, 0.30, -0.8, lowerStart, -0.8, GROW_START, -0.3, GROW_END, 0.2, WINDUP_START, 0.2, windupEnd, 1.4,
                swingStart, 1.5, 3.70, 1.35, 3.76, 1.1, RELEASE, -0.9, 3.88, -1.8, 3.95, -1.9, 4.25, -2.2, 4.65, -0.6, END, 0);
        body.rightFootX += curve(time, 0, 0, 2.55, 0, 2.80, -1.3, 4.5, -1.3, 4.9, 0, END, 0);
        body.leftFootX += curve(time, 0, 0, 2.50, 0, 2.72, 1.3, RELEASE, 1.3, 4.0, 0.9, 4.5, 0.9, 4.9, 0, END, 0);
        body.leftFootZ += curve(time, 0, 0, RELEASE, 0, 3.98, -2.4, 4.45, -2.4, 4.85, 0, END, 0);
        body.headPitch += curve(time, 0, 0, 0.30, 5, CAUGHT, 3, CAUGHT + 0.08, 1, lowerStart, 3, GROW_START, 10, 1.9, 14, GROW_END, 12,
                2.6, 2, WINDUP_START, 2, windupEnd, -6, swingStart, -7, 3.72, -6, RELEASE, -10, 4.0, -14, 4.4, -8, END, 0);
        double aimTurn = aim * curve(time, 0, 0, 0.30, 1, lowerStart, 1, GROW_START, 0.5, GROW_END, 0.6, WINDUP_START, 0.6, windupEnd, 0.9,
                RELEASE, 1, 4.4, 1, END, 0);
        body.twist += 0.4 * aimTurn;
        body.rightArm[1] += 0.6 * aimTurn * curve(time, 0, 1, lowerStart, 1, GROW_START, 0, END, 0);
        body.headYaw += 0.7 * aimTurn;
        double grip = smooth((time - GRIP_START) / (GRIPPED - GRIP_START)) * (1 - smooth((time - RELEASE) / (LET_GO - RELEASE)));
        BattleMotions.gripBigBall(body, grip, curve(time, 0, 0.2, GROW_END, 0.35, WINDUP_START, 0.35, windupEnd, 0.45, swingStart, 0.45,
                RELEASE, 0.25, END, 0.25));
    }

    static void applyBehind(BodyPose body, double time, double aim) {
        double turnStart = 2.36;
        double turned = WINDUP_START;
        double turnBack = 4.36;
        double turnedBack = 4.92;
        apply(body, time, aim);
        body.yaw += curve(time, 0, 0, turnStart, 0, turned, 180, turnBack, 180, turnedBack, 0, END, 0);
        body.rightFootZ += curve(time, 0, 0, turnStart, 0, 2.48, -1.6, 2.64, 0, turnBack, 0, 4.62, 0, 4.76, -1.4, turnedBack, 0, END, 0);
        body.leftFootZ += curve(time, 0, 0, 2.58, 0, 2.70, -1.6, turned, 0, turnBack, 0, 4.48, -1.4, 4.62, 0, END, 0);
        body.headYaw += curve(time, 0, 0, turnStart - 0.1, 0, 2.52, 24, turned, 0, turnBack - 0.1, 0, 4.54, -24, turnedBack, 0, END, 0);
    }
}
