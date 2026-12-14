package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.compat.SvRaidCheerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The raid battle menu's unavailable tiles (SvRaidCheerClient.greyedReason: Run while others are in the raid, Cheer once it's spent):
 * drawn greyed in the tile's own shape, with the reason as a tooltip, and a click on them does nothing.
 */
@Mixin(value = BattleOptionTile.class, remap = false)
public abstract class RaidGreyTileMixin {
    /** BattleOptionTile.OPTION_WIDTH and OPTION_HEIGHT. */
    private static final int W = 90, H = 26;
    /** Transparent pixels at each row's left and right end of Cobblemon's battle menu tiles. */
    private static final int[] SHAPE_LEFT = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 5};
    private static final int[] SHAPE_RIGHT = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};

    @Inject(method = {"render", "method_25394"}, at = @At("TAIL"))
    private void raid_den_plus$greyed(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        BattleOptionTile tile = (BattleOptionTile) (Object) this;
        String reason = SvRaidCheerClient.greyedReason(tile);
        if (reason == null) return;
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;
        int x = tile.getX(), y = tile.getY();
        int shade = ((int) Math.round(150 * Math.min(1.0, opacity)) << 24) | 0x202020;
        for (int row = 0; row < H; row++) graphics.fill(x + SHAPE_LEFT[row], y + row, x + W - SHAPE_RIGHT[row], y + row + 1, shade);
        if (tile.isHovered(mouseX, mouseY)) graphics.renderTooltip(Minecraft.getInstance().font, Component.translatable(reason), mouseX, mouseY);
    }

    @Inject(method = "mousePrimaryClicked", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noClick(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> info) {
        BattleOptionTile tile = (BattleOptionTile) (Object) this;
        if (tile.isHovered(mouseX, mouseY) && SvRaidCheerClient.greyedReason(tile) != null) info.setReturnValue(true);
    }
}
