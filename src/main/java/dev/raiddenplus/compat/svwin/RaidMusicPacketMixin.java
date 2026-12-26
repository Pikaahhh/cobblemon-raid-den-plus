package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.client.net.battle.BattleMusicHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMusicPacket;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops Raid Dens' tier music from taking over in the dens: a raid's next battle keeps the raid theme playing, or starts it again if it
 * stopped. */
@Mixin(value = BattleMusicHandler.class, remap = false)
public class RaidMusicPacketMixin {
    @Inject(method = {"handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/client/Minecraft;)V",
            "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/class_310;)V"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$raidTheme(BattleMusicPacket packet, Minecraft client, CallbackInfo info) {
        if (SvRaidFxClient.raidMusicPacket(packet.getMusic())) info.cancel();
    }
}
