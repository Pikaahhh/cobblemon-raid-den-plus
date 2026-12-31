package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleActionSelection;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleBackButton;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import static dev.raiddenplus.compat.SvRaidBattleLayout.*;

public class RaidCheerSelection extends BattleActionSelection {
    private record Cheer(MutableComponent label, ResourceLocation icon) {
        Cheer(String label, String icon) {
            this(Component.translatable(label), ResourceLocation.parse(icon));
        }
    }

    private static final Cheer[] CHEERS = {
            new Cheer("raid_den_plus.sv_raid.cheer_attack", "cobblemonraiddens:textures/item/cheer_attack.png"),
            new Cheer("raid_den_plus.sv_raid.cheer_defence", "cobblemonraiddens:textures/item/cheer_defense.png"),
            new Cheer("raid_den_plus.sv_raid.cheer_heal", "cobblemonraiddens:textures/item/cheer_heal.png")};
    private static final int TEXTURE_WIDTH = 90;
    private static final int TEXTURE_HEIGHT = 52;
    private static final int STRETCHED_COLUMN = 30;
    private static final int DARK_START = 66;
    private static final int DARK_END = 85;
    private static final int TEXT_X = 6;
    private static final int TEXT_END = 61;
    private static long sentAt = -1;
    private final BattleBackButton backButton;

    public RaidCheerSelection(BattleGUI gui, SingleActionRequest request) {
        this(gui, request, getTileWidth());
    }

    private RaidCheerSelection(BattleGUI gui, SingleActionRequest request, int width) {
        super(gui, request, getTileX() + TILE_WIDTH - width, getTileY(0, CHEERS.length), width, CHEERS.length * (TILE_HEIGHT + TILE_GAP),
                Component.translatable("raid_den_plus.sv_raid.cheer"));
        sentAt = -1;
        backButton = new BattleBackButton(getX() - 4 - BACK_WIDTH, getMenuBackY());
    }

    private static int getTileWidth() {
        int longest = 0;
        for (Cheer cheer : CHEERS) longest = Math.max(longest, Minecraft.getInstance().font.width(cheer.label));
        return TILE_WIDTH + Math.max(0, TEXT_X + longest + 5 - TEXT_END);
    }

    static void stopWaiting() { sentAt = -1; }
    private static boolean isWaiting() { return sentAt >= 0 && Util.getMillis() - sentAt < 3000; }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
    }

    private boolean isOverTile(int index, double mouseX, double mouseY) {
        int y = getTileY(index, CHEERS.length);
        return mouseX >= getX() && mouseX < getX() + width && mouseY >= y && mouseY < y + TILE_HEIGHT;
    }

    @Override
    protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
        backButton.render(context, mouseX, mouseY, delta);
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;

        ResourceLocation texture = BattleGUI.Companion.getBagResource();
        int x = getX();
        int extraWidth = width - TEXTURE_WIDTH;
        for (int i = 0; i < CHEERS.length; i++) {
            int y = getTileY(i, CHEERS.length);
            int v = isOverTile(i, mouseX, mouseY) ? TILE_HEIGHT : 0;
            RenderSystem.enableBlend();
            context.setColor(1f, 1f, 1f, (float) Math.min(1.0, opacity));
            context.blit(texture, x, y, 0, v, STRETCHED_COLUMN, TILE_HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            context.blit(texture, x + STRETCHED_COLUMN, y, 1 + extraWidth, TILE_HEIGHT, STRETCHED_COLUMN, v, 1, TILE_HEIGHT, TEXTURE_WIDTH,
                    TEXTURE_HEIGHT);
            context.blit(texture, x + STRETCHED_COLUMN + 1 + extraWidth, y, STRETCHED_COLUMN + 1, v, DARK_START - STRETCHED_COLUMN - 1,
                    TILE_HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            context.blit(texture, x + extraWidth + DARK_START, y, DARK_END - DARK_START, TILE_HEIGHT, DARK_END, v, 1, TILE_HEIGHT,
                    TEXTURE_WIDTH, TEXTURE_HEIGHT);
            context.blit(texture, x + extraWidth + DARK_END, y, DARK_END, v, TEXTURE_WIDTH - DARK_END, TILE_HEIGHT, TEXTURE_WIDTH,
                    TEXTURE_HEIGHT);
            context.blit(CHEERS[i].icon, x + extraWidth + 67, y + 4, 0, 0, 16, 16, 16, 16);
            context.setColor(1f, 1f, 1f, 1f);
            RenderHelperKt.drawScaledText(context, null, CHEERS[i].label, x + TEXT_X, y + 8, 1f, opacity, Integer.MAX_VALUE, 0xFFFFFFFF,
                    false, true, null, null);
        }
    }

    @Override
    public boolean mousePrimaryClicked(double mouseX, double mouseY) {
        if (!isWaiting() && backButton.isHovered(mouseX, mouseY)) {
            playClickSound();
            getBattleGUI().changeActionSelection(null);
            return true;
        }
        for (int i = 0; i < CHEERS.length; i++) {
            if (!isOverTile(i, mouseX, mouseY)) continue;
            if (!isWaiting()) {
                sentAt = Util.getMillis();
                playClickSound();
                SvRaidCheerClient.sendCheer(i);
            }
            return true;
        }
        return false;
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
}
