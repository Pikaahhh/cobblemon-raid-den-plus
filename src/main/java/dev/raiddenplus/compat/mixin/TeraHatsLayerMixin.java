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
import dev.raiddenplus.compat.*;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class TeraHatsLayerMixin {
    @Unique private static ResourceLocation raid_den_plus$crown;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render", ordinal = 0), remap = false)
    private void raid_den_plus$shieldCrown(CallbackInfo info, @Local(argsOnly = true) PokemonEntity entity,
            @Local(argsOnly = true) PoseStack stack, @Local PosableModel model) {
        SvRaidShieldSize.measureCrown(entity, model, stack);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/repository/VaryingModelRepository;getTexture"), remap = false)
    private ResourceLocation raid_den_plus$whiteCrown(VaryingModelRepository models, ResourceLocation id, PosableState state,
            Operation<ResourceLocation> original, @Local(argsOnly = true) PokemonEntity entity) {
        ResourceLocation texture = original.call(models, id, state);
        raid_den_plus$crown = texture;
        if (BossGlow.getCrownWhiteness(entity) > 0.4f) return IntroTextures.getWhiteTexture(texture);
        return texture;
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"), remap = false)
    private void raid_den_plus$glowCrown(PosableModel model, RenderContext context, PoseStack pose, VertexConsumer consumer, int light,
            int overlay, int colour, Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity,
            @Local(argsOnly = true) MultiBufferSource buffer) {
        float whiteness = BossGlow.getCrownWhiteness(entity);
        if (whiteness <= 0.02f || raid_den_plus$crown == null || ShaderPacks.isShadowPass()) {
            original.call(model, context, pose, consumer, light, overlay, colour);
            return;
        }
        float shellGap = (float) (Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity)) * 0.014);
        VertexConsumer glowConsumer = RaidRender.getGlowBuffers()
                .getBuffer(SvRaidStageFx.glowType(IntroTextures.getLightTexture(raid_den_plus$crown)));
        original.call(model, context, pose, new RaidGlowConsumer(consumer, glowConsumer,
                new float[]{0, shellGap, 2.2f * shellGap, 3.8f * shellGap},
                new float[]{whiteness, 0.45f * whiteness, 0.22f * whiteness, 0.1f * whiteness}, 0xFFFFFF), light, overlay, colour);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;withLayerContext"), remap = false)
    private void raid_den_plus$plainCrown(PosableModel model, MultiBufferSource buffer, PosableState state, Iterable<?> layers,
            Function0<Unit> draw, Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity) {
        if (BossGlow.getCrownWhiteness(entity) <= 0.4f) original.call(model, buffer, state, layers, draw);
    }
}
