package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.Minecraft;

/** Cobblemon's battle screen rearranged after Scarlet and Violet's raid battle layout, in this mod's raid dens only
 * (SvRaidDensClient.type). */
public final class SvRaidBattleLayout {
    public static final int MARGIN_R = 12;
    public static final int MARGIN_B = 14;
    public static final int OWN_BOTTOM = MARGIN_B;
    public static final int TILE_W = 90;
    public static final int TILE_H = 26;
    public static final int TILE_GAP = 3;
    public static final int MOVES_W = 2 * 92 + 13;
    public static final int MOVES_TOP = 84;
    public static final int BACK_W = 29;
    public static final int BACK_H = 17;
    public static final int OWN_H = 40;
    public static final int OWN_Y = 10;
    public static final int LOG_W = 169;

    private SvRaidBattleLayout() {
    }

    public static boolean active() {
        return (SvRaidDensClient.type() != null || MegaDuelClient.on()) && CobblemonClient.INSTANCE.getBattle() != null;
    }

    private static int width() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    private static int height() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    public static int tileX() {
        return width() - MARGIN_R - TILE_W;
    }

    public static int tileY(int i, int n) {
        return height() - MARGIN_B - (n - i) * TILE_H - (n - 1 - i) * TILE_GAP;
    }

    public static float menuBackX() {
        return tileX() - 4 - BACK_W;
    }

    public static float menuBackY() {
        return height() - MARGIN_B - BACK_H;
    }

    public static float movesBackX() {
        return movesX() + MOVES_W - BACK_W;
    }

    public static float movesGimmickX(float x) {
        float n = x - movesBackX() - BattleBackButtonRow.GIMMICK_FROM;
        return movesBackX() - (BattleBackButtonRow.GIMMICK_FROM - BACK_W) - BattleBackButtonRow.GIMMICK_W - n;
    }

    static final class BattleBackButtonRow {
        static final float GIMMICK_FROM = 58 * 0.65f;
        static final float GIMMICK_W = 18;
    }

    public static int movesX() {
        return width() - MARGIN_R - MOVES_W;
    }

    public static int ownTop() {
        return height() - OWN_BOTTOM - OWN_H;
    }

    public static float ownDy() {
        return ownTop() - OWN_Y;
    }

    public static final int PREVIEW_W = 193;
    public static final int PREVIEW_H = 68;
    public static final int PREVIEW_GAP = 2;

    public static int[] preview() {
        int x = width() - MARGIN_R - PREVIEW_W;
        int y = height() - MOVES_TOP - PREVIEW_GAP - PREVIEW_H;
        if (y < PREVIEW_GAP) {
            x = movesX() - PREVIEW_GAP - PREVIEW_W;
            y = height() - MARGIN_B - PREVIEW_H;
        }
        return new int[]{Math.max(2, x), Math.max(2, y)};
    }

    public static int logX() {
        return (width() - LOG_W) / 2;
    }

    public static boolean logOverMoves() {
        return logX() + LOG_W + 4 > movesX();
    }
}
