package dev.raiddenplus.look.mixin;

import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops mouse turning during a forced animation (CutsceneHud.locksLook: the raid's opening and win, its cameras, transitions) and under
 *  the raid battle camera (SvRaidIntroClient.battleCamOn). */
@Mixin(MouseHandler.class)
public abstract class LookLockMixin {
    @Shadow
    private double accumulatedDX;
    @Shadow
    private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void raid_den_plus$lockLook(double movementTime, CallbackInfo info) {
        if (!SvRaidIntroClient.battleCamOn() && !CutsceneHud.locksLook()) return;
        accumulatedDX = 0;
        accumulatedDY = 0;
    }
}
