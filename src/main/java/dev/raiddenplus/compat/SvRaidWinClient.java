package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.screen.RaidRewardsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Client side of a won raid (SvRaidWin): the capture, the rewards screen (screen.RaidRewardsScreen) and the white flash after Next.
 * <ul>
 * <li>Capture: after Catch on Raid Dens' reward pop-up the player throws the Poké Ball in their hand from their own view with their
 *     HUD; the catch itself is Cobblemon's.</li>
 * <li>Next: Scarlet and Violet's white-out from a raid (ej_raid_lose01 fades to white over 50 frames). The screen eases to white
 *     over WHITE_IN, then the rewards screen closes and the server is told (SvRaidWin.Next), which sends the player home. The
 *     white holds until they arrive (another level or ARRIVED blocks away, at most HOLD_MAX), then SETTLE more, and fades over
 *     WHITE_OUT. It is drawn over the HUD, any screen and the level loading screen (svwin.RaidWinFlashMixin). A preview whitens
 *     and stays put.</li>
 * </ul>
 */
public final class SvRaidWinClient {
    /** Seconds: the white coming up (the game's 50 frames), the hold after arriving, the longest hold, the fade; then the blocks
     *  moved that count as arrived. */
    private static final double WHITE_IN = 50 / 60.0, SETTLE = 0.25, HOLD_MAX = 5.0, WHITE_OUT = 0.6, ARRIVED = 8;
    /** From Yes to the rewards: the throw and Cobblemon's catch. */
    private static boolean throwing;
    /** The flash: when it began (nanoTime, -1 for none), when the white began to hold, when the player arrived and when it began to fade. */
    private static long flashAt = -1, whiteAt = -1, arrivedAt = -1, fadeAt = -1;
    private static boolean sent, preview;
    private static @Nullable ClientLevel levelAtNext;
    private static @Nullable Vec3 posAtNext;
    /** The rewards on show until Next, reopened when another screen (chat, say) replaces them and closes. */
    private static SvRaidWin.@Nullable Rewards shown;

    public static void register() {
        Packets.onClient(SvRaidWin.Catch.TYPE, payload -> {
            RaidDenPlus.LOGGER.debug("Raid capture {}", payload.on() ? "started" : "over");
            if (payload.on()) {
                throwing = true;
                SvRaidFxClient.release();   // drop the question's held shot: the player throws from their own view
                SvRaidFxClient.faceForThrow();   // otherwise the player can face away from their copy of the boss and miss
            }
        });
        Packets.onClient(SvRaidWin.Rewards.TYPE, payload -> {
            throwing = false;
            MaxCatchClient.rewards();   // a Max den's capture scene has played: drop its last shot
            SvRaidFxClient.release();
            if (shown == null && !payload.preview() && SvRaidDensClient.max()) maxMusic(payload.caught());
            shown = payload;
            Minecraft.getInstance().setScreen(screen(payload));
            RaidDenPlus.LOGGER.debug("Raid rewards screen: {} item row(s){}", payload.items().size(), payload.preview() ? " (preview)" : "");
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> clear());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> SvRaidWinClient.tick(Minecraft.getInstance()));
        MaxCatchClient.init();
    }

    private static RaidRewardsScreen screen(SvRaidWin.Rewards payload) {
        // a Max raid's card by the den it's in (a 6 star Tera raid's boss is Tera Stellar too); a preview's by its type
        boolean max = payload.preview() ? MaxRaids.STELLAR.equalsIgnoreCase(payload.tera()) : SvRaidDensClient.max();
        return new RaidRewardsScreen(payload.name(), payload.stars(), payload.tera(), payload.items(), payload.preview(), payload.caught(),
                payload.species(), payload.aspects(), max);
    }

    /** SvRaidFxClient: the throw and catch are under way in our den (the player's own HUD shows and chat stays quiet). */
    static boolean throwing() {
        return throwing && SvRaidFxClient.inDen();
    }

    /** RaidRewardsScreen's Next: starts the flash (the screen stays under it until full white). */
    public static void next(boolean isPreview) {
        if (flashAt >= 0) return;
        stopResultMusic();
        winAt = 0;
        shown = null;
        flashAt = System.nanoTime();
        whiteAt = arrivedAt = fadeAt = -1;
        sent = false;
        preview = isPreview;
        RaidDenPlus.LOGGER.debug("Raid rewards: Next pressed{}", preview ? " (preview)" : "");
    }

    public static boolean flashing() {
        return flashAt >= 0;
    }

    private static double since(long at) {
        return (System.nanoTime() - at) / 1e9;
    }

    /** The white alone, for a preview: it whitens, holds a moment and fades, and nothing is sent. */
    static void whiteOnly() {
        next(true);
    }

