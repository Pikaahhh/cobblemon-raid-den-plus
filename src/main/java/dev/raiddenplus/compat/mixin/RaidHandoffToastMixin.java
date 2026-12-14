package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds back advancement toasts during the raid hand-off and intro, before the client knows it is in one of our dens; the
 *  advancement itself is still granted. compat.svwin.RaidFxToastMixin covers the rest of the time in a den. */
@Mixin(ToastComponent.class)
public abstract class RaidHandoffToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noToastInHandoff(Toast toast, CallbackInfo info) {
        if (toast instanceof AdvancementToast && SvRaidHandoff.hidesRaidUi()) info.cancel();
    }
}
