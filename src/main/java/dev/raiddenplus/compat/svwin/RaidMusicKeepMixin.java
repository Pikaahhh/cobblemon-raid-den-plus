package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import dev.raiddenplus.compat.RaidMusicHold;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleMusicController.class, remap = false)
public abstract class RaidMusicKeepMixin {
    @Inject(method = "endMusic", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidGap(CallbackInfo info) {
        if (RaidMusicHold.isRaidMusicHeld()) info.cancel();
    }
}
