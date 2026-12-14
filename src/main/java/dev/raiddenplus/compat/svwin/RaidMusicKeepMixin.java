package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import dev.raiddenplus.compat.SvRaidFxClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the raid's music going between its battles. Raid Dens ends the battle when the player is knocked out and starts a new one
 * after the revival, and Cobblemon stops the battle music at each end; while the raid goes on (SvRaidFxClient.raidMusicHeld) that
 * stop is skipped.
 */
@Mixin(value = BattleMusicController.class, remap = false)
public abstract class RaidMusicKeepMixin {
    @Inject(method = "endMusic", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidGap(CallbackInfo info) {
        if (SvRaidFxClient.raidMusicHeld("the battle's end")) info.cancel();
    }
}
