package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "name.modid.client.TurnCounterRenderer", remap = false)
public class ExtrasTurnCounterMixin {
    @WrapMethod(method = "setTurn", require = 0)
    private static void raid_den_plus$countTurn(int turn, Operation<Void> original) {
        original.call(BattleExtrasLayout.countTurn(turn));
    }

    @WrapMethod(method = "render", require = 0)
    private static void raid_den_plus$besideBar(GuiGraphics graphics, Operation<Void> original) {
        BattleExtrasLayout.drawMoved(graphics, BattleExtrasLayout.getTurnCounterDx(), BattleExtrasLayout.BAR_TOP, original);
    }
}
