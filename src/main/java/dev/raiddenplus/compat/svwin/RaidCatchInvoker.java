package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Calls Cobblemon's catch attempt directly, as if the ball had just hit (used by SvRaidWin). */
@Mixin(value = EmptyPokeBallEntity.class, remap = false)
public interface RaidCatchInvoker {
    @Invoker("attemptCatch")
    void raid_den_plus$attemptCatch(PokemonEntity pokemon);
}
