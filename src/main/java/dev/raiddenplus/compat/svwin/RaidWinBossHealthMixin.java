package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.compat.SvRaidWin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a beaten raid boss in the Scarlet/Violet dens standing (SvRaidWin). The last hit leaves its Pokémon at 0 HP, and without
 * this Cobblemon's updateHealth would copy that onto the entity and it would faint.
 */
@Mixin(value = PokemonServerDelegate.class, remap = false)
public abstract class RaidWinBossHealthMixin {
    @Inject(method = "updateHealth", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$standing(Pokemon pokemon, CallbackInfo info) {
        if (pokemon.getCurrentHealth() <= 0 && SvRaidWin.holdsUp(((PokemonServerDelegate) (Object) this).getEntity(), pokemon)) info.cancel();
    }
}
