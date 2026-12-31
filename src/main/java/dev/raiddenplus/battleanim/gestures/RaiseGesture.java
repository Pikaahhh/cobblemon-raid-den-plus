package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.*;
import static dev.raiddenplus.battleanim.gestures.Gestures.bend;

final class RaiseGesture {
    static final double HOLD_AT = 0.62;
    static final double RELEASE = 0.80;
    static final double END = 1.95;

    static void apply(BodyPose body, double time, double aim) {
        double holdAt = HOLD_AT;
        double release = RELEASE;
        double headLevel = 1.0;
        double lowerStart = 1.25;
        double armBent = lowerStart + 0.12;
        double halfDown = lowerStart + 0.26;
        double armDown = 1.65;
        double settled = armDown + 0.16;
        double end = END;
        if (time <= 0 || time >= end) return;
        double weight = curve(time, 0, 0, 0.2, 1, armDown, 1, end, 0);
        bend(body.rightArm, weight, curve(time, 0, -17, 0.14, -6, 0.30, -95, 0.44, -168, 0.52, -181, holdAt, -175, release, -178, headLevel,
                -177, lowerStart, -176, armBent, -168, halfDown, -110, armDown, -10, settled, -19, end, -17),
                curve(time, 0, 0, 0.30, -4, 0.42, -14, holdAt, -64, release, -62, headLevel, -61, lowerStart, -58, armBent, -10, halfDown,
                -2, armDown, 0, end, 0), curve(time, 0, 12, 0.14, 14, 0.30, 4, 0.44, -16, 0.52, -28, holdAt, -25, release, -23, headLevel,
                -23, lowerStart, -22, armBent, -18, halfDown, -10, armDown, 12, end, 12));
        bend(body.leftArm, weight, curve(time, 0, -30, 0.14, -24, 0.44, -6, 0.52, -2, holdAt, -6, lowerStart, -8, armDown, -30, end, -30),
                curve(time, 0, 0, 0.44, 2, lowerStart, 2, armDown, 0, end, 0),
                curve(time, 0, -12, 0.14, -14, 0.44, -9, holdAt, -9, lowerStart, -10, armDown, -12, end, -12));
        body.twist = mix(body.twist, curve(time, 0, 12, 0.14, 13, 0.44, 9, holdAt, 10, release, 11, lowerStart, 10, armDown, 12, end, 12),
                weight);
        body.sideLean = mix(body.sideLean, curve(time, 0, 0, 0.14, -0.5, 0.44, 3.5, holdAt, 3, release, 3.5, lowerStart, 3, armDown, 0, end,
                0), weight);
        body.hipX = mix(body.hipX, curve(time, 0, 0, 0.44, -0.9, release, -1.0, lowerStart, -0.9, armDown, 0, end, 0), weight);
        body.lean += curve(time, 0, 0, 0.14, 2.5, 0.44, -4, holdAt, -5, release, -6, headLevel, -5, lowerStart, -4.5, armDown, 0.5, end, 0);
        body.upperBodyY += curve(time, 0, 0, 0.14, 0.45, 0.40, -0.1, holdAt, 0, release, -0.35, headLevel, -0.2, lowerStart, 0, halfDown,
                0.1, end, 0);
        body.headPitch += curve(time, 0, 0, 0.14, 3, 0.44, -18, holdAt, -22, release, -24, headLevel, -14, halfDown, -4, armDown, -2,
                settled, 1, end, 0);
        body.headYaw += curve(time, 0, 0, 0.44, 10, holdAt, 12, release, 12, headLevel, 4, halfDown, 0, end, 0);
        body.headRoll += curve(time, 0, 0, 0.44, -3, holdAt, -3, release, -3, lowerStart, 0, end, 0);
        double aimTurn = aim * curve(time, 0, 0, 0.85, 0, headLevel + 0.05, 1, armDown, 1, end, 0);
        body.twist += 0.3 * aimTurn;
        body.headYaw += 0.7 * aimTurn;
    }
}
