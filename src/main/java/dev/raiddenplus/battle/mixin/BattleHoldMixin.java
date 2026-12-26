package dev.raiddenplus.battle.mixin;

import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.battle.RaidMusic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps the battle's menu shut until the theme reaches its battle start. */
@Mixin(BattleGUI.class)
public class BattleHoldMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/battle/ClientBattle;getMustChoose()Z", remap = false))
    private boolean raid_den_plus$hold(ClientBattle battle, Operation<Boolean> original) {
        return RaidMusic.choice(original.call(battle));
    }
}
