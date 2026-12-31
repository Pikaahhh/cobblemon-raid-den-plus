package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.gui.components.toasts.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ToastComponent.class)
public abstract class RaidHandoffToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noToastInHandoff(Toast toast, CallbackInfo info) {
        if (toast instanceof AdvancementToast && SvRaidHandoff.shouldHideRaidUi()) info.cancel();
    }
}
