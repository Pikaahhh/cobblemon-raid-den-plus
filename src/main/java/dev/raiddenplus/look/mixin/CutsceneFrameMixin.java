package dev.raiddenplus.look.mixin;

import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class CutsceneFrameMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void raid_den_plus$frameStart(DeltaTracker delta, boolean renderLevel, CallbackInfo info) {
        CutsceneHud.onFrameStart();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void raid_den_plus$frameEnd(DeltaTracker delta, boolean renderLevel, CallbackInfo info) {
        CutsceneHud.onFrameEnd();
    }
}
