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

/**
 * The Cheer sub-menu (SvRaidCheerClient), built like Fight's: the menu's tiles give way to the three cheers in the raid menu's
 * column (SvRaidBattleLayout), with Cobblemon's Back left of the bottom one. A picked cheer is sent and the tiles ignore clicks
 * until the server answers, or for ANSWER_WAIT at most if the answer is lost: a cheer that went through answers the turn
 * (Cobblemon's pass response closes this menu), and a refused one brings the tiles back.
 * <p>
 * The tiles are Cobblemon's option tile (battle_menu_bag.png, its normal and hovered frames) drawn wider so the longest label fits
 * left of the icon: one column of the coloured bar is stretched, and the slanted end and the dark icon end are drawn 1:1. The Bag
 * icon is covered with the icon end's plain dark column, and each cheer's Raid Dens item texture (cheer_attack, cheer_defense,
 * cheer_heal) sits where it was. The column stays right-aligned with the menu's.
 */
public class RaidCheerSelection extends BattleActionSelection {
    private static final String[] LABELS = {"raid_den_plus.sv_raid.cheer_attack", "raid_den_plus.sv_raid.cheer_defence",
            "raid_den_plus.sv_raid.cheer_heal"};
    private static final ResourceLocation[] ICONS = {ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_attack.png"),
            ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_defense.png"), ResourceLocation.parse("cobblemonraiddens:textures/item/cheer_heal.png")};
    /** battle_menu_bag.png (90 x 52, two 26-row frames): the coloured bar's stretched column; the slanted end from STRETCH + 1 to
     *  DARK_FROM; the Bag icon's span (DARK_FROM to DARK_TO) filled with the plain dark column DARK_TO; the yellow edge from DARK_TO. */
    private static final int TEX_W = 90, TEX_H = 52, STRETCH = 30, DARK_FROM = 66, DARK_TO = 85;
    /** The label at Cobblemon's x + 6, y + 8; it ends PAD short of the bar's slant (x 61 on the text rows in the 90-wide tile). */
    private static final int TEXT_X = 6, TEXT_Y = 8, BAR_END = 61, PAD = 5;
    /** The item icon (16 x 16) where the Bag icon was (x 66-83, y 4-19 of the tile). */
    private static final int ICON_X = 67, ICON_Y = 4;
    /** How long the tiles wait for the server's answer to a cheer before taking clicks again, in ms. */
    private static final long ANSWER_WAIT = 3000;
    /** When the last cheer was sent (Util.getMillis), or -1 when no answer is awaited. */
    private static long sentAt = -1;
    private final MutableComponent[] labels = new MutableComponent[LABELS.length];
    private final int tileW, tileX;
    private final BattleBackButton back;

    public RaidCheerSelection(BattleGUI gui, SingleActionRequest request) {
        this(gui, request, width());
    }

    private RaidCheerSelection(BattleGUI gui, SingleActionRequest request, int tileW) {
        super(gui, request, SvRaidBattleLayout.tileX() + SvRaidBattleLayout.TILE_W - tileW, SvRaidBattleLayout.tileY(0, LABELS.length), tileW,
                LABELS.length * (SvRaidBattleLayout.TILE_H + SvRaidBattleLayout.TILE_GAP), Component.translatable("raid_den_plus.sv_raid.cheer"));
        sentAt = -1;
        this.tileW = tileW;
        this.tileX = SvRaidBattleLayout.tileX() + SvRaidBattleLayout.TILE_W - tileW;
        for (int i = 0; i < LABELS.length; i++) labels[i] = Component.translatable(LABELS[i]);
        back = new BattleBackButton(tileX - 4 - SvRaidBattleLayout.BACK_W, SvRaidBattleLayout.menuBackY());
    }

    /** The tiles' width: Cobblemon's 90, or wider by what the longest label needs. */
    private static int width() {
        int longest = 0;
        for (String key : LABELS) longest = Math.max(longest, Minecraft.getInstance().font.width(Component.translatable(key)));
        return SvRaidBattleLayout.TILE_W + Math.max(0, TEXT_X + longest + PAD - BAR_END);
    }

    /** The server answered a cheer (or a question): the tiles take clicks again if this menu is still up. */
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
        if (opacity < 0.1) return;   // as BattleOptionTile
        float alpha = (float) Math.min(1.0, opacity);
        ResourceLocation texture = BattleGUI.Companion.getBagResource();
        int extra = tileW - TEX_W, h = SvRaidBattleLayout.TILE_H;
        for (int i = 0; i < LABELS.length; i++) {
            int x = tileX, y = tileY(i), v = over(i, mouseX, mouseY) ? h : 0;
            RenderSystem.enableBlend();
            context.setColor(1f, 1f, 1f, alpha);
            context.blit(texture, x, y, 0, v, STRETCH, h, TEX_W, TEX_H);
            context.blit(texture, x + STRETCH, y, 1 + extra, h, STRETCH, v, 1, h, TEX_W, TEX_H);
            context.blit(texture, x + STRETCH + 1 + extra, y, STRETCH + 1, v, DARK_FROM - STRETCH - 1, h, TEX_W, TEX_H);
            context.blit(texture, x + extra + DARK_FROM, y, DARK_TO - DARK_FROM, h, DARK_TO, v, 1, h, TEX_W, TEX_H);
            context.blit(texture, x + extra + DARK_TO, y, DARK_TO, v, TEX_W - DARK_TO, h, TEX_W, TEX_H);
            context.blit(ICONS[i], x + extra + ICON_X, y + ICON_Y, 0, 0, 16, 16, 16, 16);
            context.setColor(1f, 1f, 1f, 1f);
            RenderHelperKt.drawScaledText(context, null, labels[i], x + TEXT_X, y + TEXT_Y, 1f, opacity, Integer.MAX_VALUE, 0xFFFFFFFF, false, true,
                    null, null);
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
