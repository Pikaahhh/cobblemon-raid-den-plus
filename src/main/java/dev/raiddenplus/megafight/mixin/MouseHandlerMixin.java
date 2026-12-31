package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"), require = 0)
    private void raid_den_plus$beforeLook(CallbackInfo info) { MegaFightCamera.beforeMouse(); }

    @Inject(method = "handleAccumulatedMovement", at = @At("TAIL"), require = 0)
    private void raid_den_plus$lockOn(CallbackInfo info) { MegaFightCamera.afterMouse(); }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$partyRow(long window, double x, double y, CallbackInfo info) {
        if (window != minecraft.getWindow().getWindow() || minecraft.screen != null || minecraft.player == null) return;
        if (MegaFightCamera.scroll(y)) info.cancel();
    }
}
