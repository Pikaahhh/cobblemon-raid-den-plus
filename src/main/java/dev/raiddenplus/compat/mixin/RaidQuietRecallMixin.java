package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Replaces Cobblemon's animated recall with an instant one for Pokémon outside a battle in Raid Dens' raid dimension, so there is
 * no recall beam or sound after a raid scene or at the end of a battle. Recalls during a battle (switching) keep the beam.
 */
@Mixin(value = PokemonEntity.class, remap = false)
public abstract class RaidQuietRecallMixin {
    @Inject(method = "recallWithAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$quietInRaid(CallbackInfoReturnable<CompletableFuture<Pokemon>> info) {
        PokemonEntity self = (PokemonEntity) (Object) this;
        if (self.level().isClientSide() || self.getBattleId() != null) return;
        if (!self.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension")) return;
        Pokemon pokemon = self.getPokemon();
        RaidDenPlus.LOGGER.debug("{} put away quietly (no recall beam in the raid dimension)", pokemon.getSpecies().getName());
        pokemon.recall();
        info.setReturnValue(CompletableFuture.completedFuture(pokemon));
    }
}
