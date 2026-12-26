package dev.raiddenplus.battleextras;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.compat.RaidKeptBattle;
import dev.raiddenplus.compat.SvRaidAlliesClient;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Where Cobblemon Battle Extras' own things go in this mod's raid dens. */
public final class BattleExtrasLayout {
    private static final int TILE_W = 140;
    private static final int STRIP_W = TILE_W - 8;
    private static final int STRIP_H = 16;
    private static final int TURN_W = 82;
    private static final int BAR_TOP = 14;
    private static final int GAP = 2;
    private static final int SPEED_H = 16;
    public static final int NOWHERE = -10000;

    private BattleExtrasLayout() {
    }

    private static int width() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    public static boolean own() {
        return SvRaidBattleLayout.active();
    }

    private static @Nullable UUID counted;
    private static int turnsBefore, turnShown;

    public static int turn(int own) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null) return own;
        if (!battle.getBattleId().equals(counted)) {
            turnsBefore = RaidKeptBattle.wentOn(battle) ? turnShown : 0;
            counted = battle.getBattleId();
        }
        return turnShown = turnsBefore + own;
    }

    public static boolean boss() {
        return SvRaidHudClient.hidesBossTile();
    }

    public static int ownY(int y) {
        return y + Math.round(SvRaidBattleLayout.ownDy());
    }

    private static int height() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    private static int besideBar() {
        return (SvRaidDensClient.max() ? Math.round(height() * 288f / 1080) : 75) + 6;
    }

    private static int bossStripX() {
        return (width() - STRIP_W) / 2;
    }

    public static float bossTileX(int tileWidth) {
        return (width() - tileWidth) / 2f;
    }

    private static int bossStripY() {
        return SvRaidHudClient.under() + GAP;
    }

    public static int bossTileY(int tileHeight) {
        return bossStripY() - tileHeight + 2;
    }

    public static int bossStatsX() {
        return bossStripX() + STRIP_W;
    }

    public static int bossStatsY() {
        bossStatsDrawn();
        return bossStripY();
    }

    public static int bossStatusX() {
        return bossStripX() - GAP;
    }

    public static int bossStatusY() {
        return bossStripY();
    }

    private static long bossStatsAt = -1000;

    public static void bossStatsDrawn() {
        bossStatsAt = Util.getMillis();
    }

    public static boolean showsBossStats() {
        return Util.getMillis() - bossStatsAt < 500;
    }

    public static int turnDx() {
        return -Math.min(besideBar() + TURN_W / 2, Math.max(0, width() / 2 - TURN_W / 2));
    }

    public static int turnDy() {
        return BAR_TOP;
    }

    public static int fieldDy() {
        return Math.max(0, SvRaidHudClient.under() + GAP + (showsBossStats() ? STRIP_H + GAP : 0) - 20);
    }

    public static int logX(int saved, int logWidth) {
        if (saved >= 0 || !own()) return saved;
        return logFits(logWidth) ? (width() - logWidth) / 2 : saved;
    }

    public static int logY(int saved, int logWidth, int logHeight) {
        if (saved >= 0 || !own()) return saved;
        return logFits(logWidth) ? saved : Math.max(0, height() - SvRaidBattleLayout.MOVES_TOP - GAP - logHeight);
    }

    private static boolean logFits(int logWidth) {
        int x = (width() - logWidth) / 2;
        return x >= TILE_W + GAP && x + logWidth + GAP <= SvRaidBattleLayout.movesX();
    }

    public static int speedY(int y) {
        return Math.min(y, Math.round(SvRaidAlliesClient.top()) - GAP - SPEED_H);
    }
}
