package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions.BodyPose;

import static dev.raiddenplus.battleanim.ModelParts.mix;
import static dev.raiddenplus.battleanim.ModelParts.smooth;
import static dev.raiddenplus.battleanim.gestures.Gestures.*;

final class CheerGesture {
    static final double SECONDS = 155 / 60.0;
    private static final double[] ARM_X = {5.77, 5.04, 1.32, -5.2, -13.83, -24.06, -35.23, -45.33, -54.59, -69.18, -94.47, -165.41,
            -170.45, -170.25, -168.22, -163.41, -159.04, -165.99, -170.45, -170.97, -171.07, -170.03, -162.66, -91.11, -75.08, -63.62,
            -60.54, -60.8, -100.19, -168.57, -170.25, -170.32, -170.1, -169.96, -170.07, -170.32, -170.54, -170.61, -170.23, -169.25,
            -167.49, -163.57, -106.64, -78.83, -47.87, -35.77, -25.75, -15.61, -6.04, 1.05, 5.22, 6.43};
    private static final double[] ARM_Y = {0, 0.19, 0.53, 1.19, 2.03, 2.81, 3.1, 0.49, -5.25, -13.14, -16.45, -0.44, -0.84, -0.96, -0.51,
            -0.01, 0.22, -0.02, -0.54, -0.79, -0.82, -0.79, -0.66, -17.9, -18.96, -16.52, -16.05, -16.68, -28, -0.51, -0.74, -0.84, -0.85,
            -0.82, -0.78, -0.71, -0.63, -0.41, 0.02, 0.61, 1.21, 1.73, -31.81, -28.63, -9.78, 2.27, 2.39, 1.98, 1.42, 0.84, 0.35, 0.06};
    private static final double[] ARM_Z = {-16.99, -15.85, -14.99, -14.77, -15.16, -16.43, -18.9, -20.27, -16.61, -5.6, 0, 20.68, 19, 19,
            19, 23.43, 31.68, 19, 19, 19, 19, 19, 24.52, 0, -1.57, -11.51, -14.76, -14.65, 0, 20.06, 19, 19, 19, 19, 19, 19, 19, 19, 19,
            19.84, 24.57, 36.9, 4.38, -0.27, -28.94, -29.28, -22.86, -19.12, -16.93, -16.04, -15.97, -16.65};
    private static final double[] TWIST = {0, -0.19, -0.53, -1.19, -2.03, -2.81, -3.1, -3.06, -2.4, -1.29, -0.22, 0.44, 0.84, 0.96, 0.51,
            0.01, -0.22, 0.02, 0.54, 0.79, 0.82, 0.79, 0.66, 0.4, 0.22, 0.03, -0.06, -0.05, 0.18, 0.51, 0.74, 0.84, 0.85, 0.82, 0.78,
            0.71, 0.63, 0.41, -0.02, -0.61, -1.21, -1.73, -2.12, -2.36, -2.5, -2.56, -2.39, -1.98, -1.42, -0.84, -0.35, -0.06};
    private static final double[] HEAD_X = {0, -0.01, -0.18, -0.39, -0.48, -0.97, -1.59, -2.34, -3.61, -5.04, -6.31, -7.21, -7.54, -7.53,
            -7.67, -7.85, -8.4, -8.89, -9.86, -10.49, -10.35, -10.1, -9.26, -8.51, -6.2, -3.32, -1.29, -1.55, -2.2, -3.22, -4.37, -5.44,
            -6.01, -6.64, -7.08, -7.32, -7.49, -7.63, -7.85, -8.05, -8.2, -8.23, -8.28, -8.23, -8.05, -7.66, -6.75, -5.42, -3.8, -2.15,
            -1.06, -0.1};
    private static final double[] HEAD_Y = {0, 0.11, 0.28, -0.53, -1.64, -2.57, -2.34, -1.9, -0.5, 1, 1.99, 2.34, 2.52, 2.41, 2.49, 2.6,
            2.61, 2.63, 2.73, 2.77, 2.88, 2.75, 2.7, 2.46, 2.39, 2.02, 1.88, 1.99, 1.37, 0.63, 0.25, 0.17, 0.15, 0.1, 0.08, -0.04, 0.07,
            -0.18, 0.07, 0.08, 0.02, 0.1, -0.03, -0.02, -0.1, -0.22, -0.31, -0.49, -0.49, -0.36, -0.18, 0.01};
    private static final double[] UPPER_BODY_Y = {0, 0.02, 0.06, 0.13, 0.2, 0.26, 0.3, 0.32, 0.28, 0.14, 0, 0, 0, 0, 0.28, 0.45, 0.32, 0.04,
            0, 0, 0, 0.17, 0.37, 0.52, 0.67, 0.76, 0.77, 0.28, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.09, 0.25, 0.35, 0.36, 0.35, 0.31, 0.26, 0.21,
            0.15, 0.09, 0.05, 0.02, 0.01, 0};
    private static final double[] ARM_LIFT = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0.19, 3, 3, 3, 3, 3, 2.9, 3, 3, 3, 3, 3, 3, 0.01, 0, 0, 0, 0,
            0.62, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 2.95, 0.92, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    static void apply(BodyPose body, double time, double aim) {
        if (time <= 0 || time >= SECONDS) return;
        double weight = smooth(time / 0.2) * smooth((SECONDS - time) / 0.3);
        bend(body.rightArm, weight, -2, 0, 5);
        bend(body.leftArm, weight, sample(ARM_X, time), sample(ARM_Y, time), sample(ARM_Z, time));
        body.lean *= 1 - weight;
        body.sideLean *= 1 - weight;
        body.twist = mix(body.twist, sample(TWIST, time), weight);
        body.headPitch = mix(body.headPitch, sample(HEAD_X, time), weight);
        body.headYaw = mix(body.headYaw, sample(HEAD_Y, time), weight);
        body.headRoll *= 1 - weight;
        body.upperBodyY = mix(body.upperBodyY, sample(UPPER_BODY_Y, time), weight);
        body.leftArmLift = mix(body.leftArmLift, sample(ARM_LIFT, time), weight);
    }
}
