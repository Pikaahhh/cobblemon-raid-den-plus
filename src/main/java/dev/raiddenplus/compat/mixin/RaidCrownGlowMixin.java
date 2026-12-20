package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.render.layerEntities.TeraHatsLayer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidStageFx;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws the raid boss's Tera crown white and glowing while the boss itself glows (SvRaidFxClient.crownWhite), to match the body
 * (RaidGlowDrawMixin, RaidWhiteGlowMixin): a white texture, shells of light round it and none of its own glowing layers.
 */
@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class RaidCrownGlowMixin {
    /** Selectors are by name only: the call descriptors hold Minecraft types, which are intermediary names in the production jars,
     *  and none of these methods is overloaded. */
    @Unique
    private static final String RENDER = "render";
    @Unique
    private static ResourceLocation raid_den_plus$crown;

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/repository/VaryingModelRepository;getTexture"),
            remap = false)
    private ResourceLocation raid_den_plus$whiteCrown(VaryingModelRepository models, ResourceLocation id, PosableState state, Operation<ResourceLocation> original,
                                                    @Local(argsOnly = true) PokemonEntity entity) {
        ResourceLocation texture = original.call(models, id, state);
        raid_den_plus$crown = texture;
        return SvRaidFxClient.crownWhite(entity) > 0.4f ? SvRaidIntroClient.whiteTexture(texture) : texture;
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"),
            remap = false)
    private void raid_den_plus$glowCrown(PosableModel model, RenderContext context, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
                                             Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity, @Local(argsOnly = true) MultiBufferSource buffer) {
        float white = SvRaidFxClient.crownWhite(entity);
        if (white <= 0.02f || raid_den_plus$crown == null || ShaderPacks.shadowPass()) {
            original.call(model, context, pose, consumer, light, overlay, color);
            return;
        }
        float unit = (float) (Math.max(0.5, SvRaidIntroClient.drawnHeight(entity)) * 0.014);
        VertexConsumer shells = RaidRender.glowBuffers().getBuffer(SvRaidStageFx.glowType(SvRaidIntroClient.lightTexture(raid_den_plus$crown)));
        original.call(model, context, pose, new RaidGlowConsumer(consumer, shells, new float[]{0, unit, 2.2f * unit, 3.8f * unit},
                new float[]{white, 0.45f * white, 0.22f * white, 0.1f * white}, 0xFFFFFF), light, overlay, color);
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;withLayerContext"),
            remap = false)
    private void raid_den_plus$plainCrown(PosableModel model, MultiBufferSource buffer, PosableState state, Iterable<?> layers, Function0<Unit> draw,
                                              Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity) {
        if (SvRaidFxClient.crownWhite(entity) <= 0.4f) original.call(model, buffer, state, layers, draw);
    }
}
