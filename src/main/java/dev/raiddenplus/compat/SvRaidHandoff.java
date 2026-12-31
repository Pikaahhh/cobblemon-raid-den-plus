package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;

// Covers the screen while the den loads
public final class SvRaidHandoff {
    private static final double FADE_IN_SECONDS = 0.9;
    private static final double FADE_OUT_SECONDS = 0.4;
    private static final double GIVE_UP_SECONDS = 30;
    private static long whiteSince = -1;
    private static long cancelledAt = -1;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidIntro.Handoff.TYPE, (payload, context) -> {
            if (payload.isActive()) start(payload.isMaxRaid(), payload.isMegaRaid());
            else cancel();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
    }

    private static double getSecondsSince(long startedAt) { return (System.nanoTime() - startedAt) / 1e9; }
    private static boolean isCovering() { return whiteSince >= 0 && cancelledAt < 0; }

    private static void start(boolean isMax, boolean isMega) {
        if (isCovering()) return;
        whiteSince = System.nanoTime();
        cancelledAt = -1;
        String path = "sv_raid.lobby_all_ready_start";
        if (isMax) path = "max_raid.start";
        else if (isMega) path = "megafight.raid_start";
        SvRaidIntroClient.playSound(RaidDenPlus.id(path));
    }

    static void coverNow() {
        if (isCovering()) return;
        whiteSince = System.nanoTime() - (long) (FADE_IN_SECONDS * 1e9);
        cancelledAt = -1;
    }

    private static void cancel() { if (isCovering()) cancelledAt = System.nanoTime(); }
    static void finish() { whiteSince = cancelledAt = -1; }

    public static boolean isScreenCovered() {
        return isCovering() || SvRaidIntroClient.isCovering() || MegaEntranceClient.isCoveringScreen()
                || MegaDefeatClient.isCoveringScreen();
    }

    public static boolean shouldHideRaidUi() {
        return whiteSince >= 0 || SvRaidIntroClient.isCovering() || SvRaidIntroClient.isActive();
    }

    static boolean isFullyWhite() { return isCovering() && getSecondsSince(whiteSince) >= FADE_IN_SECONDS; }

    private static void tick() {
        // The intro never showed up, stop covering the screen or they'd be stuck on it
        if (isCovering() && getSecondsSince(whiteSince) - FADE_IN_SECONDS > GIVE_UP_SECONDS) cancel();
        else if (cancelledAt >= 0 && getSecondsSince(cancelledAt) >= FADE_OUT_SECONDS) finish();
    }

    private static double getWhiteOpacity() {
        if (whiteSince < 0) return 0;
        double opacity = Math.min(1, getSecondsSince(whiteSince) / FADE_IN_SECONDS);
        if (cancelledAt < 0) return opacity;
        return opacity * Math.max(0, 1 - getSecondsSince(cancelledAt) / FADE_OUT_SECONDS);
    }

    public static void draw(GuiGraphics graphics) {
        MegaEntranceClient.renderTitle(graphics);
        MegaDefeatClient.renderBossBar(graphics);
        fillScreen(graphics, MegaDefeatClient.getBlackOpacity(), 0);
        fillScreen(graphics, Math.max(Math.max(getWhiteOpacity(), SvRaidIntroClient.getScreenWhiteness()),
                MegaEntranceClient.getWhiteOpacity()), 0xFFFFFF);
    }

    private static void fillScreen(GuiGraphics graphics, double opacity, int colour) {
        if (opacity <= 0) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (int) Math.round(255 * Math.min(1, opacity)) << 24 | colour);
        graphics.pose().popPose();
    }
}
