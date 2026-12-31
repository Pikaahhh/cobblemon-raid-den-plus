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

@Mixin(value = BattleGimmickButton.GimmickTile.class, remap = false)
public abstract class MaxPowerTileMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$realPower(ShowdownMoveset.Gimmick gimmick, BattleMoveSelection selection, InBattleMove move, float x,
            float y, CallbackInfo info) {
        if (gimmick != ShowdownMoveset.Gimmick.DYNAMAX || move.getGimmickMove() == null) return;
        BattleMoveSelection.MoveTile tile = (BattleMoveSelection.MoveTile) (Object) this;
        MoveTemplate template = tile.getMoveTemplate();
        int power = MaxPower.getMaxPower(move.getId(), template.getName());
        if (power <= 0 || power == (int) Math.round(template.getPower())) return;
        tile.setMoveTemplate(new MoveTemplate(template.getName(), template.getNum(), template.getElementalType(),
                template.getDamageCategory(), power, template.getTarget(), template.getAccuracy(), template.getPp(), template.getPriority(),
                template.getCritRatio(), template.getEffectChances(), template.getWeight()));
    }
}
