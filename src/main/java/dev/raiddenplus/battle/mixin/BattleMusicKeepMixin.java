package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleMusicHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMusicPacket;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.battle.RaidMusic;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops the battle music packet restarting a theme that is already playing (RaidMusic.keeps, SvRaidIntroClient.keepsTheme), so the
 *  raid intro's theme carries on into the battle. */
@Mixin(value = BattleMusicHandler.class, remap = false)
public class BattleMusicKeepMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMusicPacket;Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keep(BattleMusicPacket packet, Minecraft client, CallbackInfo info) {
        if (RaidMusic.keeps(packet.getMusic()) || SvRaidIntroClient.keepsTheme()) info.cancel();
    }
}
