package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import net.minecraft.client.Minecraft;

/**
 * Cobblemon's battle screen rearranged after Scarlet and Violet's raid battle layout, in this mod's raid dens only
 * (SvRaidDensClient.type()). Cobblemon's own art and widgets are only moved: the RaidBattle*Mixin classes translate their drawing
 * and their mouse tests alike.
 * <ul>
 * <li>Action menu: one column at the right, its bottom MARGIN_B above the screen's bottom, with the Back button left of its bottom
 *     tile. In the game the options sit right-aligned at 0.77-0.98 of the width, 0.08 of the height apart, which is Cobblemon's
 *     26 + 3 at 360 high.</li>
 * <li>Moves: Cobblemon's 2 x 2 at the right (MARGIN_R), Back and the gimmick buttons (Tera) in a row just above them.</li>
 * <li>Own Pokémon's tile: bottom left (x 0.04, y 0.89-0.94 in the game), its bottom OWN_BOTTOM above the screen's bottom.</li>
 * <li>Battle log: bottom centre at Cobblemon's height; left out while the moves are up on GUIs narrow enough for it to overlap them.</li>
 * </ul>
 * The switch, target and forfeit pop-ups are already centred by Cobblemon and stay put. The allies' tiles above the player's own
 * are SvRaidAlliesClient's.
 */
public final class SvRaidBattleLayout {
    /** Right and bottom margins of the menus; the own tile uses the same bottom margin, since the hotbar is hidden in battle. */
    public static final int MARGIN_R = 12, MARGIN_B = 14, OWN_BOTTOM = MARGIN_B;
    /** Cobblemon's sizes: option tile 90 x 26 three apart; move grid 2 x 92 + 13 wide, its top 84 up; back button 58 x 34 at half
     *  size, at y height - 22; own tile 40 high at y 10; the log 169 wide. */
    public static final int TILE_W = 90, TILE_H = 26, TILE_GAP = 3, MOVES_W = 2 * 92 + 13, MOVES_TOP = 84, BACK_W = 29, BACK_H = 17,
            OWN_H = 40, OWN_Y = 10, LOG_W = 169;

    private SvRaidBattleLayout() {
    }

    /** Whether the player is in a battle in one of this mod's raid dens. */
    public static boolean active() {
        return SvRaidDensClient.type() != null && CobblemonClient.INSTANCE.getBattle() != null;
    }

    private static int width() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    private static int height() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    /** The action menu's column: tile i of n, its top left. */
    public static int tileX() {
        return width() - MARGIN_R - TILE_W;
    }

    public static int tileY(int i, int n) {
        return height() - MARGIN_B - (n - i) * TILE_H - (n - 1 - i) * TILE_GAP;
    }

    /** The action menu's Back button: left of the bottom tile. */
    public static float menuBackX() {
        return tileX() - 4 - BACK_W;
    }

    public static float menuBackY() {
        return height() - MARGIN_B - BACK_H;
    }

    /** The moves' Back button's x, so that Back and the gimmick buttons beside it end at the grid's right edge. */
    public static float movesBackX() {
        return movesX() + MOVES_W - BACK_W;
    }

    /** Moves a Tera / Dynamax button from Cobblemon's place (Back's x + 37.7 + 26n) to the n-th slot left of Back, same gaps. */
    public static float movesGimmickX(float x) {
        float n = x - movesBackX() - BattleBackButtonRow.GIMMICK_FROM;
        return movesBackX() - (BattleBackButtonRow.GIMMICK_FROM - BACK_W) - BattleBackButtonRow.GIMMICK_W - n;
    }

    /** Cobblemon's Back / gimmick row sizes: BattleBackButton.WIDTH 58 and BattleGimmickButton.WIDTH 36 at half scale, the first
     *  gimmick 0.65 of Back's full width past it. */
    static final class BattleBackButtonRow {
        static final float GIMMICK_FROM = 58 * 0.65f, GIMMICK_W = 18;
    }

    /** The move grid's left edge, moved over from Cobblemon's x 20. */
    public static int movesX() {
        return width() - MARGIN_R - MOVES_W;
    }

    /** The own tile's top. */
    public static int ownTop() {
        return height() - OWN_BOTTOM - OWN_H;
    }

    /** How far the player's own (left) tiles move down. */
    public static float ownDy() {
        return ownTop() - OWN_Y;
    }

    /** Mega Showdown's move info panel (MovePreviewWidget, 193 x 68): just above the move grid and right-aligned with it, or left
     *  of the grid and bottom-aligned on a GUI too short for that, and always kept on screen. */
    public static final int PREVIEW_W = 193, PREVIEW_H = 68, PREVIEW_GAP = 2;

    public static int[] preview() {
        int x = width() - MARGIN_R - PREVIEW_W, y = height() - MOVES_TOP - PREVIEW_GAP - PREVIEW_H;
        if (y < PREVIEW_GAP) {
            x = movesX() - PREVIEW_GAP - PREVIEW_W;
            y = height() - MARGIN_B - PREVIEW_H;
        }
        return new int[]{Math.max(2, x), Math.max(2, y)};
    }

    /** The log's left: centred. */
    public static int logX() {
        return (width() - LOG_W) / 2;
    }

    /** Whether the log would overlap the move grid, on narrow GUIs. */
    public static boolean logOverMoves() {
        return logX() + LOG_W + 4 > movesX();
    }
}
