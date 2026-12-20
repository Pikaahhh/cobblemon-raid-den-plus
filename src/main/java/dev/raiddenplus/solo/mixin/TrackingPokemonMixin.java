package dev.raiddenplus.solo.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.solo.TrackingHold;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Holds back Cobblemon's discard of a Pokémon its owner stopped seeing until vanilla's loop is done (TrackingHold). Overrides
 * Entity.stopSeenByPlayer, hence "method_5742" in production.
 */
@Mixin(value = PokemonEntity.class, remap = false)
public abstract class TrackingPokemonMixin {
    @Inject(method = {"stopSeenByPlayer", "method_5742"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void raid_den_plus$holdUnseen(ServerPlayer player, CallbackInfo info) {
        if (TrackingHold.hold((PokemonEntity) (Object) this, player)) info.cancel();
    }
}
