package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The raid intro's white glow: the boss is drawn white from frame 142 until it breaks out at 341 (the game's ObjectBlendColor
 * 3,3,3), using a white copy of its texture (SvRaidIntroClient.whiteness, whiteTexture). The renderer's white overlay doesn't show
 * on Pokémon, hence the texture swap.
 */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RaidWhiteGlowMixin {
    // getTextureLocation is overloaded by the bridge from Entity and the mixin isn't remapped: the dev and the production descriptor
    @Inject(method = {"getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"},
            at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$raidWhite(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> cir) {
        SvRaidIntroClient.sawTexture(entity, cir.getReturnValue());
        if (SvRaidIntroClient.whiteness(entity) > 0.4f) cir.setReturnValue(SvRaidIntroClient.whiteTexture(cir.getReturnValue()));
    }
}
