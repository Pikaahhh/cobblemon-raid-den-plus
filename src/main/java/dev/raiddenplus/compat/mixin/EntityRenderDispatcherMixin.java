package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.MaxGlow;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @ModifyReturnValue(method = "getPackedLightCoords", at = @At("RETURN"))
    private int raid_den_plus$brightenLight(int light) { return MaxGlow.brightenLight(light); }

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidHideTrainers(Entity entity, Frustum frustum, double x, double y, double z,
            CallbackInfoReturnable<Boolean> info) {
        if (SvRaidIntroClient.shouldHide(entity)) info.setReturnValue(false);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void raid_den_plus$popIn(EntityRenderer renderer, Entity entity, float yaw, float partial, PoseStack pose,
            MultiBufferSource buffer, int light, Operation<Void> original) {
        float[] popTransform = null;
        if (entity instanceof LivingEntity living) popTransform = SvRaidIntroClient.getPopTransform(living);
        if (popTransform == null) {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
            return;
        }

        float halfHeight = entity.getBbHeight() / 2;
        pose.pushPose();
        pose.translate(0f, halfHeight + popTransform[1], 0f);
        pose.scale(popTransform[0], popTransform[0], popTransform[0]);
        pose.translate(0f, -halfHeight, 0f);
        try {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
        } finally {
            pose.popPose();
        }
    }
}
