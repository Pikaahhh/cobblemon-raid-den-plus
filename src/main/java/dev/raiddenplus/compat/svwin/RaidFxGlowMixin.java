package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class RaidFxGlowMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$fxGlow(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int colour,
            Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
        SvRaidFxClient.Glow glow = null;
        if (model instanceof PosableEntityModel<?> && !ShaderPacks.isShadowPass()) glow = BossGlow.getGlow(entity);
        if (glow == null) {
            original.call(model, pose, consumer, light, overlay, colour);
            return;
        }
        VertexConsumer glowConsumer = RaidRender.getFxGlowBuffers().getBuffer(SvRaidFxRenderer.getGlowType(glow.texture()));
        original.call(model, pose, new RaidGlowConsumer(consumer, glowConsumer, glow.layerOffsets(), glow.layerStrengths(), glow.colour()),
                light, overlay, colour);
    }
}
