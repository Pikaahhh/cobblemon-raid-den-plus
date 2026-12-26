package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** In a raid den battle, moves Cobblemon's move grid to the right. */
@Mixin(value = BattleMoveSelection.class, remap = false)
public class RaidBattleMovesMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleActionSelection;<init>"), index = 2)
    private static int raid_den_plus$movesRight(int x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesX() : x;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleBackButton;<init>(FF)V"), index = 0)
    private static float raid_den_plus$backRight(float x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesBackX() : x;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleGimmickButton$Companion;create(Lcom/cobblemon/mod/common/battles/ShowdownMoveset$Gimmick;Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleMoveSelection;FF)Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleGimmickButton;"), index = 2)
    private static float raid_den_plus$gimmickLeft(float x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesGimmickX(x) : x;
    }
}
