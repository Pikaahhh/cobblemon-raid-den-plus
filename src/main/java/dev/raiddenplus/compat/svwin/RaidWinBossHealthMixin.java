package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.compat.SvRaidWin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Cobblemon makes anything on 0 HP faint but the boss has to stay standing
@Mixin(value = PokemonServerDelegate.class, remap = false)
public abstract class RaidWinBossHealthMixin {
    @Inject(method = "updateHealth", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keepBossStanding(Pokemon pokemon, CallbackInfo info) {
        if (pokemon.getCurrentHealth() <= 0 && SvRaidWin.keepsBoss(((PokemonServerDelegate) (Object) this).getEntity())) info.cancel();
    }
}
