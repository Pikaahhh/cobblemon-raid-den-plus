package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.github.yajatkaul.mega_showdown.event.CobbleEvents;
import dev.raiddenplus.compat.MaxPace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds back Mega Showdown's Dynamax end (CobbleEvents.dynamaxEnded: the shrink, the msd:dmax aspect, the revert effect) until the
 *  turn is over (compat.MaxPace.deferShrink). Mega Showdown runs it as soon as the "-end ... Dynamax" line is read, which is while
 *  the Pokémon's last Max Move is still playing. Only in Max raids; other battles keep Mega Showdown's timing. */
@Mixin(value = CobbleEvents.class, remap = false)
public abstract class MsdDynamaxEndMixin {
    @Inject(method = "dynamaxEnded", at = @At("HEAD"), cancellable = true, remap = false)
    private static void raid_den_plus$holdShrink(PokemonBattle battle, BattlePokemon pokemon, CallbackInfo info) {
        if (MaxPace.deferShrink(battle, pokemon)) info.cancel();
    }
}
