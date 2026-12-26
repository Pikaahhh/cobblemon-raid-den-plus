package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Moves Battle Extras' turn counter to the left of the boss's bar. */
@Pseudo
@Mixin(targets = "name.modid.client.TurnCounterRenderer", remap = false)
public class ExtrasTurnCounterMixin {
    @WrapMethod(method = "setTurn", require = 0)
    private static void raid_den_plus$goesOn(int turn, Operation<Void> original) {
        original.call(BattleExtrasLayout.turn(turn));
    }

    @WrapMethod(method = "render", require = 0)
    private static void raid_den_plus$besideBar(GuiGraphics graphics, Operation<Void> original) {
        if (!BattleExtrasLayout.boss()) {
            original.call(graphics);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(BattleExtrasLayout.turnDx(), BattleExtrasLayout.turnDy(), 0f);
        try {
            original.call(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
