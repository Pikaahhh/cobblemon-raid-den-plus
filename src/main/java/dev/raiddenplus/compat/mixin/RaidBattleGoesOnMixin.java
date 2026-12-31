package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.net.battle.BattleInitializeHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.RaidKeptBattle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BattleInitializeHandler.class, remap = false)
public abstract class RaidBattleGoesOnMixin {
    @WrapOperation(method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleInitializePacket;Lnet/minecraft/client/Minecraft;)V", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/CobblemonClient;setBattle(Lcom/cobblemon/mod/common/client/battle/ClientBattle;)V"))
    private void raid_den_plus$continueBattle(CobblemonClient client, ClientBattle battle, Operation<Void> original) {
        if (battle != null) RaidKeptBattle.continueIn(battle);
        original.call(client, battle);
    }
}
