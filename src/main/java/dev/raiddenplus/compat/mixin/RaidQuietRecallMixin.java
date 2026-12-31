package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megafight.MegaRaids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Mixin(value = PokemonEntity.class, remap = false)
public abstract class RaidQuietRecallMixin {
    @Inject(method = "recallWithAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$quietInRaid(CallbackInfoReturnable<CompletableFuture<Pokemon>> info) {
        PokemonEntity self = (PokemonEntity) (Object) this;
        if (self.level().isClientSide() || self.getBattleId() != null) return;
        if (!RaidUtils.isRaidDimension(self.level()) || StandardDens.isInStandardDen(self)
                || MegaRaids.isInArena(self)) {
            return;
        }
        Pokemon pokemon = self.getPokemon();
        pokemon.recall();
        info.setReturnValue(CompletableFuture.completedFuture(pokemon));
    }
}
