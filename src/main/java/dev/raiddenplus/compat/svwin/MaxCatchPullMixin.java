package dev.raiddenplus.compat.svwin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.MaxCatchClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Draws the giant being pulled into the ball in the Max Raid capture scene (compat.MaxCatchClient.pull). The whole entity draw
 *  (body, layers, glow) is scaled towards the ball's centre rather than the entity's feet, where the pose stack sits at this call. */
@Mixin(EntityRenderDispatcher.class)
public abstract class MaxCatchPullMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    @SuppressWarnings("rawtypes")
    private void raid_den_plus$maxCatchPull(EntityRenderer renderer, Entity entity, float yaw, float partial, PoseStack poseStack,
                                                               MultiBufferSource buffer, int light, Operation<Void> original) {
        double[] pull = entity instanceof LivingEntity living ? MaxCatchClient.pull(living, partial) : null;
        if (pull == null) {
            original.call(renderer, entity, yaw, partial, poseStack, buffer, light);
            return;
        }
        float s = (float) pull[3];
        poseStack.pushPose();
        poseStack.translate((float) pull[0], (float) pull[1], (float) pull[2]);
        poseStack.scale(s, s, s);
        poseStack.translate((float) -pull[0], (float) -pull[1], (float) -pull[2]);
        try {
            original.call(renderer, entity, yaw, partial, poseStack, buffer, light);
        } finally {
            poseStack.popPose();
        }
    }
}
