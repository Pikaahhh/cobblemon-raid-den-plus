package dev.raiddenplus.compat.svwin;

import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Toasts in the dens. From the raid's end until the player is home (SvRaidFxClient.holdsToasts) every toast is held back and shown
 * once home, so none land over the catch and the rewards. getToast also finds a held one, so recipe toasts still merge. Otherwise
 * advancement toasts are dropped inside a den (Raid Dens' "Goal Reached!" ones); the advancements themselves are still granted.
 */
@Mixin(ToastComponent.class)
public abstract class RaidFxToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noToastInDen(Toast toast, CallbackInfo info) {
        if (SvRaidFxClient.holdsToasts()) {
            SvRaidFxClient.holdToast(toast);
            info.cancel();
        } else if (toast instanceof AdvancementToast && SvRaidFxClient.inDen()) {
            info.cancel();
        }
    }

    @Inject(method = "getToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$heldToast(Class<?> type, Object token, CallbackInfoReturnable<Toast> info) {
        if (!SvRaidFxClient.holdsToasts()) return;
        Toast held = SvRaidFxClient.heldToast(type, token);
        if (held != null) info.setReturnValue(held);
    }
}
