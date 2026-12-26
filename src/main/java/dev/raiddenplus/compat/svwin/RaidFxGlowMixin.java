package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidFxRenderer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The raid scenes' glow on the boss. */
@Mixin(LivingEntityRenderer.class)
public abstract class RaidFxGlowMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$fxGlow(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
            Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
        SvRaidFxClient.Glow glow = model instanceof PosableEntityModel<?> && !ShaderPacks.shadowPass() ? SvRaidFxClient.glow(entity) : null;
        if (glow == null) {
            original.call(model, pose, consumer, light, overlay, color);
            return;
        }
        VertexConsumer extra = RaidRender.fxGlowBuffers().getBuffer(SvRaidFxRenderer.glowType(glow.texture()));
        original.call(model, pose, new RaidGlowConsumer(consumer, extra, glow.push(), glow.strength(), glow.rgb()), light, overlay, color);
    }
}
