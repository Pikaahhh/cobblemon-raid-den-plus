package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.github.yajatkaul.mega_showdown.event.CobbleEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets MaxPace play Mega Showdown's Dynamax end when the turn ends. */
@Mixin(value = CobbleEvents.class, remap = false)
public interface CobbleEventsInvoker {
    @Invoker("dynamaxEnded")
    static void raid_den_plus$dynamaxEnded(PokemonBattle battle, BattlePokemon pokemon) {
        throw new AssertionError();
    }
}
