package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The raid intro's white glow: the boss is drawn white from frame 142 until it breaks out at 341, using a white copy of its texture. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RaidWhiteGlowMixin {
    @Inject(method = {
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"}, at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$raidWhite(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> cir) {
        SvRaidIntroClient.sawTexture(entity, cir.getReturnValue());
        if (SvRaidIntroClient.whiteness(entity) > 0.4f) cir.setReturnValue(SvRaidIntroClient.whiteTexture(cir.getReturnValue()));
    }
}
