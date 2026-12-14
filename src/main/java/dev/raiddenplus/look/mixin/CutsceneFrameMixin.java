package dev.raiddenplus.look.mixin;

import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the HUD for the whole frame during a cutscene, the way F1 does. CutsceneHud.frameStart and frameEnd set Options.hideGui while
 *  the frame is drawn and put F1's own value back after it. */
@Mixin(GameRenderer.class)
public abstract class CutsceneFrameMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void raid_den_plus$frameStart(DeltaTracker delta, boolean renderLevel, CallbackInfo info) {
        CutsceneHud.frameStart();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void raid_den_plus$frameEnd(DeltaTracker delta, boolean renderLevel, CallbackInfo info) {
        CutsceneHud.frameEnd();
    }
}
