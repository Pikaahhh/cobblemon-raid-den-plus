package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Has the mouse wheel pick a party Pokémon in a Mega fight. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"), require = 0)
    private void raid_den_plus$beforeLook(CallbackInfo ci) {
        MegaFightCamera.beforeMouse();
    }

    @Inject(method = "handleAccumulatedMovement", at = @At("TAIL"), require = 0)
    private void raid_den_plus$lockOn(CallbackInfo ci) {
        MegaFightCamera.afterMouse();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true, require = 0)
    private void raid_den_plus$partyRow(long window, double x, double y, CallbackInfo ci) {
        if (window != minecraft.getWindow().getWindow() || minecraft.screen != null || minecraft.player == null) return;
        if (MegaFightCamera.scroll(y)) ci.cancel();
    }
}
