package dev.raiddenplus.megafight.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.megafight.MegaFightFade;
import dev.raiddenplus.megafight.UserMovesDraw;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class UserMovesMixin {
    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$checkVisibility(Entity entity, Frustum frustum, double x, double y, double z,
            CallbackInfoReturnable<Boolean> info) {
        if (MegaFightFade.isGone(entity.getId())) {
            info.setReturnValue(false);
            return;
        }
        Boolean isVisible = UserMovesDraw.getVisibility(entity);
        if (isVisible != null) info.setReturnValue(isVisible);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void raid_den_plus$applyMovePose(EntityRenderer renderer, Entity entity, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffer, int light, Operation<Void> original) {
        if (!UserMovesDraw.isMoved(entity)) {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
            return;
        }
        pose.pushPose();
        UserMovesDraw.applyPose(entity, pose);
        try {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
        } finally {
            pose.popPose();
        }
    }

    @WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V"))
    private void raid_den_plus$moveShadow(PoseStack pose, MultiBufferSource buffer, Entity entity, float strength, float partial,
            LevelReader level, float size, Operation<Void> original) {
        if (!UserMovesDraw.isMoved(entity)) {
            float shadowScale = Math.min(1, BodyActs.getShadowSize(entity));
            if (shadowScale > 0.03f) original.call(pose, buffer, entity, strength, partial, level, size * shadowScale);
            return;
        }
        float shadowStrength = strength * UserMovesDraw.getShadowStrength(entity);
        if (shadowStrength <= 0) return;
        pose.pushPose();
        UserMovesDraw.moveShadow(entity, pose);
        try {
            original.call(pose, buffer, entity, shadowStrength, partial, level, size);
        } finally {
            UserMovesDraw.resetShadow();
            pose.popPose();
        }
    }

    @WrapOperation(method = "renderShadow", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(DDD)D", ordinal = 0))
    private static double raid_den_plus$shadowX(double partial, double from, double to, Operation<Double> original) {
        return original.call(partial, from, to) + UserMovesDraw.shadowX;
    }

    @WrapOperation(method = "renderShadow", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(DDD)D", ordinal = 2))
    private static double raid_den_plus$shadowZ(double partial, double from, double to, Operation<Double> original) {
        return original.call(partial, from, to) + UserMovesDraw.shadowZ;
    }
}
