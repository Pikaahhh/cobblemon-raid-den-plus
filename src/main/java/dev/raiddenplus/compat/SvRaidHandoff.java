package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Locale;

/**
 * Client side of the hand-off from the raid lobby into the den, as in Scarlet and Violet. On "All ready to go!" the screen fades
 * to white over FADE_IN (0.9 s, as in the game) and stays white while the server moves everyone into the den. The
 * intro then clears the white itself over the game's own fade-in timing (SvRaidIntroClient.introWhite). Minecraft's
 * "Loading terrain..." screen is skipped meanwhile (seamless, used by mixin.RaidHandoffScreenMixin), so the level loads behind the
 * white.
 * <ul>
 * <li>The server starts it with SvRaidIntro.Handoff from SvRaidLobby, which waits HANDOFF_TICKS before Raid Dens moves anyone so
 *     the white is up first. If the raid doesn't start the server cancels it and the white fades away.</li>
 * <li>An intro that arrives without a hand-off (a raid started some other way) covers the screen straight away.</li>
 * <li>After GIVE_UP seconds of white with no intro, the white fades away.</li>
 * </ul>
 * The white is drawn over everything but toasts (RaidHandoffMixin, at the battle transition's spot in Gui).
 */
public final class SvRaidHandoff {
    /**
     * Seconds: the fade to white, the fade away when cancelled, the longest white with no intro. Raid Dens places a den over several
     * ticks before anyone goes in (a Max den takes a few seconds), and the server cancels the white itself if the raid doesn't start.
     */
    static final double FADE_IN = 0.9, CANCEL_FADE = 0.4, GIVE_UP = 30;
    private static long whiteFrom = -1, cancelAt = -1;

    public static void register() {
        Packets.onClient(SvRaidIntro.Handoff.TYPE, payload -> {
            if (payload.on()) start("the server's word");
            else cancel("the raid didn't start");
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> SvRaidHandoff.tick(Minecraft.getInstance()));
    }

    private static double since(long at) {
        return (System.nanoTime() - at) / 1e9;
    }

    static void start(String why) {
        if (whiteFrom >= 0 && cancelAt < 0) return;
        whiteFrom = System.nanoTime();
        cancelAt = -1;
        RaidDenPlus.LOGGER.debug("hand-off: fading to white ({})", why);
    }

    /** An intro arrived with no white up: cover the screen straight away. */
    static void coverNow() {
        if (whiteFrom >= 0 && cancelAt < 0) return;
        whiteFrom = System.nanoTime() - (long) (FADE_IN * 1e9);
        cancelAt = -1;
        RaidDenPlus.LOGGER.debug("hand-off: the intro came without the white; covered at once");
    }

    static void cancel(String why) {
        if (whiteFrom < 0 || cancelAt >= 0) return;
        cancelAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("hand-off: white fading away ({})", why);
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
