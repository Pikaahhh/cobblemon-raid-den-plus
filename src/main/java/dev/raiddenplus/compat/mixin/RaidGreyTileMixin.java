package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.compat.RaidRunButton;
import dev.raiddenplus.compat.SvRaidCheerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BattleOptionTile.class, remap = false)
public abstract class RaidGreyTileMixin {
    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$drawGreyed(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        BattleOptionTile tile = (BattleOptionTile) (Object) this;
        String reason = SvRaidCheerClient.getGreyedReason(tile);
        if (reason == null) return;
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;
        RaidRunButton.drawGrey(graphics, tile.getX(), tile.getY(), opacity);
        if (tile.isHovered(mouseX, mouseY)) {
            graphics.renderTooltip(Minecraft.getInstance().font, Component.translatable(reason), mouseX, mouseY);
        }
    }

    @Inject(method = "mousePrimaryClicked", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noClick(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> info) {
        BattleOptionTile tile = (BattleOptionTile) (Object) this;
        if (tile.isHovered(mouseX, mouseY) && SvRaidCheerClient.getGreyedReason(tile) != null) info.setReturnValue(true);
    }
}
