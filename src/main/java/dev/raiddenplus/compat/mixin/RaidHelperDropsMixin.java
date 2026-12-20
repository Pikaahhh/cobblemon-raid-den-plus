package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import dev.raiddenplus.compat.SvRaidHelpers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops a helper trainer's Pokémon dropping loot when it faints. It has no owner, so Cobblemon treats it as a wild one. */
@Mixin(value = PokemonServerDelegate.class, remap = false)
public abstract class RaidHelperDropsMixin {
    @Shadow
    public PokemonEntity entity;

    @Inject(method = "doDeathDrops()V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noHelperLoot(CallbackInfo info) {
        if (entity != null && entity.getTags().contains(SvRaidHelpers.TAG)) info.cancel();
    }
}
