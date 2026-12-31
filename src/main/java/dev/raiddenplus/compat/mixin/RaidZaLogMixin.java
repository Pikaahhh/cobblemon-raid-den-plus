package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleMessageHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMessagePacket;
import dev.raiddenplus.compat.RaidZaLogClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Has to run before Cobblemon splits up the messages and before other mods' logs take them
@Mixin(value = BattleMessageHandler.class, remap = false, priority = 500)
public class RaidZaLogMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMessagePacket;Lnet/minecraft/client/Minecraft;)V",
            at = @At("HEAD"), remap = true)
    private void raid_den_plus$zaLog(BattleMessagePacket packet, Minecraft client, CallbackInfo info) {
        RaidZaLogClient.addMessages(packet.getMessages());
    }
}
