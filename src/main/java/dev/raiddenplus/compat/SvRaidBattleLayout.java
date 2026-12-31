package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.Minecraft;

public final class SvRaidBattleLayout {
    public static final int RIGHT_MARGIN = 12;
    public static final int BOTTOM_MARGIN = 14;

    public static final int TILE_WIDTH = 90;
    public static final int TILE_HEIGHT = 26;
    public static final int TILE_GAP = 3;

    public static final int BACK_WIDTH = 29;
    public static final int BACK_HEIGHT = 17;
    public static final int MOVES_WIDTH = 2 * 92 + 13;
    public static final int MOVES_TOP = 84;
    public static final int OWN_TILE_HEIGHT = 40;
    public static final int OWN_TILE_DEFAULT_Y = 10;
    public static final int LOG_WIDTH = 169;

    public static final int PREVIEW_WIDTH = 193;
    public static final int PREVIEW_HEIGHT = 68;
    public static final int PREVIEW_GAP = 2;
    private static final float GIMMICK_OFFSET = 58 * 0.65f;
    private static final float GIMMICK_WIDTH = 18;

    public static boolean isActive() {
        return (SvRaidDensClient.getDenType() != null || MegaDuelClient.isActive()) && CobblemonClient.INSTANCE.getBattle() != null;
    }

    private static int getScreenWidth() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    private static int getScreenHeight() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }
    public static int getTileX() { return getScreenWidth() - RIGHT_MARGIN - TILE_WIDTH; }

    public static int getTileY(int i, int tileCount) {
        return getScreenHeight() - BOTTOM_MARGIN - (tileCount - i) * TILE_HEIGHT - (tileCount - 1 - i) * TILE_GAP;
    }

    public static float getMenuBackX() { return getTileX() - 4 - BACK_WIDTH; }
    public static float getMenuBackY() { return getScreenHeight() - BOTTOM_MARGIN - BACK_HEIGHT; }
    public static int getMovesX() { return getScreenWidth() - RIGHT_MARGIN - MOVES_WIDTH; }
    public static float getMovesBackX() { return getMovesX() + MOVES_WIDTH - BACK_WIDTH; }

    public static float getMovesGimmickX(float x) {
        float offset = x - getMovesBackX() - GIMMICK_OFFSET;
        return getMovesBackX() - (GIMMICK_OFFSET - BACK_WIDTH) - GIMMICK_WIDTH - offset;
    }

    public static int getOwnTileTop() { return getScreenHeight() - BOTTOM_MARGIN - OWN_TILE_HEIGHT; }
    public static float getOwnTileOffset() { return getOwnTileTop() - OWN_TILE_DEFAULT_Y; }

    public static int[] getPreviewPos() {
        int x = getScreenWidth() - RIGHT_MARGIN - PREVIEW_WIDTH;
        int y = getScreenHeight() - MOVES_TOP - PREVIEW_GAP - PREVIEW_HEIGHT;
        if (y < PREVIEW_GAP) {
            x = getMovesX() - PREVIEW_GAP - PREVIEW_WIDTH;
            y = getScreenHeight() - BOTTOM_MARGIN - PREVIEW_HEIGHT;
        }
        return new int[]{Math.max(2, x), Math.max(2, y)};
    }

    public static int getLogX() { return (getScreenWidth() - LOG_WIDTH) / 2; }
    public static boolean isLogOverMoves() { return getLogX() + LOG_WIDTH + 4 > getMovesX(); }
}
