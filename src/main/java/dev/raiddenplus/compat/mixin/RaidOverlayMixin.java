package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.client.gui.screens.RaidOverlay;
import dev.raiddenplus.compat.SvRaidHudClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = RaidOverlay.class, remap = false)
public abstract class RaidOverlayMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideRaidBox(CallbackInfo info) {
        if (SvRaidHudClient.hidesRaidBox()) info.cancel();
    }

    @Inject(method = "getButtons", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$hideButtons(CallbackInfoReturnable<List<?>> info) {
        if (SvRaidHudClient.hidesRaidBox()) info.setReturnValue(List.of());
    }
}
