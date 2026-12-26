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

/** No "Loading terrain" screen while the raid hand-off's white covers the switch into or out of a den. */
@Mixin(ClientPacketListener.class)
public abstract class RaidHandoffScreenMixin {
    @WrapOperation(method = "startWaitingForNewLevel(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/gui/screens/ReceivingLevelScreen$Reason;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/resources/ResourceKey;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void raid_den_plus$noLoadingScreen(Minecraft minecraft, Screen screen, Operation<Void> original) {
        if (!SvRaidHandoff.seamless()) {
            original.call(minecraft, screen);
        } else if (minecraft.screen instanceof ReceivingLevelScreen) {
            minecraft.setScreen(null);
        }
    }
}
