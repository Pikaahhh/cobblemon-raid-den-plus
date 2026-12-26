package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.MegaBody;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps count of the Megas that hang in the air. */
@Mixin(value = PokemonEntity.class, remap = false)
public abstract class MegaBodyMixin {
    @Inject(method = {"tick", "method_5773"}, at = @At("HEAD"), remap = false)
    private void raid_den_plus$counted(CallbackInfo info) {
        MegaBody.tick((PokemonEntity) (Object) this);
    }
}
