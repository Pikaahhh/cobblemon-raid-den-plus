package dev.raiddenplus.look.mixin;

import com.cobblemon.mod.common.client.gui.PartyOverlay;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PartyOverlay.class)
public abstract class CutscenePartyMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noParty(GuiGraphics graphics, DeltaTracker delta, CallbackInfo info) {
        if (CutsceneHud.isHidden() || SvRaidHudClient.isBetweenBattles()) info.cancel();
    }
}
