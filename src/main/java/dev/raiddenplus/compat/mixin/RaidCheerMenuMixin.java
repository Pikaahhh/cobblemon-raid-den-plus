package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import dev.raiddenplus.compat.RaidMaxCheerClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A knocked out Max raider's Cheer and Run on the battle screen. */
@Mixin(value = BattleGUI.class, remap = false)
public abstract class RaidCheerMenuMixin {
    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$cheerMenu(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        RaidMaxCheerClient.render((BattleGUI) (Object) this, context, mouseX, mouseY, delta);
    }

    @Inject(method = {"mouseClicked", "method_25402"}, at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$cheerClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> info) {
        if (button == 0 && RaidMaxCheerClient.click((BattleGUI) (Object) this, mouseX, mouseY)) info.setReturnValue(true);
    }
}
