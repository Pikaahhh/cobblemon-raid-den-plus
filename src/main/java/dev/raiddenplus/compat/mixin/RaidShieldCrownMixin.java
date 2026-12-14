package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.render.layerEntities.TeraHatsLayer;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.SvRaidShieldSize;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands SvRaidShieldSize Mega Showdown's Tera crown model and the pose stack it is drawn with, wherever it sits (TeraCrownMixin). */
@Mixin(value = TeraHatsLayer.class, remap = false)
public abstract class RaidShieldCrownMixin {
    // by name only: the call's descriptor holds Minecraft types, intermediary in production, and neither method is overloaded
    @Inject(method = "render",
            at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render", ordinal = 0),
            remap = false)
    private void raid_den_plus$shieldCrown(CallbackInfo ci, @Local(argsOnly = true) PokemonEntity entity, @Local(argsOnly = true) PoseStack stack,
                                               @Local PosableModel model) {
        SvRaidShieldSize.crown(entity, model, stack);
    }
}
