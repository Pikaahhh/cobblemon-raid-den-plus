package dev.raiddenplus.battleextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "name.modid.client.WeatherTerrainRenderer", remap = false)
public class ExtrasFieldLabelMixin {
    @WrapMethod(method = "render", require = 0)
    private static void raid_den_plus$underBar(GuiGraphics graphics, Operation<Void> original) {
        BattleExtrasLayout.drawMoved(graphics, 0, BattleExtrasLayout.getFieldLabelDy(), original);
    }
}
