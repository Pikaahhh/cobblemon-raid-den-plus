package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.maxmove.MaxMoveReach;
import dev.raiddenplus.megafight.MegaDuelClient;
import dev.raiddenplus.megafight.RogueRim;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$glow(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int colour,
            Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
        if (!(model instanceof PosableEntityModel<?>) || ShaderPacks.isShadowPass()) {
            original.call(model, pose, consumer, light, overlay, colour);
            return;
        }

        consumer = MaxMoveReach.wrap(entity, pose, consumer);
        SvRaidIntroClient.Glow glow = IntroTextures.getGlow(entity);
        if (glow != null) {
            VertexConsumer glowConsumer = RaidRender.getGlowBuffers().getBuffer(SvRaidStageFx.glowType(glow.texture()));
            consumer = new RaidGlowConsumer(consumer, glowConsumer, glow.outlineWidths(), glow.layerStrengths(), glow.rgb());
        } else {
            ResourceLocation maxTexture = MaxGlow.getGlowTexture(entity);
            colour = MaxCatchClient.tintPulled(entity, colour);
            if (maxTexture == null) {
                consumer = RogueRim.wrap(entity, pose, consumer);
            } else {
                consumer = MaxGlow.create(entity, pose, consumer,
                        RaidRender.getGlowBuffers().getBuffer(SvRaidStageFx.glowType(maxTexture)));
            }
        }
        original.call(model, pose, consumer, light, overlay, colour);
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noNamesInCatch(CallbackInfoReturnable<Boolean> info) {
        if (SvRaidFxClient.isCatching() || SvRaidFxClient.hasWonOutside() || MegaDuelClient.isActive()) info.setReturnValue(false);
    }
}
