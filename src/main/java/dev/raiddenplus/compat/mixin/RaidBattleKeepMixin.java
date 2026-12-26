package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleEndHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleEndPacket;
import dev.raiddenplus.compat.RaidKeptBattle;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A knocked out raider's battle stays on their client when it ends. */
@Mixin(value = BattleEndHandler.class, remap = false)
public abstract class RaidBattleKeepMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleEndPacket;Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keep(BattleEndPacket packet, Minecraft client, CallbackInfo info) {
        if (RaidKeptBattle.ends()) info.cancel();
    }
}
