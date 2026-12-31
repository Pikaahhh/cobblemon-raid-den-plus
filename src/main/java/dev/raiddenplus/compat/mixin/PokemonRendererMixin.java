package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.IntroTextures;
import dev.raiddenplus.compat.SvRaidShieldSize;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class PokemonRendererMixin {
    @Inject(method = {
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"}, at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$raidWhite(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> info) {
        IntroTextures.rememberTexture(entity, info.getReturnValue());
        if (IntroTextures.getWhiteness(entity) > 0.4f) info.setReturnValue(IntroTextures.getWhiteTexture(info.getReturnValue()));
    }

    @Inject(method = {
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLnet/minecraft/class_4587;Lnet/minecraft/class_4597;I)V"}, at = @At("HEAD"), remap = false)
    private void raid_den_plus$shieldStart(PokemonEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffer,
            int light, CallbackInfo info) {
        SvRaidShieldSize.startMeasuring(entity, stack);
    }
}
