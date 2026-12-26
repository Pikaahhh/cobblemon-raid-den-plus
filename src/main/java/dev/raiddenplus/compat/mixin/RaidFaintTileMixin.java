package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleFaintHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleFaintPacket;
import dev.raiddenplus.compat.RaidKeptBattle;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A raider's own tile stays where it is, at 0 HP, when their Pokémon is knocked out. */
@Mixin(value = BattleFaintHandler.class, remap = false)
public abstract class RaidFaintTileMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleFaintPacket;Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$stays(BattleFaintPacket packet, Minecraft client, CallbackInfo info) {
        if (RaidKeptBattle.fainted(packet.getPnx())) info.cancel();
    }
}
