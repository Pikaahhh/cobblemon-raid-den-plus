package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.compat.SvRaidHandoff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// CatchRate Display's tile sits right on top of the boss
@Pseudo
@Mixin(targets = "com.catchrate.client.CatchRateHudRenderer", remap = false)
public abstract class RaidCatchRateMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void raid_den_plus$noTileInDen(CallbackInfo info) {
        if (SvRaidDensClient.getDenType() != null || SvRaidHandoff.shouldHideRaidUi()) info.cancel();
    }
}
