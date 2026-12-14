package dev.raiddenplus.maxmove.mixin;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGimmickButton;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection;
import dev.raiddenplus.maxmove.MaxPower;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows a Max Move's real power on its move tile. Cobblemon's GimmickTile builds its move template from the Max Move itself, which
 * has Showdown's placeholder power of 10, and Mega Showdown's move preview on hover shows that number. As the tile is made, the
 * template is swapped for a copy with the power the move really has in battle (MaxPower, from the base move's maxMove.basePower).
 * Max Guard and the other gimmicks' tiles are left alone.
 */
@Mixin(value = BattleGimmickButton.GimmickTile.class, remap = false)
public abstract class MaxPowerTileMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$realPower(ShowdownMoveset.Gimmick gimmick, BattleMoveSelection selection, InBattleMove move, float x, float y,
                                            CallbackInfo info) {
        if (gimmick != ShowdownMoveset.Gimmick.DYNAMAX || move.getGimmickMove() == null) return;
        BattleMoveSelection.MoveTile tile = (BattleMoveSelection.MoveTile) (Object) this;
        MoveTemplate t = tile.getMoveTemplate();
        int power = MaxPower.of(move.getId(), t.getName());
        if (power <= 0 || power == (int) Math.round(t.getPower())) return;
        tile.setMoveTemplate(new MoveTemplate(t.getName(), t.getNum(), t.getElementalType(), t.getDamageCategory(), power, t.getTarget(),
                t.getAccuracy(), t.getPp(), t.getPriority(), t.getCritRatio(), t.getEffectChances(), t.getWeight()));
    }
}
