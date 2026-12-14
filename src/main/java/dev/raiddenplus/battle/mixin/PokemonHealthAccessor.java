package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Sets a Pokémon's HP field directly, without setCurrentHealth's faint handling (BattleHeal puts a fainted Pokémon back that way). */
@Mixin(value = Pokemon.class, remap = false)
public interface PokemonHealthAccessor {
    @Accessor("currentHealth")
    void raid_den_plus$setHealthField(int health);
}
