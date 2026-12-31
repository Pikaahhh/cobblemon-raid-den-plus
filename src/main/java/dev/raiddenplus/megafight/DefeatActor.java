package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.BattleMotions;
import dev.raiddenplus.battleanim.ModelParts;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import static dev.raiddenplus.battleanim.ModelParts.curve;
import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class DefeatActor extends SceneActor {
    private static final double[] FOLLOW_SPEEDS = {15, 15, 20, 13, 12, 13, 13, 12, 11, 9, 9, 9, 14, 13, 13, 12};
    private static final double[] DAMPING = {0.85, 0.85, 0.65, 0.75, 0.8, 0.8, 0.8, 0.8, 0.75, 0.6, 0.6, 0.6, 0.68, 0.7, 0.68, 0.9};
    private static final double[][] SWAYS = {{HIP_X, 0.45, 0.45, 1, 0}, {HIP_Z, 0.25, 0.6, 2, 0}, {UP, 0, 0, 0, -0.28},
            {LEAN, 0.6, 0.6, 2, -1.1}, {SIDE, -1.0, 0.45, 1, 0}, {TWIST, 1.0, 0.5, 6, 0}, {HEAD, 0.9, 0.7, 7, 0.6},
            {HEAD + 1, 1.3, 0.55, 8, 0}, {HEAD + 2, 0.8, 0.4, 10, 0}, {LEFT_ARM, 1.3, 0.6, 11, 0}, {LEFT_ARM + 2, 0, 0, 0, -0.9},
            {RIGHT_ARM, 2.0, 0.65, 14, 0}, {RIGHT_ARM + 2, 0, 0, 0, 1.4}};
    private static final double PALM_ALONG_ARM = 9;
    private static final double PALM_FROM_ARM = 5;
    private static final double BLOCKS_PER_PIXEL = 0.9375 / 16;
    private static final double TOE_ANGLE = 7;

    private final boolean isSlim;
    private final Vec3 caughtPos;

    DefeatActor(boolean hasSlimArms, boolean isRightHanded) {
        super(DefeatScene.TRAINER_SHOWN - 45, 300, isRightHanded, 800, 1, 0.45);
        this.isSlim = hasSlimArms;
        bake(FOLLOW_SPEEDS, DAMPING, 0.6, 0.3);
        caughtPos = getPalmPos(DefeatScene.STONE_IN_PALM);
    }

    private static void setKeyframes(double frame, double[] values) {
        values[HIP_X] = curve(frame, 148, -0.3, 172, 0.8, 196, 0.8, 206, -0.1, 228, -0.1, 244, 0.2);
        values[HIP_Z] = curve(frame, 146, 0.3, 152, 0.7, 172, -0.8, 196, -0.7, 205, 0.4, 228, 0.3, 244, 0.2);
        values[UP] = curve(frame, 129, 0.2, 148, 0.4, 172, 0, 185, 0, 188.5, 0.75, 194, 0.15, 199, 0.5, 206, -0.1, 228, 0, 244, 0.2);
        values[LEAN] = curve(frame, 129, -4, 148, -5, 154, -6, 173, 5, 185, 4, 189, 6, 196, 5, 205, -4, 228, -2, 244, 0);
        values[TWIST] = curve(frame, 129, -3, 148, -4, 153, -7, 173, 13, 196, 13, 206, 4, 228, 4, 244, 0);
        values[SIDE] = curve(frame, 129, -0.5, 150, -1, 173, 2, 196, 2, 206, -1, 228, -0.6, 244, 0);

        values[WATCH] = curve(frame, 129, 1, 180, 1, 190, 0.7, 199, 0.7, 208, 0.45, 224, 0.4, 236, 0);
        values[HEAD] = curve(frame, 129, 0, 183, 0, 190, 4, 197, 5, 206, 6, 214, -1, 228, 0, 240, 0);
        values[HEAD + 1] = curve(frame, 129, 0, 200, 0, 212, 2, 236, 0);
        values[HEAD + 2] = curve(frame, 129, -2, 150, -4, 176, -5, 192, -3, 204, 2, 226, 2, 242, 0);

        values[LEFT_ARM] = curve(frame, 129, 2, 148, 2, 154, 10, 176, -86, 185, -87, 189, -77, 194, -84, 199, -78, 203, -88, 210, -106, 216,
                -100, 228, -100, 243, 2);
        values[LEFT_ARM + 1] = curve(frame, 150, 0, 176, 10, 197, 10, 202, 4, 211, 21, 228, 19, 243, 0);
        values[LEFT_ARM + 2] = curve(frame, 129, -6, 154, -8, 164, -19, 176, -10, 198, -10, 208, -4, 228, -4, 237, -11, 245, -5);
        values[RIGHT_ARM] = curve(frame, 129, 1, 150, 1, 174, 13, 196, 11, 206, -10, 228, -8, 246, 1);
        values[RIGHT_ARM + 1] = curve(frame, 196, 0, 206, -7, 228, -7, 244, 0);
        values[RIGHT_ARM + 2] = curve(frame, 129, 6, 150, 6, 174, 11, 196, 10, 206, 8, 246, 5);
    }

    @Override
    void pose(double frame, double breath, double[] values, double[] start) {
        setKeyframes(frame, values);
        addSway(frame, breath * curve(frame, 150, 1, 178, 0.35, 206, 0.35, 216, 1.25, 240, 1), SWAYS, values);
        if (start != null) System.arraycopy(values, 0, start, 0, start.length);
    }

    @Override
    void placeFeet(double frame, BattleMotions.BodyPose body) {
        body.rightArm[1] -= body.twist * 0.5;
        body.leftArm[1] -= body.twist;
        body.rightFootX = -0.5;
        body.rightFootZ = 1.3;
        body.leftFootX = 0.5;
        body.leftFootZ = -1.5;
        body.rightFootTurn = body.leftFootTurn = TOE_ANGLE;
    }

    @Override
    BattleMotions.BodyPose getBody(double frame, double yaw, double pitch) {
        return super.getBody(frame, Math.max(-24, Math.min(24, yaw * 0.5)), Math.max(-50, Math.min(45, pitch)));
    }

    // Where the Mega Stone is, first where they catch it and then in their palm. x is right and z is forward from their feet
    Vec3 getStoneTarget(double frame) {
        if (frame < DefeatScene.STONE_IN_PALM) return caughtPos;
        return getPalmPos(frame);
    }

    private float[] getCatchingArm(double frame) {
        ModelParts.Rig rig = ModelParts.Rig.createResting(isSlim);
        BattleMotions.blendWithHead(rig, getBody(frame, 0, 20), 1);
        return rig.parts[mirrored ? ModelParts.RIGHT_ARM : ModelParts.LEFT_ARM];
    }

    private Vec3 getPalmPos(double frame) {
        float[] arm = getCatchingArm(frame);
        int mirror = mirrored ? -1 : 1;
        double palmSide = isSlim ? 0.5 : 1;
        double[] palm = rotateWithArm(arm, mirror * palmSide, PALM_ALONG_ARM, -PALM_FROM_ARM);
        return new Vec3(-(arm[ModelParts.X] + palm[0]) * BLOCKS_PER_PIXEL, (24.016 - arm[ModelParts.Y] - palm[1]) * BLOCKS_PER_PIXEL,
                -(arm[ModelParts.Z] + palm[2]) * BLOCKS_PER_PIXEL);
    }

    private static double[] rotateWithArm(float[] arm, double x, double y, double z) {
        return BattleMotions.Quat.rotate(BattleMotions.Quat.fromEuler(arm[ModelParts.X_ROT], arm[ModelParts.Y_ROT], arm[ModelParts.Z_ROT]),
                new double[]{x, y, z});
    }

    // The stone faces the camera until it's nearly in their hand and then goes with their arm
    Matrix3f getStoneRotation(double frame, DefeatScene.TrainerSpot stage, Vec3 stonePos, Vec3 eye) {
        double angle = Math.atan2(eye.x - stonePos.x, eye.z - stonePos.z) + Math.toRadians(16) * Math.sin(frame * 0.085)
                + (frame < DefeatScene.TRAINER_SHOWN ? 0 : Math.PI);
        double[] up = {0, 1, 0};
        double[] front = {Math.sin(angle), 0, Math.cos(angle)};
        double handShare = ModelParts.smooth((frame - DefeatScene.STONE_IN_PALM + 24) / 24);
        if (frame >= DefeatScene.TRAINER_SHOWN && handShare > 0) {
            float[] arm = getCatchingArm(Math.max(DefeatScene.STONE_IN_PALM, frame));
            up = add(up, mul(sub(toWorld(rotateWithArm(arm, 0, 0, -1), stage), up), handShare));
            front = add(front, mul(sub(toWorld(rotateWithArm(arm, 0, -1, 0), stage), front), handShare));
        }
        front = ScenePen.normalise(front);
        double[] across = ScenePen.normalise(cross(up, front));
        return new Matrix3f(toVector(across), toVector(cross(front, across)), toVector(front));
    }

    private static Vector3f toVector(double[] v) {
        return new Vector3f((float) v[0], (float) v[1], (float) v[2]);
    }

    private static double[] toWorld(double[] local, DefeatScene.TrainerSpot stage) {
        return new double[]{stage.facingZ() * local[0] - stage.facingX() * local[2], -local[1],
                -stage.facingX() * local[0] - stage.facingZ() * local[2]};
    }
}
