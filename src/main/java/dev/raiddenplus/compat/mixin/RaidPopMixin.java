package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies a line Pokémon's pop-out in the raid intro (SvRaidIntroClient.popTransform: a scale about its middle and a lift) to the
 * whole entity draw, so its layers and held item move with the body.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class RaidPopMixin {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void raid_den_plus$pop(EntityRenderer renderer, Entity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffer,
                                   int light, Operation<Void> original) {
        float[] pop = entity instanceof LivingEntity living ? SvRaidIntroClient.popTransform(living) : null;
        if (pop == null) {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
            return;
        }
        float half = entity.getBbHeight() / 2;
        pose.pushPose();
        pose.translate(0f, half + pop[1], 0f);
        pose.scale(pop[0], pop[0], pop[0]);
        pose.translate(0f, -half, 0f);
        try {
            original.call(renderer, entity, yaw, partial, pose, buffer, light);
        } finally {
            pose.popPose();
        }
    }
}
