package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.ModelParts.curve;

final class EntranceActor extends SceneActor {
    private static final double[] SPRING_SPEEDS = {17, 17, 20, 15, 12, 14, 14, 13, 11, 13, 12, 12, 13, 12, 12};
    private static final double[] SPRING_DAMPING = {0.85, 0.85, 0.7, 0.72, 0.75, 0.75, 0.8, 0.8, 0.7, 0.62, 0.65, 0.6, 0.62, 0.65, 0.6};
    private static final double[][] SWAYS = {{HIP_X, 0.5, 0.45, 1, 0}, {HIP_Z, 0.3, 0.6, 2, 0}, {UP, 0, 0, 0, -0.28},
            {LEAN, 0.7, 0.6, 2, -1.1}, {SIDE, -1.1, 0.45, 1, 0}, {TWIST, 1.2, 0.5, 6, 0}, {HEAD, 1.0, 0.7, 7, 0.7},
            {HEAD + 1, 1.5, 0.55, 8, 0}, {HEAD + 2, 0.8, 0.4, 10, 0}, {RIGHT_ARM, 2.0, 0.6, 11, 0}, {RIGHT_ARM + 2, 0, 0, 0, 1.5},
            {LEFT_ARM, 2.0, 0.65, 14, 0}, {LEFT_ARM + 2, 0, 0, 0, -1.5}};
    private static final int RIGHT_FOOT = FEET;
    private static final int LEFT_FOOT = FEET + 4;

    private final double delay;
    private double bouncePhase;

    EntranceActor(int trainerIndex) {
        super(-45, EntranceScene.END + 60, trainerIndex % 2 == 1, 500 + 40L * trainerIndex,
                trainerIndex == 0 ? 1 : 0.86 + 0.24 * EntranceScene.hash(trainerIndex, 402), 0.55);
        delay = trainerIndex == 0 ? 0 : 1 + 4 * EntranceScene.hash(trainerIndex, 401);
        bouncePhase = trainerIndex * 2.1;
        bake(SPRING_SPEEDS, SPRING_DAMPING, trainerIndex * 1.7, 0.32);
    }

    private static void setKeyframes(double frame, double[] joints) {
        joints[HIP_X] = curve(frame, 0, -0.2, 20, 0.1, 28, 0.6, 38, 0.2);
        joints[HIP_Z] = curve(frame, 0, 0, 22, 0.1, 30, 0.6, 40, 0.3);
        joints[UP] = curve(frame, 0, 0.3, 14, 0.2, 26, 0.2, 38, 0.8);
        joints[LEAN] = curve(frame, 0, 1, 14, -3, 24, -2, 38, 14);
        joints[TWIST] = curve(frame, 0, 0, 14, -2, 24, 0, 38, 22);
        joints[SIDE] = curve(frame, 0, 0.4, 24, 0, 38, -1);

        joints[HEAD] = curve(frame, 0, -2, 4, -3, 15, -17, 24, -16, 34, 2);
        joints[HEAD + 1] = curve(frame, 0, 2, 4, 2, 15, -5, 24, -4, 34, 0);
        joints[HEAD + 2] = curve(frame, 0, 0, 15, -2, 34, 0);
        joints[WATCH] = curve(frame, 24, 0, 38, 1);

        joints[RIGHT_ARM] = curve(frame, 0, 2, 22, 2, 30, 14, 39, 25);
        joints[RIGHT_ARM + 1] = curve(frame, 22, 0, 39, -4);
        joints[RIGHT_ARM + 2] = curve(frame, 0, 6, 22, 7, 39, 23);
        joints[LEFT_ARM] = curve(frame, 0, 1, 24, 1, 41, -62);
        joints[LEFT_ARM + 1] = 0;
        joints[LEFT_ARM + 2] = curve(frame, 0, -6, 24, -6, 41, -12);

        joints[RIGHT_FOOT] = curve(frame, 22, -2.7, 30, -5.2);
        joints[RIGHT_FOOT + 1] = curve(frame, 22, 0.6, 30, 5.4);
        joints[RIGHT_FOOT + 2] = curve(frame, 22, 0, 26, 1.3, 30, 0);
        joints[RIGHT_FOOT + 3] = curve(frame, 22, 7, 30, 34);
        joints[LEFT_FOOT] = curve(frame, 30, 2.7, 35, 4.4);
        joints[LEFT_FOOT + 1] = curve(frame, 30, -0.4, 35, -3.6);
        joints[LEFT_FOOT + 2] = curve(frame, 30, 0, 32.5, 0.7, 35, 0);
        joints[LEFT_FOOT + 3] = curve(frame, 30, 6, 35, 10);
    }

    @Override
    void pose(double frame, double breath, double[] joints, double[] startJoints) {
        setKeyframes(frame - delay, joints);
        if (startJoints != null) System.arraycopy(joints, 0, startJoints, 0, startJoints.length);
        addSway(frame, breath, SWAYS, joints);
        bouncePhase += STEP_SECONDS * 2 * Math.PI * (1.0 + 0.2 * getDrift(frame, 0.4, 19));
        double stanceStrength = curve(frame, 42, 0, 56, 0.5);
        joints[UP] += 0.6 * stanceStrength * Math.sin(bouncePhase);
        joints[LEAN] += 2.0 * stanceStrength * Math.sin(bouncePhase - 0.7);
        joints[LEFT_ARM] += 5.5 * stanceStrength * Math.sin(bouncePhase - 1.1);
        joints[RIGHT_ARM] += 4.5 * stanceStrength * Math.sin(bouncePhase - 1.5);
    }

    @Override
    void placeFeet(double frame, BattleMotions.BodyPose body) {
        body.rightFootX = readPart(frame, RIGHT_FOOT) + FOOT_DISTANCE;
        body.rightFootZ = readPart(frame, RIGHT_FOOT + 1);
        body.rightFootLift = Math.max(0, readPart(frame, RIGHT_FOOT + 2));
        body.rightFootTurn = readPart(frame, RIGHT_FOOT + 3);
        body.leftFootX = readPart(frame, LEFT_FOOT) - FOOT_DISTANCE;
        body.leftFootZ = readPart(frame, LEFT_FOOT + 1);
        body.leftFootLift = Math.max(0, readPart(frame, LEFT_FOOT + 2));
        body.leftFootTurn = readPart(frame, LEFT_FOOT + 3);
    }
}
