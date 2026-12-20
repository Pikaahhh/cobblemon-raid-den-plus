package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.net.messages.server.battle.BattleSelectActionsPacket;
import com.cobblemon.mod.common.net.serverhandling.battle.BattleSelectActionsHandler;
import dev.raiddenplus.compat.RaidTurns;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Logs each pick a raider sends, and why if it is refused (RaidTurns.received, answered). Cobblemon silently drops a pick
 * when its battle has gone or isn't asking.
 */
@Mixin(value = BattleSelectActionsHandler.class, remap = false)
public abstract class RaidPickReceivedMixin {
    // the full descriptor leaves out the bridge method
    private static final String HANDLE = "handle(Lcom/cobblemon/mod/common/net/messages/server/battle/BattleSelectActionsPacket;Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerPlayer;)V";

    @Inject(method = HANDLE, at = @At("HEAD"))
    private void raid_den_plus$received(BattleSelectActionsPacket packet, MinecraftServer server, ServerPlayer player, CallbackInfo info) {
        RaidTurns.received(player, packet.getBattleId(), packet.getShowdownActionResponses());
    }

    @Inject(method = HANDLE, at = @At("RETURN"))
    private void raid_den_plus$answered(BattleSelectActionsPacket packet, MinecraftServer server, ServerPlayer player, CallbackInfo info) {
        RaidTurns.answered(player, packet.getBattleId());
    }
}
