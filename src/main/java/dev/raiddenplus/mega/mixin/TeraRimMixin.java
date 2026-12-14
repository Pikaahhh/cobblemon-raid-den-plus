package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.mega.TeraRim;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Adds the bright edge of its Tera type to a Terastallized Pokémon's body (mega.TeraRim), wrapping the model draw in
 *  LivingEntityRenderer.render for Cobblemon's posable models only. Chains with the raid glows (compat.mixin.RaidGlowDrawMixin,
 *  compat.svwin.RaidFxGlowMixin) on the same call. */
@Mixin(LivingEntityRenderer.class)
public abstract class TeraRimMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$teraRim(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
                                       Operation<Void> original, @Local(argsOnly = true) LivingEntity entity,
                                       @Local(argsOnly = true) MultiBufferSource buffer) {
        original.call(model, pose, model instanceof PosableEntityModel<?> ? TeraRim.wrap(entity, pose, consumer, buffer) : consumer, light, overlay, color);
    }
}
