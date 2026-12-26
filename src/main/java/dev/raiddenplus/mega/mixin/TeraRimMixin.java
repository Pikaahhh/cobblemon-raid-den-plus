package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.mega.TeraCrown;
import dev.raiddenplus.mega.TeraRim;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Adds the bright edge of its Tera type to a Terastallized Pokémon's body, wrapping the model draw in LivingEntityRenderer.render for
 * Cobblemon's posable models only. */
@Mixin(LivingEntityRenderer.class)
public abstract class TeraRimMixin {
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer raid_den_plus$terapagos(MultiBufferSource source, RenderType type, Operation<VertexConsumer> original,
            @Local(argsOnly = true) LivingEntity entity) {
        if (TeraCrown.species(entity, TeraCrown.TERAPAGOS) && !MegaShowdownConfig.legacyTeraEffect && entity instanceof PokemonEntity mon
                && mon.getDelegate() instanceof PokemonClientDelegate state) {
            String aspect = TeraCrown.aspect(entity);
            if (aspect != null) {
                type = MSDRenderTypes.pokemonShader(
                        VaryingModelRepository.INSTANCE.getTexture(mon.getPokemon().getSpecies().getResourceIdentifier(), state), aspect);
            }
        }
        return original.call(source, type);
    }

    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void raid_den_plus$teraRim(EntityModel<?> model, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
            Operation<Void> original, @Local(argsOnly = true) LivingEntity entity, @Local(argsOnly = true) MultiBufferSource buffer) {
        original.call(model, pose, model instanceof PosableEntityModel<?> ? TeraRim.wrap(entity, pose, consumer, buffer) : consumer, light,
                overlay, color);
    }
}
