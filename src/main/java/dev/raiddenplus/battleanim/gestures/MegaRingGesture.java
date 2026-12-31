package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.*;
import static dev.raiddenplus.battleanim.gestures.Gestures.bend;

final class MegaRingGesture {
    static final double PRESS = 0.11;
    static final double RELEASE = 0.53;
    static final double END = 1.68;

    static void apply(BodyPose body, double time, double aim) {
        double press = PRESS;
        double release = RELEASE;
        double lowerStart = 1.2;
        double end = END;
        if (time <= 0 || time >= end) return;
        double weight = curve(time, 0, 0, 0.08, 1, 1.45, 1, end, 0);
        bend(body.rightArm, weight, curve(time, 0, -17, 0.06, -80, press, -118, 0.17, -118, 0.25, -122, 0.32, -124, 0.41, -126, 0.46, -98,
                0.50, -146, release, -190, 0.60, -184, lowerStart, -183, 1.32, -108, 1.44, -34, end, -17),
                curve(time, 0, 0, 0.06, 0, press, 1, 0.17, 1, 0.25, -44, 0.32, -54, 0.41, -52, 0.46, -14, release, 0, lowerStart, 0, 1.32,
                -4, end, 0), curve(time, 0, 12, 0.06, 24, press, 130, 0.17, 130, 0.25, 26, 0.31, 0, 0.41, 0, release, -24, 0.60, -20,
                lowerStart, -20, 1.32, -8, 1.44, 8, end, 12));
        bend(body.leftArm, weight, curve(time, 0, -30, 0.06, -70, press, -87, 0.17, -87, 0.25, -62, 0.31, -56, 0.41, -54, 0.46, -14, release,
                54, 0.60, 46, lowerStart, 44, 1.32, 14, 1.44, -14, end, -30),
                curve(time, 0, 0, 0.06, 40, press, 53, 0.17, 53, 0.25, 18, 0.31, 13, 0.41, 12, release, 0, end, 0),
                curve(time, 0, -12, 0.06, 6, press, 34, 0.17, 34, 0.25, 0, 0.31, -4, 0.41, -4, release, -20, 0.60, -26, lowerStart, -26,
                1.32, -18, end, -12));
        body.twist = mix(body.twist, curve(time, 0, 12, 0.06, 12, press, 12, 0.17, 12, 0.25, 36, 0.34, 43, 0.41, 44, 0.46, 14, release, -12,
                0.60, -16, lowerStart, -16, 1.32, -10, 1.5, 4, end, 12), weight);
        body.sideLean = mix(body.sideLean, curve(time, 0, 0, press, 1, 0.17, 1, 0.40, 5, release, 9, 0.60, 10, lowerStart, 10, 1.32, 4, 1.44,
                0, end, 0), weight);
        body.rightArmLift += curve(time, 0, 0, 0.47, 0, release, 1.2, 0.60, 1, lowerStart, 1, 1.32, 0, end, 0);
        body.lean += curve(time, 0, 0, press, 7, 0.17, 7, 0.24, 9, 0.40, 3, release, -9, 0.60, -11, lowerStart, -11, 1.32, -4, 1.44,
                5, end, 0);
        body.upperBodyY += curve(time, 0, 0, press, 0.8, 0.22, 1.3, 0.40, 1.1, 0.47, 0.3, release, -0.25, 0.60, -0.3, lowerStart, -0.3, 1.40,
                0.9, end, 0);
        body.hipZ += curve(time, 0, 0, 0.22, 0.9, 0.40, 0.7, release, -1.1, 0.60, -1.3, lowerStart, -1.3, 1.44, 0, end, 0);
        body.headPitch += curve(time, 0, 0, press, 22, 0.17, 22, 0.26, 18, 0.40, 8, release, -4, lowerStart, -3, 1.36, -4, 1.48, 6, end, 0);
        body.headYaw += curve(time, 0, 0, 0.17, 0, 0.26, 16, 0.40, 10, release, -5, lowerStart, -5, 1.4, 0, end, 0);
        double aimTurn = aim * curve(time, 0, 0, 0.40, 0, 0.60, 1, lowerStart, 1, end, 0);
        body.twist += 0.3 * aimTurn;
        body.headYaw += 0.7 * aimTurn;
    }
}
