package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.net.battle.BattleMusicHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMusicPacket;
import dev.raiddenplus.compat.RaidMusicHold;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Raid Dens' own music would take over when the next battle starts
@Mixin(value = BattleMusicHandler.class, remap = false)
public class RaidMusicPacketMixin {
    @Inject(method = {"handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/client/Minecraft;)V",
            "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/class_310;)V"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidTheme(BattleMusicPacket packet, Minecraft client, CallbackInfo info) {
        if (RaidMusicHold.handleMusicPacket(packet.getMusic())) info.cancel();
    }
}
