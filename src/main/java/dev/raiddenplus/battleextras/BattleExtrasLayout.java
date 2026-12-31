package dev.raiddenplus.battleextras;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.compat.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public final class BattleExtrasLayout {
    public static final int OFF_SCREEN = -10000;
    public static final int BAR_TOP = 14;
    private static final int TILE_WIDTH = 140;
    private static final int STRIP_WIDTH = TILE_WIDTH - 8;
    private static final int STRIP_HEIGHT = 16;
    private static final int TURN_COUNTER_WIDTH = 82;
    private static final int GAP = 2;
    private static final int SPEED_BUTTON_HEIGHT = 16;

    private static @Nullable UUID countedBattle;
    private static int turnsBefore;
    private static int shownTurn;
    private static long bossStatsDrawnAt = -1000;

    private static int getScreenWidth() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }
    private static int getScreenHeight() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }
    public static boolean usesRaidLayout() { return SvRaidBattleLayout.isActive(); }
    public static boolean hasBossBar() { return SvRaidHudClient.hidesBossTile(); }

    // Cobblemon thinks coming back after a knock out is a new battle but the count should carry on
    public static int countTurn(int battleTurn) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null) return battleTurn;
        if (!battle.getBattleId().equals(countedBattle)) {
            turnsBefore = RaidKeptBattle.isContinued(battle) ? shownTurn : 0;
            countedBattle = battle.getBattleId();
        }
        return shownTurn = turnsBefore + battleTurn;
    }

    public static int getOwnY(int y) {
        if (usesRaidLayout()) return y + Math.round(SvRaidBattleLayout.getOwnTileOffset());
        return y;
    }

    public static int getSpeedButtonY(int y) {
        return Math.min(y, Math.round(SvRaidAlliesClient.getTop()) - GAP - SPEED_BUTTON_HEIGHT);
    }

    public static float getBossTileX(int tileWidth) { return (getScreenWidth() - tileWidth) / 2f; }
    public static int getBossTileY(int tileHeight) { return getBossStatusY() - tileHeight + 2; }
    public static int getBossStatsX() { return (getScreenWidth() - STRIP_WIDTH) / 2 + STRIP_WIDTH; }
    public static int getBossStatusX() { return (getScreenWidth() - STRIP_WIDTH) / 2 - GAP; }
    public static int getBossStatusY() { return SvRaidHudClient.getStatBoxesBottom() + GAP; }

    public static int getBossStatsY() {
        markBossStatsDrawn();
        return getBossStatusY();
    }

    public static void markBossStatsDrawn() { bossStatsDrawnAt = Util.getMillis(); }
    public static boolean showsBossStats() { return Util.getMillis() - bossStatsDrawnAt < 500; }

    public static int getTurnCounterDx() {
        int halfBarWidth = SvRaidDensClient.isMax() ? Math.round(getScreenHeight() * 288f / 1080) : 75;
        return -Math.min(halfBarWidth + 6 + TURN_COUNTER_WIDTH / 2, Math.max(0, getScreenWidth() / 2 - TURN_COUNTER_WIDTH / 2));
    }

    public static int getFieldLabelDy() {
        return Math.max(0, getBossStatusY() + (showsBossStats() ? STRIP_HEIGHT + GAP : 0) - 20);
    }

    public static void drawMoved(GuiGraphics graphics, int dx, int dy, Operation<Void> original) {
        if (!hasBossBar()) {
            original.call(graphics);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(dx, dy, 0f);
        try {
            original.call(graphics);
        } finally {
            graphics.pose().popPose();
        }
    }

    // 0 or more means the player moved it themselves
    public static int getLogX(int saved, int logWidth) {
        if (saved < 0 && usesRaidLayout() && logFits(logWidth)) return (getScreenWidth() - logWidth) / 2;
        return saved;
    }

    public static int getLogY(int saved, int logWidth, int logHeight) {
        if (saved >= 0 || !usesRaidLayout() || logFits(logWidth)) return saved;
        return Math.max(0, getScreenHeight() - SvRaidBattleLayout.MOVES_TOP - GAP - logHeight);
    }

    private static boolean logFits(int logWidth) {
        int x = (getScreenWidth() - logWidth) / 2;
        return x >= TILE_WIDTH + GAP && x + logWidth + GAP <= SvRaidBattleLayout.getMovesX();
    }
}
