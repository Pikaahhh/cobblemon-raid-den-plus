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

@Mixin(value = DynamaxCloudsLayer.class, remap = false)
public abstract class MaxCloudsMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"), remap = false)
    private Object raid_den_plus$cloudLocator(Map<Object, Object> locators, Object key, Operation<Object> original) {
        Object ourLocator = locators.get(DynamaxCloud.LOCATOR);
        if (ourLocator != null) return ourLocator;
        return original.call(locators, key);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;applyAnimations"), remap = false)
    private void raid_den_plus$maxClouds(CallbackInfo info, @Local(argsOnly = true) PokemonEntity pokemon,
            @Local(argsOnly = true) PoseStack pose) {
        if (!ShaderPacks.isShadowPass()) MaxGlow.placeClouds(pokemon, pose);
    }
}
