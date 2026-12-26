package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

import java.util.Locale;

/** Client side of the hand-off from the raid lobby into the den. */
public final class SvRaidHandoff {
    static final double FADE_IN = 0.9;
    static final double CANCEL_FADE = 0.4;
    static final double GIVE_UP = 30;
    private static long whiteFrom = -1;
    private static long cancelAt = -1;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidIntro.Handoff.TYPE, (payload, context) -> {
            if (payload.on()) {
                start("the server's word", payload.max(), payload.mega());
            } else {
                cancel("the raid didn't start");
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidHandoff::tick);
    }

    private static double since(long at) {
        return (System.nanoTime() - at) / 1e9;
    }

    private static void start(String why, boolean max, boolean mega) {
        if (whiteFrom >= 0 && cancelAt < 0) return;
        whiteFrom = System.nanoTime();
        cancelAt = -1;
        if (max) {
            SvRaidIntroClient.maxSfx("start");
        } else if (mega) {
            Minecraft.getInstance()
                    .getSoundManager()
                    .play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(RaidDenPlus.id("megafight.raid_start")), 1f));
        } else {
            SvRaidIntroClient.sfx("lobby_all_ready_start");
        }
        RaidDenPlus.LOGGER.debug("Raid hand-off: fading to white ({})", why);
    }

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

    static void handedOver() {
        if (whiteFrom >= 0) {
            RaidDenPlus.LOGGER.debug("Hand-off: the intro takes the white after {} s",
                    String.format(Locale.ROOT, "%.2f", since(whiteFrom)));
        }
        whiteFrom = -1;
        cancelAt = -1;
    }

    public static boolean seamless() {
        return whiteFrom >= 0 && cancelAt < 0 || SvRaidIntroClient.covering() || MegaEntranceClient.covering()
                || MegaDefeatClient.covering();
    }

    public static boolean hidesRaidUi() {
        return whiteFrom >= 0 || SvRaidIntroClient.covering() || SvRaidIntroClient.active();
    }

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

    public static void draw(GuiGraphics graphics) {
        MegaEntranceClient.title(graphics);
        MegaDefeatClient.bar(graphics);
        cover(graphics, MegaDefeatClient.black(), 0);
        cover(graphics, Math.max(Math.max(handoffWhite(), SvRaidIntroClient.introWhite()), MegaEntranceClient.white()), 0xFFFFFF);
    }

    private static void cover(GuiGraphics graphics, double much, int rgb) {
        if (much <= 0) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);
        graphics.fill(0, 0, w, h, (int) Math.round(255 * Math.min(1, much)) << 24 | rgb);
        graphics.pose().popPose();
    }
}
