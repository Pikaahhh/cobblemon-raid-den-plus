package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.github.yajatkaul.mega_showdown.event.CobbleEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Mega Showdown's Dynamax end (the shrink, the msd:dmax aspect, the revert effect), which compat.MaxPace plays at the turn's end. */
@Mixin(value = CobbleEvents.class, remap = false)
public interface CobbleEventsInvoker {
    @Invoker("dynamaxEnded")
    static void raid_den_plus$dynamaxEnded(PokemonBattle battle, BattlePokemon pokemon) {
        throw new AssertionError();
    }
}
