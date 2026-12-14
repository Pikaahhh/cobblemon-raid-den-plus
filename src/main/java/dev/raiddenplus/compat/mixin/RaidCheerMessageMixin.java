package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.necro.raid.dens.common.showdown.instructions.CheerInstruction;
import dev.raiddenplus.compat.SvRaidCheer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops Raid Dens sending the cheer message for a cheer from our raid menu (SvRaidCheer). Ours goes out when the cheer's camera
 * shot starts, as in Scarlet and Violet, so without this the message would show twice.
 */
@Mixin(value = CheerInstruction.class, remap = false)
public abstract class RaidCheerMessageMixin {
    @Inject(method = "invoke", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$told(PokemonBattle battle, CallbackInfo info) {
        if (SvRaidCheer.told(battle)) info.cancel();
    }
}
