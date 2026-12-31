package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.*;
import static dev.raiddenplus.battleanim.gestures.Gestures.bend;

// The times are frames of the catch in Scarlet and Violet
public final class TeraCatchGesture {
    private static final double FPS = 60;
    private static final double START_FRAME = 2;
    public static final double RELEASE = (284 - START_FRAME) / FPS;
    static final double SECONDS = (372 - START_FRAME) / FPS;

    private static double getArmRaise(double frame) {
        return curve(frame, 2, -86, 24, -86, 34, -52, 46, 2, 56, -3, 122, -2, 134, 2, 147, 22, 156, 18, 227, 17, 233, 4, 239, -34, 244,
                -30, 251, 2, 259, 12, 267, 16, 273, 14, 279, 18, 284, 20, 287, 14, 293, -20, 302, -58, 330, -72);
    }

    private static double getArmTurn(double frame) {
        return curve(frame, 2, 8, 24, 6, 46, 3, 122, 6, 134, 84, 147, 152, 227, 152, 233, 104, 239, 52, 244, 62, 251, 100, 259, 146,
                267, 134, 273, 100, 279, 54, 284, 20, 287, 8, 293, -20, 302, -34, 330, -10);
    }

    private static double getBodyYaw(double frame) {
        return curve(frame, 2, 0, 128, 0, 147, 70, 227, 72, 233, 40, 239, -40, 245, -122, 251, -205, 257, -285, 263, -335, 271, -352, 287,
                -362, 320, -360, 372, -360);
    }

    private static double getHeldAmount(double frame) { return smooth((284 - frame) / 11); }

    public static float getBallTurn(double time) {
        double frame = START_FRAME + time * FPS;
        return (float) (getBodyYaw(frame) + getArmTurn(frame) * getHeldAmount(frame));
    }

    public static float getBallTilt(double time) {
        double frame = START_FRAME + time * FPS;
        if (frame < 46) return 0f;
        return (float) (-getArmRaise(frame) * getHeldAmount(frame));
    }

    static void apply(BodyPose body, double time, double aim) {
        if (time < 0 || time >= SECONDS) return;

        double frame = START_FRAME + time * FPS;
        double weight = smooth((372 - frame) / 30);
        double breath = Math.sin(frame / 60 * 2 * Math.PI / 2.6);
        bend(body.rightArm, weight, -90 - (getArmRaise(frame) + 1.2 * breath), getArmTurn(frame), 0);
        double leftArmRaise = curve(frame, 2, -86, 122, -85, 134, -58, 147, -10, 156, -14, 227, -13, 236, -22, 244, -18, 251, -4, 259, -18,
                268, -34, 280, -44, 287, -52, 300, -62, 330, -74);
        bend(body.leftArm, weight, -90 - (leftArmRaise - 1.2 * breath),
                curve(frame, 2, -8, 122, -10, 134, -4, 147, -8, 227, -8, 236, -58, 244, -84, 251, -80, 259, -24, 268, -48, 280, -80, 287,
                -96, 300, -60, 330, -10), 0);
        body.yaw += weight * getBodyYaw(frame);
        body.twist = mix(body.twist, curve(frame, 2, 0, 124, 0, 134, 8, 147, 14, 227, 14, 240, -6, 259, 16, 270, 20, 280, 2, 287, -16, 297,
                -24, 330, 0), weight);
        body.lean = mix(body.lean, curve(frame, 2, 0, 46, 1, 122, 1, 147, 9, 227, 10, 240, 12, 251, 5, 262, 4, 272, -2, 280, 12, 287, 20,
                297, 24, 330, 2), weight);
        body.sideLean = mix(body.sideLean, curve(frame, 2, 0, 130, 0, 147, 3, 227, 3, 245, -3, 259, 4, 287, -3, 330, 0), weight);
        body.hipX *= 1 - weight;
        body.hipZ = mix(body.hipZ, curve(frame, 2, 0, 130, 0, 147, 0.6, 227, 0.6, 262, 1.2, 274, 1.0, 287, -1.8, 300, -2.0, 330, 0),
                weight);
        body.upperBodyY = mix(body.upperBodyY, 0.12 * breath, weight);
        double stanceWidth = curve(frame, 2, 0, 122, 0, 133, 1, 227, 1, 238, 0.45, 251, 0.2, 260, 0.55, 280, 1, 304, 1, 330, 0.2);
        body.rightFootX = mix(body.rightFootX, -0.4 - 1.2 * stanceWidth, weight);
        body.leftFootX = mix(body.leftFootX, 0.4 + 1.2 * stanceWidth, weight);
        body.rightFootZ = mix(body.rightFootZ, 7.2 * stanceWidth + 0.3, weight);
        body.leftFootZ = mix(body.leftFootZ, -7.2 * stanceWidth - 0.3, weight);
        body.jumpHeight += weight * curve(frame, 2, 0, 232, 0, 245, 1.1, 256, 0.6, 262, 0, 372, 0);
        body.headYaw = mix(body.headYaw, curve(frame, 2, 0, 128, 0, 147, -56, 227, -58, 236, -34, 244, -30, 251, -50, 260, -16, 270, -8, 287,
                4, 330, 0), weight);
        body.headPitch = mix(body.headPitch, curve(frame, 2, 0, 46, 2, 78, 2, 84, 6, 92, 2, 147, -4, 227, -5, 262, -6, 287, -14, 300, -12,
                330, 0), weight);
        body.headRoll = mix(body.headRoll, curve(frame, 2, 0, 147, 3, 227, 3, 251, 0, 270, -4, 300, 0), weight);
    }
}
