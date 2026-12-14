package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** In a raid den battle, moves Cobblemon's move grid to the right. Only the x handed to the superclass changes; Cobblemon places
 *  every move tile, the gimmick (Tera) tiles, Back and the gimmick and shift buttons from it, and Mega Showdown places its own shift
 *  button from Back's x. mousePrimaryClicked and the draw are left alone: Mega Showdown overwrites mousePrimaryClicked, and an
 *  injection there breaks the class. */
@Mixin(value = BattleMoveSelection.class, remap = false)
public class RaidBattleMovesMixin {
    // matched by owner and name: the descriptor holds MutableComponent, an intermediary name in the shipped jar
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleActionSelection;<init>"),
            index = 2)
    private static int raid_den_plus$movesRight(int x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesX() : x;
    }

    /** Puts Back, and the Tera / Dynamax button Cobblemon places from it, at the screen's right under the moves, the row ending at
     *  the grid's right edge. */
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleBackButton;<init>(FF)V"),
            index = 0)
    private static float raid_den_plus$backRight(float x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesBackX() : x;
    }

    /** Puts the Tera / Dynamax button left of Back, so Back is last at the right. Cobblemon puts the n-th one 0.65 of Back's width
     *  plus 26 n past Back; this puts it that far before Back instead. */
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleGimmickButton$Companion;create(Lcom/cobblemon/mod/common/battles/ShowdownMoveset$Gimmick;Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleMoveSelection;FF)Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleGimmickButton;"),
            index = 2)
    private static float raid_den_plus$gimmickLeft(float x) {
        return SvRaidBattleLayout.active() ? SvRaidBattleLayout.movesGimmickX(x) : x;
    }
}
