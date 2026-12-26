package dev.raiddenplus.compat.mixin;

import com.github.yajatkaul.mega_showdown.client.battle.hud.MovePreviewWidget;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In a raid den battle, moves Mega Showdown's move info panel beside the moves, which sit bottom right there. */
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
