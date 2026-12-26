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

/** The Cheer sub-menu, built like Fight's. */
public class RaidCheerSelection extends BattleActionSelection {
    private static final String[] LABELS = {"raid_den_plus.sv_raid.cheer_attack", "raid_den_plus.sv_raid.cheer_defence",
            "raid_den_plus.sv_raid.cheer_heal"};
    private static final ResourceLocation[] ICONS = {ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_attack.png"),
            ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_defense.png"),
            ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_heal.png")};
    private static final int TEX_W = 90;
    private static final int TEX_H = 52;
    private static final int STRETCH = 30;
    private static final int DARK_FROM = 66;
    private static final int DARK_TO = 85;
    private static final int TEXT_X = 6;
    private static final int TEXT_Y = 8;
    private static final int BAR_END = 61;
    private static final int PAD = 5;
    private static final int ICON_X = 67;
    private static final int ICON_Y = 4;
    private static final long ANSWER_WAIT = 3000;
    private static long sentAt = -1;
    private final MutableComponent[] labels = new MutableComponent[LABELS.length];
    private final int tileW, tileX;
    private final BattleBackButton back;

    public RaidCheerSelection(BattleGUI gui, SingleActionRequest request) {
        this(gui, request, width());
    }

    private RaidCheerSelection(BattleGUI gui, SingleActionRequest request, int tileW) {
        super(gui, request, SvRaidBattleLayout.tileX() + SvRaidBattleLayout.TILE_W - tileW, SvRaidBattleLayout.tileY(0, LABELS.length),
                tileW, LABELS.length * (SvRaidBattleLayout.TILE_H + SvRaidBattleLayout.TILE_GAP),
                Component.translatable("raid_den_plus.sv_raid.cheer"));
        sentAt = -1;
        this.tileW = tileW;
        this.tileX = SvRaidBattleLayout.tileX() + SvRaidBattleLayout.TILE_W - tileW;
        for (int i = 0; i < LABELS.length; i++) {
            labels[i] = Component.translatable(LABELS[i]);
        }
        back = new BattleBackButton(tileX - 4 - SvRaidBattleLayout.BACK_W, SvRaidBattleLayout.menuBackY());
    }

    private static int width() {
        int longest = 0;
        for (String key : LABELS) {
            longest = Math.max(longest, Minecraft.getInstance().font.width(Component.translatable(key)));
        }
        return SvRaidBattleLayout.TILE_W + Math.max(0, TEXT_X + longest + PAD - BAR_END);
    }

    static void answered() {
        sentAt = -1;
    }

    private static boolean waiting() {
        return sentAt >= 0 && Util.getMillis() - sentAt < ANSWER_WAIT;
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
    }

    private int tileY(int i) {
        return SvRaidBattleLayout.tileY(i, LABELS.length);
    }

    private boolean over(int i, double mouseX, double mouseY) {
        int y = tileY(i);
        return mouseX >= tileX && mouseX < tileX + tileW && mouseY >= y && mouseY < y + SvRaidBattleLayout.TILE_H;
    }

    @Override
    protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
        back.render(context, mouseX, mouseY, delta);
        double opacity = CobblemonClient.INSTANCE.getBattleOverlay().getOpacityRatio();
        if (opacity < 0.1) return;
        float alpha = (float) Math.min(1.0, opacity);
        ResourceLocation texture = BattleGUI.Companion.getBagResource();
        int extra = tileW - TEX_W;
        int h = SvRaidBattleLayout.TILE_H;
        for (int i = 0; i < LABELS.length; i++) {
            int x = tileX;
            int y = tileY(i);
            int v = over(i, mouseX, mouseY) ? h : 0;
            RenderSystem.enableBlend();
            context.setColor(1f, 1f, 1f, alpha);
            context.blit(texture, x, y, 0, v, STRETCH, h, TEX_W, TEX_H);
            context.blit(texture, x + STRETCH, y, 1 + extra, h, STRETCH, v, 1, h, TEX_W, TEX_H);
            context.blit(texture, x + STRETCH + 1 + extra, y, STRETCH + 1, v, DARK_FROM - STRETCH - 1, h, TEX_W, TEX_H);
            context.blit(texture, x + extra + DARK_FROM, y, DARK_TO - DARK_FROM, h, DARK_TO, v, 1, h, TEX_W, TEX_H);
            context.blit(texture, x + extra + DARK_TO, y, DARK_TO, v, TEX_W - DARK_TO, h, TEX_W, TEX_H);
            context.blit(ICONS[i], x + extra + ICON_X, y + ICON_Y, 0, 0, 16, 16, 16, 16);
            context.setColor(1f, 1f, 1f, 1f);
            RenderHelperKt.drawScaledText(context, null, labels[i], x + TEXT_X, y + TEXT_Y, 1f, opacity, Integer.MAX_VALUE, 0xFFFFFFFF,
                    false, true, null, null);
        }
    }

    @Override
    public boolean mousePrimaryClicked(double mouseX, double mouseY) {
        if (!waiting() && back.isHovered(mouseX, mouseY)) {
            click();
            getBattleGUI().changeActionSelection(null);
            return true;
        }
        for (int i = 0; i < LABELS.length; i++) {
            if (!over(i, mouseX, mouseY)) continue;
            if (!waiting()) {
                sentAt = Util.getMillis();
                click();
                SvRaidCheerClient.use(i);
            }
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
