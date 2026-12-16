package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.SvRaidShieldSize;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells SvRaidShieldSize when Cobblemon starts drawing a Pokémon, and where its pose stack is at that point. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RaidShieldBodyMixin {
    // render is overloaded by bridge methods, so the selector gives the full descriptor
    @Inject(method = "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), remap = false)
    private void raid_den_plus$shieldStart(PokemonEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffer, int light, CallbackInfo ci) {
        SvRaidShieldSize.start(entity, stack);
    }
}
