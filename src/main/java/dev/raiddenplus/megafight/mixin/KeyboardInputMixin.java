package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaFightCamera;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds the movement keys while the trainer rolls. */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void raid_den_plus$rollLock(boolean slow, float slowFactor, CallbackInfo ci) {
        if (!MegaFightCamera.rollLocked()) {
            float walk = MegaFightCamera.walks();
            forwardImpulse *= walk;
            leftImpulse *= walk;
            return;
        }
        forwardImpulse = 0;
        leftImpulse = 0;
        up = false;
        down = false;
        left = false;
        right = false;
        jumping = false;
    }
}
