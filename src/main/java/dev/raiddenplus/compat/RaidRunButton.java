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

/** The raid battle menu's Run: gives the raid up and sends the player home, greyed with a reason while another real player is in it. */
public final class RaidRunButton {
    private static final int W = 90;
    private static final int H = 26;
    private static final int TEXT_X = 6;
    private static final int TEXT_Y = 8;
    private static final int[] SHAPE_LEFT = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 5};
    private static final int[] SHAPE_RIGHT = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static final Component BLOCKED = Component.translatable("raid_den_plus.sv_raid.no_run");
    private final ResourceLocation texture;
    private final MutableComponent label;
    private final int x, y;
    private static boolean lastForfeit;

    public RaidRunButton(boolean forfeit, int x, int y) {
        lastForfeit = forfeit;
        texture = forfeit ? BattleGUI.Companion.getForfeitResource() : BattleGUI.Companion.getRunResource();
        label = Component.translatable(forfeit ? "cobblemon.battle.ui.forfeit" : "cobblemon.battle.ui.run");
        this.x = x;
        this.y = y;
    }

    static RaidRunButton again(int x, int y) {
        return new RaidRunButton(lastForfeit, x, y);
    }

    private static boolean blocked() {
        return !MegaDuelClient.on() && SvRaidCheerClient.othersHere();
    }

    private boolean over(double mouseX, double mouseY) {
        return mouseX >= x && mouseY >= y && mouseX <= x + W && mouseY <= y + H;
    }

    public void render(GuiGraphics context, int mouseX, int mouseY) {
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;
        boolean over = over(mouseX, mouseY);
        RenderSystem.enableBlend();
        context.setColor(1f, 1f, 1f, (float) Math.min(1.0, opacity));
        context.blit(texture, x, y, 0, over ? H : 0, W, H, W, H * 2);
        context.setColor(1f, 1f, 1f, 1f);
        RenderHelperKt.drawScaledText(context, null, label, x + TEXT_X, y + TEXT_Y, 1f, opacity, Integer.MAX_VALUE, 0xFFFFFFFF, false, true,
                null, null);
        if (!blocked()) return;
        grey(context, x, y, opacity);
        if (over) context.renderTooltip(Minecraft.getInstance().font, BLOCKED, mouseX, mouseY);
    }

    public boolean click(double mouseX, double mouseY) {
        if (!over(mouseX, mouseY)) return false;
        if (!blocked()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
            SvRaidHudClient.giveUp();
        }
        return true;
    }

    public static void grey(GuiGraphics context, int x, int y, double opacity) {
        int shade = ((int) Math.round(150 * Math.min(1.0, opacity)) << 24) | 0x202020;
        for (int row = 0; row < H; row++) {
            context.fill(x + SHAPE_LEFT[row], y + row, x + W - SHAPE_RIGHT[row], y + row + 1, shade);
        }
    }
}
