package dev.raiddenplus.compat.mixin;

import com.github.yajatkaul.mega_showdown.client.battle.hud.MovePreviewWidget;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In a raid den battle, moves Mega Showdown's move info panel (Power, Eff, Effect, Accuracy and the description, shown on hovering a
 * move) beside the moves, which sit bottom right there (SvRaidBattleLayout.preview). The panel places itself at x 22,
 * y height - 158 in realignToScreen, which runs first in each draw; this moves it afterwards.
 */
@Mixin(value = MovePreviewWidget.class, remap = false)
public abstract class RaidMovePreviewMixin {
    @Inject(method = "realignToScreen", at = @At("TAIL"))
    private void raid_den_plus$besideMoves(CallbackInfo info) {
        if (!SvRaidBattleLayout.active()) return;
        int[] at = SvRaidBattleLayout.preview();
        AbstractWidget widget = (AbstractWidget) (Object) this;
        widget.setX(at[0]);
        widget.setY(at[1]);
    }
}
