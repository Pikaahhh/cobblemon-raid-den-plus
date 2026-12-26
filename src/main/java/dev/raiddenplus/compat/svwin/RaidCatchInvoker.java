package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Starts Cobblemon's own catch, as a ball that has just hit does. */
@Mixin(value = EmptyPokeBallEntity.class, remap = false)
public interface RaidCatchInvoker {
    @Invoker("attemptCatch")
    void raid_den_plus$attemptCatch(PokemonEntity pokemon);
}
