package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleEndHandler;
import dev.raiddenplus.compat.RaidKeptBattle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BattleEndHandler.class, remap = false)
public abstract class RaidBattleKeepMixin {
    @Inject(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleEndPacket;Lnet/minecraft/client/Minecraft;)V", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$keepOpen(CallbackInfo info) { if (RaidKeptBattle.keepOpen()) info.cancel(); }
}
