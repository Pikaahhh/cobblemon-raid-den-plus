package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.gui.components.toasts.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ToastComponent.class)
public abstract class RaidFxToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noToastInDen(Toast toast, CallbackInfo info) {
        if (SvRaidFxClient.shouldHoldToasts()) {
            SvRaidFxClient.holdToast(toast);
            info.cancel();
        } else if (toast instanceof AdvancementToast && SvRaidFxClient.isInDen()) info.cancel();
    }

    @Inject(method = "getToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$heldToast(Class<?> type, Object token, CallbackInfoReturnable<Toast> info) {
        if (!SvRaidFxClient.shouldHoldToasts()) return;
        Toast held = SvRaidFxClient.findHeldToast(type, token);
        if (held != null) info.setReturnValue(held);
    }
}
