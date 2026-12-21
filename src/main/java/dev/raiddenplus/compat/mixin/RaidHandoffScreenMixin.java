package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No "Loading terrain" screen while the raid hand-off's white covers the switch into or out of a den (SvRaidHandoff.seamless):
 * the screen this would open isn't shown, and the placeholder Minecraft.setLevel opened just before is closed. The level still loads
 * behind the white: ClientPacketListener ticks the load status itself, the screen only shows it.
 */
@Mixin(ClientPacketListener.class)
public abstract class RaidHandoffScreenMixin {
    @WrapOperation(method = "startWaitingForNewLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void raid_den_plus$noLoadingScreen(Minecraft minecraft, Screen screen, Operation<Void> original) {
        if (!SvRaidHandoff.seamless()) {
            original.call(minecraft, screen);
        } else if (minecraft.screen instanceof ReceivingLevelScreen) {
            minecraft.setScreen(null);   // Minecraft.setLevel's placeholder, which would otherwise stay up until its 30 s timeout
        }
    }
}
