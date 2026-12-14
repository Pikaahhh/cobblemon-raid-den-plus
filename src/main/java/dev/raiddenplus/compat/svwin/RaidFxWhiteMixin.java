package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The raid scenes' white silhouettes (SvRaidFxClient.texture): the beaten boss is drawn with a white copy of its texture
 * (SvRaidIntroClient.whiteTexture), after the game's ObjectBlendColor 2,2,2. Also remembers each Pokémon's texture for the glow.
 */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RaidFxWhiteMixin {
    // getTextureLocation is overloaded by the bridge from Entity and the mixin isn't remapped: the dev and the production descriptor
    @Inject(method = {"getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"},
            at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$fxWhite(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = SvRaidFxClient.texture(entity, cir.getReturnValue());
        if (texture != null) cir.setReturnValue(texture);
    }
}
