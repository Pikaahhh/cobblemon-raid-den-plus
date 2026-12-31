package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.render.layerEntities.TeraHatsLayer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.IntroCamera;
import dev.raiddenplus.mega.TeraCrown;
import dev.raiddenplus.mega.TeraRim;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class TeraCrownMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), remap = false)
    private Object raid_den_plus$standIn(Map<Object, Object> locators, Object key, Operation<Object> original,
            @Local(argsOnly = true) PokemonEntity entity) {
        if (!TeraCrown.HEAD_LOCATOR.equals(key)) return original.call(locators, key);
        if (TeraCrown.hasNoCrown(entity)) return null;
        Object crownLocator = locators.get(TeraCrown.LOCATOR);
        Object locator = crownLocator == null ? original.call(locators, key) : crownLocator;
        float scale = IntroCamera.getCrownScale(entity);
        if (scale != 1f && locator instanceof MatrixWrapper matrix) return TeraCrown.scaled(matrix, scale);
        return locator;
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"), remap = false)
    private void raid_den_plus$addRim(PosableModel model, RenderContext context, PoseStack pose, VertexConsumer consumer, int light,
            int overlay, int color, Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity) {
        TeraCrown.crownEntity = entity;
        try {
            original.call(model, context, pose, TeraRim.addRim(entity, pose, consumer, null), light, overlay, color);
        } finally {
            TeraCrown.crownEntity = null;
        }
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;withLayerContext"), remap = false)
    private void raid_den_plus$crownLayers(PosableModel model, MultiBufferSource buffer, PosableState state, Iterable<ModelLayer> layers,
            Function0<Unit> action, Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity) {
        TeraCrown.crownEntity = entity;
        try {
            original.call(model, buffer, state, layers, action);
        } finally {
            TeraCrown.crownEntity = null;
        }
    }
}
