package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides CatchRate Display's HUD tile (CatchRateHudRenderer.render) in our raid dens and during the raid hand-off and intro,
 *  where it sat over the boss. Does nothing without the mod. */
@Pseudo
@Mixin(targets = "com.catchrate.client.CatchRateHudRenderer", remap = false)
public abstract class RaidCatchRateMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void raid_den_plus$noTileInDen(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (SvRaidDensClient.type() != null || SvRaidHandoff.hidesRaidUi()) info.cancel();
    }
}
