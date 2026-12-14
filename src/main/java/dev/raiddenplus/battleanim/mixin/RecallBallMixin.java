package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.render.layer.PlayerRecallBallRenderer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skips Cobblemon's recall ball layer (PlayerRecallBallRenderer) while our own ball is in the player's hand for a recall
 * (BattleAnims.ownsBall). The layer is skipped where LivingEntityRenderer.render calls it, so every name here is a remapped Minecraft
 * one rather than a Cobblemon override.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class RecallBallMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void raid_den_plus$ourBall(RenderLayer<?, ?> layer, PoseStack poseStack, MultiBufferSource buffers, int light, Entity entity, float limbSwing,
                                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch, Operation<Void> original) {
        if (layer instanceof PlayerRecallBallRenderer<?> && BattleAnims.ownsBall(entity.getId())) return;
        original.call(layer, poseStack, buffers, light, entity, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch);
    }
}
