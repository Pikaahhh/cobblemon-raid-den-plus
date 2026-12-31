package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleMusicHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMusicPacket;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleMusicHandler.class, remap = false)
public class BattleMusicKeepMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keepMusic(BattleMusicPacket packet, Minecraft client, CallbackInfo info) {
        if (RaidMusic.shouldKeep(packet.getMusic()) || SvRaidIntroClient.shouldKeepTheme()) info.cancel();
    }
}
