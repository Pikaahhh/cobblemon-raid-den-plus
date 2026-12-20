package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.render.layerEntities.DynamaxCloudsLayer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.MaxGlow;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.mega.DynamaxCloud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Places Mega Showdown's Dynamax clouds at mega.DynamaxCloud's locator, so models with no "clouds_loc" or "head" locator get
 *  clouds too, and lifts them just over the Pokémon's head (compat.MaxGlow.clouds).
 *  DynamaxCloudsLayer.render looks up "clouds_loc" then "head" in the locator map, then poses the clouds model with
 *  applyAnimations. Cobblemon ships intermediary names, so applyAnimations is matched by owner and name only. */
@Mixin(value = DynamaxCloudsLayer.class, remap = false)
public abstract class MaxCloudsMixin {
    /** Answers both lookups with DynamaxCloud's locator when there is one. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), remap = false)
    private Object raid_den_plus$cloudLocator(Map<Object, Object> locators, Object key, Operation<Object> original) {
        Object ours = locators.get(DynamaxCloud.LOCATOR);
        return ours != null ? ours : original.call(locators, key);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;applyAnimations"), remap = false)
    private void raid_den_plus$maxClouds(CallbackInfo info, @Local(argsOnly = true) PokemonEntity mon, @Local(argsOnly = true) PoseStack pose) {
        if (!ShaderPacks.shadowPass()) MaxGlow.clouds(mon, pose);
    }
}
