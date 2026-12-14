package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.client.gui.screens.RaidOverlay;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Stops Raid Dens' raid box (its title, Leave button and battle log) drawing or taking clicks during a raid battle in our dens,
 *  where only our boss bar and timer show (compat.SvRaidHudClient.hidesRaidBox). */
@Mixin(value = RaidOverlay.class, remap = false)
public abstract class RaidOverlayMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svHide(GuiGraphics graphics, int maxX, int maxY, float partial, CallbackInfo info) {
        if (SvRaidHudClient.hidesRaidBox()) info.cancel();
    }

    @Inject(method = "getButtons", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$svNoButtons(CallbackInfoReturnable<List<?>> info) {
        if (SvRaidHudClient.hidesRaidBox()) info.setReturnValue(List.of());
    }
}
