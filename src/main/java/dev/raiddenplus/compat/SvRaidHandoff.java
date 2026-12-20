package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.Locale;

/**
 * Client side of the hand-off from the raid lobby into the den. As in Scarlet and Violet, the screen fades to white over
 * FADE_IN when the raid starts and stays white while the server moves everyone into the den. The intro then fades it out
 * (SvRaidIntroClient.introWhite). Minecraft's "Loading terrain..." screen is skipped meanwhile
 * (mixin.RaidHandoffScreenMixin).
 * <p>The server starts it with SvRaidIntro.Handoff and waits HANDOFF_TICKS before moving anyone, so the white is up first.
 * The raid start sound plays with it. If the raid doesn't start, or no intro arrives within GIVE_UP seconds, the white
 * fades away. An intro without a hand-off covers the screen straight away.
 * <p>The white is drawn over everything but toasts (RaidHandoffMixin).
 */
public final class SvRaidHandoff {
    /**
     * Seconds: the fade to white, the fade away when cancelled, the longest white with no intro. Raid Dens places a den over several
     * ticks before anyone goes in (a Max den takes a few seconds), and the server cancels the white itself if the raid doesn't start.
     */
    static final double FADE_IN = 0.9, CANCEL_FADE = 0.4, GIVE_UP = 30;
    private static long whiteFrom = -1, cancelAt = -1;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidIntro.Handoff.TYPE, (payload, context) -> {
            if (payload.on()) start("the server's word", payload.max());
            else cancel("the raid didn't start");
        });
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidHandoff::tick);
    }

    private static double since(long at) {
        return (System.nanoTime() - at) / 1e9;
    }

    private static void start(String why, boolean max) {
        if (whiteFrom >= 0 && cancelAt < 0) return;
        whiteFrom = System.nanoTime();
        cancelAt = -1;
        if (max) SvRaidIntroClient.maxSfx("start");
        else SvRaidIntroClient.sfx("lobby_all_ready_start");
        RaidDenPlus.LOGGER.debug("Raid hand-off: fading to white ({})", why);
    }

    /** An intro arrived with no white up: cover the screen straight away. */
    static void coverNow() {
        if (whiteFrom >= 0 && cancelAt < 0) return;
        whiteFrom = System.nanoTime() - (long) (FADE_IN * 1e9);
        cancelAt = -1;
        RaidDenPlus.LOGGER.debug("Raid hand-off: the intro came without a hand-off, covering at once");
    }

    static void cancel(String why) {
        if (whiteFrom < 0 || cancelAt >= 0) return;
        cancelAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Raid hand-off: white fading away ({})", why);
    }

    /** Called by SvRaidIntroClient once the intro has begun; it clears the white itself from here on. */
    static void handedOver() {
        if (whiteFrom >= 0) RaidDenPlus.LOGGER.debug("Hand-off: the intro takes the white after {} s", String.format(Locale.ROOT, "%.2f", since(whiteFrom)));
        whiteFrom = -1;
        cancelAt = -1;
    }

    /** No loading screen while the white is up (mixin.RaidHandoffScreenMixin). */
    public static boolean seamless() {
        return whiteFrom >= 0 && cancelAt < 0 || SvRaidIntroClient.covering();
    }

    /**
     * Whether Raid Dens' own UI should be hidden: its raid box with the Leave button (RaidOverlayMixin through
     * SvRaidHudClient.hidesRaidBox), its "A powerful ... has appeared!" message (RaidActionBarMixin) and advancement toasts
     * (RaidHandoffToastMixin). True from the white until the intro ends, which covers the time before the client knows it is in
     * one of our dens.
     */
    public static boolean hidesRaidUi() {
        return whiteFrom >= 0 || SvRaidIntroClient.covering() || SvRaidIntroClient.active();
    }

    /** The screen is fully white now (the intro may begin under it). */
    static boolean white() {
        return whiteFrom >= 0 && cancelAt < 0 && since(whiteFrom) >= FADE_IN;
    }

    private static void tick(Minecraft mc) {
        if (whiteFrom < 0) return;
        if (cancelAt >= 0) {
            if (since(cancelAt) >= CANCEL_FADE) whiteFrom = cancelAt = -1;
            return;
        }
        double held = since(whiteFrom) - FADE_IN;
        if (held > GIVE_UP) cancel("no intro after " + (int) GIVE_UP + " s of white");
    }

    private static double handoffWhite() {
        if (whiteFrom < 0) return 0;
        double w = Math.min(1, since(whiteFrom) / FADE_IN);
        if (cancelAt >= 0) w *= Math.max(0, 1 - since(cancelAt) / CANCEL_FADE);
        return w;
    }

    /** Draws the white, last in the GUI (RaidHandoffMixin). */
    public static void draw(GuiGraphics graphics) {
        double white = Math.max(handoffWhite(), SvRaidIntroClient.introWhite());
        if (white <= 0) return;
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        // pushed forward in depth so it covers everything drawn before it
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);
        graphics.fill(0, 0, w, h, (int) Math.round(255 * Math.min(1, white)) << 24 | 0xFFFFFF);
        graphics.pose().popPose();
    }
}
