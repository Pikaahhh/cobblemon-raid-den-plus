package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.curve;

final class ReadyGesture {
    static final double ARM_DOWN = 0.82;
    static final double END = 1.2;
    private static final double ARM_UP = 0.32;
    private static final double HOLD_UNTIL = 0.62;

    static void apply(BodyPose body, double time, double aim) {
        if (time <= 0 || time >= END) return;
        Gestures.bend(body.rightArm, curve(time, 0, 0, 0.16, 1, ARM_DOWN, 1, END, 0),
                curve(time, 0, -17, 0.14, -2, ARM_UP, -112, HOLD_UNTIL, -116, ARM_DOWN, 12, END, -17),
                curve(time, 0, 0, ARM_UP, -8, HOLD_UNTIL, -8, ARM_DOWN, 0, END, 0),
                curve(time, 0, 12, ARM_UP, 8, HOLD_UNTIL, 8, ARM_DOWN, 14, END, 12));
        body.lean += curve(time, 0, 0, 0.14, 3, ARM_UP, -3, HOLD_UNTIL, -3.5, ARM_DOWN, 4, END, 0);
        body.upperBodyY += curve(time, 0, 0, 0.14, 0.5, ARM_UP, -0.1, HOLD_UNTIL, 0, ARM_DOWN, 0.5, END, 0);
        body.headPitch += curve(time, 0, 0, 0.14, 4, ARM_UP, -4, HOLD_UNTIL, -5, ARM_DOWN, 4, END, 0);
    }
}
