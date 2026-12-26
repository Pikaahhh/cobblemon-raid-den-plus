package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.megafight.MegaFightFade;
import dev.raiddenplus.megafight.MegaFightFlash;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Mega fight boss's white hit flash. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class PokemonFlashMixin {
    @Inject(method = {
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"}, at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$hitFlash(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> cir) {
        boolean flashes = MegaFightFlash.flashing(entity.getId());
        ResourceLocation faded = MegaFightFade.texture(entity.getId(), cir.getReturnValue(), flashes);
        if (faded != null) {
            cir.setReturnValue(faded);
        } else if (flashes) {
            cir.setReturnValue(SvRaidIntroClient.whiteTexture(cir.getReturnValue()));
        }
    }
}
