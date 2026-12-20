package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.gui.PartyOverlay;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides Cobblemon's party overlay during the raid's scenes. Cobblemon draws it from its own hook rather than as a HUD layer, so its
 * render is cancelled here.
 */
@Mixin(value = PartyOverlay.class, remap = false)
public abstract class RaidFxPartyMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidFxNoParty(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (SvRaidFxClient.hidesHud()) info.cancel();
    }
}
