package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * No "Loading terrain" screen while the raid hand-off's white covers the switch into or out of a den (SvRaidHandoff.seamless):
 * the screen this would open isn't shown, and the placeholder Minecraft.setLevel opened just before is closed. The level still loads
 * behind the white: ClientPacketListener ticks the load status itself, the screen only shows it.
 */
@Mixin(ClientPacketListener.class)
public abstract class RaidHandoffScreenMixin {
    // the overload that opens the screen; the three-argument one only passes on to it
    @Redirect(method = "startWaitingForNewLevel(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/gui/screens/ReceivingLevelScreen$Reason;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/resources/ResourceKey;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void raid_den_plus$noLoadingScreen(Minecraft minecraft, Screen screen) {
        if (!SvRaidHandoff.seamless()) {
            minecraft.setScreen(screen);
        } else if (minecraft.screen instanceof ReceivingLevelScreen) {
            minecraft.setScreen(null);   // Minecraft.setLevel's placeholder, which would otherwise stay up until its 30 s timeout
        }
    }
}
