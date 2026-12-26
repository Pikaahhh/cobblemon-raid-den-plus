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
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.mega.TeraCrown;
import dev.raiddenplus.mega.TeraRim;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** Moves Mega Showdown's Tera crown to where TeraCrown puts it. */
@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class TeraCrownMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), remap = false)
    private Object raid_den_plus$standIn(Map<Object, Object> locators, Object key, Operation<Object> original,
            @Local(argsOnly = true) PokemonEntity entity) {
        if (TeraCrown.MARKER.equals(key) && TeraCrown.bare(entity)) return null;
        Object ours = TeraCrown.MARKER.equals(key) ? locators.get(TeraCrown.LOCATOR) : null;
        Object at = ours != null ? ours : original.call(locators, key);
        float scale = TeraCrown.MARKER.equals(key) ? SvRaidIntroClient.raidCrownScale(entity) : 1f;
        return scale != 1f && at instanceof MatrixWrapper m ? TeraCrown.scaled(m, scale) : at;
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"), remap = false)
    private void raid_den_plus$rim(PosableModel model, RenderContext context, PoseStack pose, VertexConsumer consumer, int light,
            int overlay, int color, Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity,
            @Local(argsOnly = true) MultiBufferSource buffer) {
        TeraCrown.crownEntity = entity;
        try {
            original.call(model, context, pose, TeraRim.wrap(entity, pose, consumer, buffer), light, overlay, color);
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
