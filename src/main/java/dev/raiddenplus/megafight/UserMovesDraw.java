package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

public final class UserMovesDraw {
    private static final double SHADOW_FADE_HEIGHT = 8;
    public static double shadowX, shadowZ;

    private UserMovesDraw() {}

    public static @Nullable Boolean getVisibility(Entity entity) {
        UserPath.Pose pose = UserMoves.getPose(entity);
        if (pose == null) return null;
        return !pose.hidden();
    }

    public static boolean isMoved(Entity entity) { return UserMoves.getPose(entity) != null; }

    public static void applyPose(Entity entity, PoseStack poseStack) {
        UserPath.Pose pose = UserMoves.getPose(entity);
        if (pose == null) return;

        double[] facing = UserMoves.getFacing(entity);
        float height = entity.getBbHeight();
        poseStack.translate(pose.x(), pose.y(), pose.z());
        if (pose.pitch() != 0 || pose.turn() != 0) {
            poseStack.translate(0, height / 2, 0);
            if (pose.pitch() != 0) {
                poseStack.mulPose(new Quaternionf().rotationAxis((float) pose.pitch(), (float) facing[1], 0, (float) -facing[0]));
            }
            if (pose.turn() != 0) poseStack.mulPose(new Quaternionf().rotationY((float) pose.turn()));
            poseStack.translate(0, -height / 2, 0);
        }

        if (pose.widthScale() == 1 && pose.heightScale() == 1 && pose.depthScale() == 1) return;
        float facingAngle = pose.depthScale() == pose.widthScale() ? 0 : (float) Math.atan2(facing[0], facing[1]);
        if (facingAngle != 0) poseStack.mulPose(new Quaternionf().rotationY(facingAngle));
        poseStack.scale((float) pose.widthScale(), (float) pose.heightScale(), (float) pose.depthScale());
        if (facingAngle != 0) poseStack.mulPose(new Quaternionf().rotationY(-facingAngle));
    }

    public static float getShadowStrength(Entity entity) {
        UserPath.Pose pose = UserMoves.getPose(entity);
        if (pose == null) return 1;
        if (pose.hidden()) return 0;
        double strength;
        if (pose.y() < 0) strength = 1 + pose.y() / Math.max(0.3, entity.getBbHeight() * 0.5);
        else strength = 1 - pose.y() / SHADOW_FADE_HEIGHT;
        return (float) (Math.clamp(strength, 0, 1) * Math.min(1, pose.widthScale()));
    }

    public static void moveShadow(Entity entity, PoseStack poseStack) {
        UserPath.Pose pose = UserMoves.getPose(entity);
        if (pose == null) return;
        shadowX = pose.x();
        shadowZ = pose.z();
        poseStack.translate(pose.x(), 0, pose.z());
    }

    public static void resetShadow() { shadowX = shadowZ = 0; }
}
