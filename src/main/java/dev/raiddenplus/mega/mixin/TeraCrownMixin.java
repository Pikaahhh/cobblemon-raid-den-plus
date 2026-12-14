package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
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
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** Moves Mega Showdown's Tera crown (TeraHatsLayer.render) to mega.TeraCrown's centred, sized stand-in wherever TeraCrown made one:
 *  a model with no "head" locator, where the crown would not be drawn at all, or one whose locator sits off the head. Otherwise the
 *  crown stays on "head". */
// TeraHatsLayer.render and PosableModel.render are each a single overload whose descriptors hold Minecraft types (intermediary in
// production), so both are targeted by name
@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class TeraCrownMixin {
    @WrapOperation(method = "render",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), remap = false)
    private Object raid_den_plus$standIn(Map<Object, Object> locators, Object key, Operation<Object> original,
                                             @Local(argsOnly = true) PokemonEntity entity) {
        Object ours = TeraCrown.MARKER.equals(key) ? locators.get(TeraCrown.LOCATOR) : null;
        Object at = ours != null ? ours : original.call(locators, key);
        // a Tera raid boss wears the crown at Scarlet/Violet's raid size (compat.SvRaidIntroClient.RAID_CROWN)
        float scale = TeraCrown.MARKER.equals(key) ? SvRaidIntroClient.raidCrownScale(entity) : 1f;
        if (scale != 1f && at instanceof MatrixWrapper m) {
            MatrixWrapper scaled = new MatrixWrapper();
            scaled.updateMatrix(new Matrix4f(m.getMatrix()).scale(scale));
            return scaled;
        }
        return at;
    }

    /** Gives the crown the same bright edge as the body (mega.TeraRim). */
    @WrapOperation(method = "render",
            at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"), remap = false)
    private void raid_den_plus$rim(PosableModel model, RenderContext context, PoseStack pose, VertexConsumer consumer, int light, int overlay, int color,
                                       Operation<Void> original, @Local(argsOnly = true) PokemonEntity entity, @Local(argsOnly = true) MultiBufferSource buffer) {
        original.call(model, context, pose, TeraRim.wrap(entity, pose, consumer, buffer), light, overlay, color);
    }
}
