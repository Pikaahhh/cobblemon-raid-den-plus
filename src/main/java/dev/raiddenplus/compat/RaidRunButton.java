package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

public final class RaidRunButton {
    private static final int WIDTH = 90;
    private static final int HEIGHT = 26;
    private static final int[] LEFT_INSETS = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 5};
    private static final int[] RIGHT_INSETS = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static boolean lastForfeit;
    private final ResourceLocation texture;
    private final MutableComponent label;
    private final int x, y;

    public RaidRunButton(boolean forfeit, int x, int y) {
        lastForfeit = forfeit;
        texture = forfeit ? BattleGUI.Companion.getForfeitResource() : BattleGUI.Companion.getRunResource();
        label = Component.translatable(forfeit ? "cobblemon.battle.ui.forfeit" : "cobblemon.battle.ui.run");
        this.x = x;
        this.y = y;
    }

    static RaidRunButton createLikeLast(int x, int y) { return new RaidRunButton(lastForfeit, x, y); }
    private static boolean isBlocked() { return !MegaDuelClient.isActive() && SvRaidCheerClient.hasAllies(); }

    private boolean isHovered(double mouseX, double mouseY) {
        return mouseX >= x && mouseY >= y && mouseX <= x + WIDTH && mouseY <= y + HEIGHT;
    }

    public void render(GuiGraphics context, int mouseX, int mouseY) {
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;
        boolean hovered = isHovered(mouseX, mouseY);
        RenderSystem.enableBlend();
        context.setColor(1f, 1f, 1f, (float) Math.min(1.0, opacity));
        context.blit(texture, x, y, 0, hovered ? HEIGHT : 0, WIDTH, HEIGHT, WIDTH, HEIGHT * 2);
        context.setColor(1f, 1f, 1f, 1f);
        RenderHelperKt.drawScaledText(context, null, label, x + 6, y + 8, 1f, opacity, Integer.MAX_VALUE, 0xFFFFFFFF, false, true, null,
                null);
        if (!isBlocked()) return;
        drawGrey(context, x, y, opacity);
        if (hovered) {
            context.renderTooltip(Minecraft.getInstance().font, Component.translatable("raid_den_plus.sv_raid.no_run"), mouseX, mouseY);
        }
    }

    public boolean click(double mouseX, double mouseY) {
        if (!isHovered(mouseX, mouseY)) return false;
        if (!isBlocked()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
            SvRaidHudClient.giveUp();
        }
        return true;
    }

    public static void drawGrey(GuiGraphics context, int x, int y, double opacity) {
        int colour = (int) Math.round(150 * Math.min(1.0, opacity)) << 24 | 0x202020;
        for (int row = 0; row < HEIGHT; row++) {
            context.fill(x + LEFT_INSETS[row], y + row, x + WIDTH - RIGHT_INSETS[row], y + row + 1, colour);
        }
    }
}
