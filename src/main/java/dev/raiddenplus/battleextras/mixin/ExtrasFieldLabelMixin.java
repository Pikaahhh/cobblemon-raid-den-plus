package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Moves Battle Extras' weather, terrain and field labels under the boss's bar and the timer. */
@Pseudo
@Mixin(targets = "name.modid.client.WeatherTerrainRenderer", remap = false)
public class ExtrasFieldLabelMixin {
    @WrapMethod(method = "render", require = 0)
    private static void raid_den_plus$underBar(GuiGraphics graphics, Operation<Void> original) {
        if (!BattleExtrasLayout.boss()) {
            original.call(graphics);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0f, BattleExtrasLayout.fieldDy(), 0f);
        try {
            original.call(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }
}