    private static void tick(Minecraft mc) {
        if (winAt > 0 && System.nanoTime() >= winAt) {
            winAt = 0;
            // faded in from WIN_FROM_DB so it doesn't cut in at full volume
            RaidMusic.playScene(SvRaidIntroClient.MAX_WIN_MUSIC, WIN_FADE, WIN_FROM_DB);
            RaidDenPlus.LOGGER.debug("Max raid win theme started");
        }
        if (throwing && !SvRaidFxClient.inDen()) throwing = false;
        if (shown != null && flashAt < 0 && mc.screen == null && mc.level != null) mc.setScreen(screen(shown));
        if (flashAt < 0) return;
        double t = since(flashAt);
        if (!sent && t >= WHITE_IN) {
            // full white: close the screen and ask the server to send the player home
            sent = true;
            whiteAt = System.nanoTime();
            levelAtNext = mc.level;
            posAtNext = mc.player == null ? null : mc.player.position();
            if (mc.screen instanceof RaidRewardsScreen) mc.setScreen(null);
            if (!preview) SvRaidFxClient.clearAll();   // the win's sky and held shots end under the white
            if (PacketsClient.canSend(SvRaidWin.Next.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.Next());   // for a preview the server only clears it
            if (preview) arrivedAt = System.nanoTime();
            return;
        }
        if (!sent) return;
        if (arrivedAt < 0) {
            boolean moved = mc.level != levelAtNext || mc.player != null && posAtNext != null && mc.player.position().distanceTo(posAtNext) > ARRIVED;
            boolean loading = mc.screen instanceof LevelLoadingScreen || mc.screen instanceof ReceivingLevelScreen;
            if (moved && !loading || since(whiteAt) > HOLD_MAX) {
                arrivedAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Raid rewards: {} after {} s of white", moved ? "home" : "not moved", String.format(Locale.ROOT, "%.2f", since(whiteAt)));
            }
            return;
        }
        if (fadeAt < 0 && since(arrivedAt) >= SETTLE) fadeAt = System.nanoTime();
        if (fadeAt >= 0 && since(fadeAt) >= WHITE_OUT) clear();
    }

    /** Drawn last in the GUI (svwin.RaidWinFlashMixin). */
    public static void drawFlash(GuiGraphics graphics) {
        SvRaidFxClient.drawOverlay(graphics);
        if (flashAt < 0) return;
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        graphics.flush();   // over everything drawn before (the mixin draws it in front, at z 800)
        double t = since(flashAt);
        double white;
        if (!sent) {
            white = ease(Math.min(1, t / WHITE_IN));
        } else if (fadeAt < 0) {
            white = 1;
        } else {
            white = 1 - ease(Math.min(1, since(fadeAt) / WHITE_OUT));
        }
        int alpha = (int) Math.round(255 * Math.max(0, Math.min(1, white)));
        if (alpha > 0) graphics.fill(0, 0, w, h, alpha << 24 | 0xFFFFFF);
    }

    private static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    // ------------------------------------------------------------------ the rewards' music

    /** The rewards' music plays once through, the fanfare and one pass of its loop (the loop's end, 1170732 at 48 kHz), then a fade of FADE_OUT seconds. */
    private static final double RESULT_END = 1170732 / 48000.0, FADE_OUT = 1.5;
    private static @Nullable ResultMusic result;

    /** screen.RaidRewardsScreen, opened: starts the rewards' music (not restarted when the screen is reopened). */
    public static void resultMusic() {
        if (SvRaidDensClient.max() && (maxMusic || shown != null && shown.preview())) return;   // Sword's own (maxMusic)
        Minecraft mc = Minecraft.getInstance();
        if (result != null && mc.getSoundManager().isActive(result)) return;
        RaidMusic.stop();   // stop the raid's battle theme
        BattleMusicController.INSTANCE.endMusic();
        result = new ResultMusic();
        mc.getSoundManager().play(result);
        RaidDenPlus.LOGGER.debug("Raid rewards music: {} once through ({} s), then a {} s fade", SvRaidIntroClient.RESULT_MUSIC,
                String.format(Locale.ROOT, "%.1f", RESULT_END), FADE_OUT);
    }

    /** Sword's music after a Max Raid. Caught: the music stops and Play_bgm_or_wn_win01_get_delay, the win theme, plays through the
     *  rewards. Not caught: the beaten boss's music (MAX_GET_MUSIC, from the beaten scene) carries on under the rewards. */
    private static boolean maxMusic;
    private static long winAt;
    /** The win theme's fade in: seconds, and the decibels it starts from. */
    private static final double WIN_FADE = 1.5, WIN_FROM_DB = -30;

    private static void maxMusic(boolean caught) {
        maxMusic = true;
        if (!caught) {
            if (!RaidMusic.keeps(SvRaidIntroClient.MAX_GET_MUSIC)) RaidMusic.playScene(SvRaidIntroClient.MAX_GET_MUSIC);
            RaidDenPlus.LOGGER.debug("Max raid boss not caught: keeping the beaten boss's music");
            return;
        }
        RaidMusic.stop();
        BattleMusicController.INSTANCE.endMusic();
        winAt = System.nanoTime();
        RaidDenPlus.LOGGER.debug("Max raid boss caught: the win theme");
    }

    /** Next pressed or the win cleared: the rewards' music fades out now. */
    static void stopResultMusic() {
        if (result != null) result.fadeOut();
    }

    private static final class ResultMusic extends AbstractTickableSoundInstance {
        private final long start = System.nanoTime();
        private double outFrom = -1;

        ResultMusic() {
            super(SoundEvent.createVariableRangeEvent(SvRaidIntroClient.RESULT_MUSIC), SoundSource.MUSIC,
                    SoundInstance.createUnseededRandom());
            looping = false;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 1f;
        }

        void fadeOut() {
            if (outFrom < 0) outFrom = (System.nanoTime() - start) / 1e9;
        }

        @Override
        public void tick() {
            double t = (System.nanoTime() - start) / 1e9;
            if (outFrom < 0 && t >= RESULT_END) outFrom = RESULT_END;
            if (outFrom < 0) return;
            double u = (t - outFrom) / FADE_OUT;
            if (u >= 1) {
                stop();
                return;
            }
            volume = (float) Math.max(0.001, 1 - u);
        }
    }

    private static void clear() {
        stopResultMusic();
        maxMusic = false;
        winAt = 0;
        throwing = false;
        shown = null;
        flashAt = whiteAt = arrivedAt = fadeAt = -1;
        sent = false;
        levelAtNext = null;
        posAtNext = null;
    }
}
