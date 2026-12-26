package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.github.yajatkaul.mega_showdown.event.CobbleEvents;
import dev.raiddenplus.compat.MaxPace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds back Mega Showdown's Dynamax end until the turn is over. */
@Mixin(value = CobbleEvents.class, remap = false)
public abstract class MsdDynamaxEndMixin {
    @Inject(method = "dynamaxEnded", at = @At("HEAD"), cancellable = true, remap = false)
    private static void raid_den_plus$holdShrink(PokemonBattle battle, BattlePokemon pokemon, CallbackInfo info) {
        if (MaxPace.deferShrink(battle, pokemon)) info.cancel();
    }
}
