package dev.raiddenplus.look.mixin;

import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Holds toasts back until a cutscene is over. */
@Mixin(ToastComponent.class)
public abstract class CutsceneToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$holdToast(Toast toast, CallbackInfo info) {
        if (!CutsceneHud.holding()) return;
        CutsceneHud.hold(toast);
        info.cancel();
    }

    @Inject(method = "getToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$heldToast(Class<?> type, Object token, CallbackInfoReturnable<Toast> info) {
        if (!CutsceneHud.holding()) return;
        Toast held = CutsceneHud.held(type, token);
        if (held != null) info.setReturnValue(held);
    }
}
