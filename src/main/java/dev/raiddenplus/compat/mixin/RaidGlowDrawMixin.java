package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.MaxCatchClient;
import dev.raiddenplus.compat.MaxGlow;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidStageFx;
import dev.raiddenplus.maxmove.MaxMoveReach;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Wraps the model draw of Cobblemon's Pokémon. A glowing Pokémon's body is drawn again full-bright and additive, with shells of
 * light round it (RaidGlowConsumer, SvRaidStageFx.glowType), and a Max Move's user and targets are measured on the way
 * (MaxMoveReach, so a charge starts in front of the model). The glow copies go to RaidRender's own glow buffer, because asking the
 * vanilla buffer source for a second buffer would end the body's batch mid-draw. The line Pokémon's pop-out is RaidPopMixin.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class RaidGlowDrawMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$glow(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
                                    Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
        if (!(model instanceof PosableEntityModel<?>) || ShaderPacks.shadowPass()) {
            original.call(model, pose, consumer, light, overlay, color);
            return;
        }
        light = MaxGlow.light(entity, light);
        consumer = MaxMoveReach.wrap(entity, pose, consumer);
        SvRaidIntroClient.Glow glow = SvRaidIntroClient.glow(entity);
        ResourceLocation max = glow == null ? MaxGlow.texture(entity) : null;
        if (max != null) {
            // the Max capture's giant: its own colours multiplied by a pink, then red, tint (MaxCatchClient.tint), so never lighter
            int tinted = MaxCatchClient.tint(entity, color);
            original.call(model, pose, MaxGlow.of(entity, pose, consumer,
                    RaidRender.glowBuffers().getBuffer(SvRaidStageFx.glowType(max))), light, overlay, tinted);
        } else if (glow == null) {
            original.call(model, pose, consumer, light, overlay, MaxCatchClient.tint(entity, color));
        } else {
            VertexConsumer light2 = RaidRender.glowBuffers().getBuffer(SvRaidStageFx.glowType(glow.texture()));
            original.call(model, pose, new RaidGlowConsumer(consumer, light2, glow.push(), glow.strength(), glow.rgb()), light, overlay, color);
        }
    }
}
