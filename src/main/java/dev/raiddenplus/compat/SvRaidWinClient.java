package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megafight.MegaDefeatClient;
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

import java.lang.ref.WeakReference;
import java.util.Locale;

/** Client side of a won raid: the capture, the rewards screen and the white flash after Next. */
public final class SvRaidWinClient {
    private static final double WHITE_IN = 50 / 60.0;
    private static final double SETTLE = 0.25;
    private static final double HOLD_MAX = 5.0;
    private static final double WHITE_OUT = 0.6;
    private static final double ARRIVED = 8;
    private static boolean throwing;
    private static long flashAt = -1;
    private static long whiteAt = -1;
    private static long arrivedAt = -1;
    private static long fadeAt = -1;
    private static boolean sent, preview;
    private static WeakReference<ClientLevel> levelAtNext = new WeakReference<>(null);
    private static @Nullable Vec3 posAtNext;
    private static SvRaidWin.@Nullable Rewards shown;

    public static void register() {
        Packets.onClient(SvRaidWin.Catch.TYPE, payload -> {
            RaidDenPlus.LOGGER.debug("Raid capture {}", payload.on() ? "started" : "over");
            if (payload.on()) {
                throwing = true;
                SvRaidFxClient.release();
                if (SvRaidFxClient.outsideWin()) SvRaidFxClient.ownEyes();
                SvRaidFxClient.faceForThrow();
            }
        });
        Packets.onClient(SvRaidWin.Rewards.TYPE, payload -> {
            throwing = false;
            MaxCatchClient.rewards();
            TeraCatchClient.rewards();
            SvRaidFxClient.release();
            if (shown == null && !payload.preview() && SvRaidDensClient.max()) maxMusic(payload.caught());
            shown = payload;
            Minecraft.getInstance().setScreen(screen(payload));
            RaidDenPlus.LOGGER.debug("Raid rewards screen: {} item row(s){}", payload.items().size(),
                    payload.preview() ? " (preview)" : "");
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> clear());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        MaxCatchClient.init();
        TeraCatchClient.init();
    }

    private static RaidRewardsScreen screen(SvRaidWin.Rewards payload) {
        boolean max = payload.preview() ? MaxRaids.STELLAR.equalsIgnoreCase(payload.tera()) : SvRaidDensClient.max();
        return new RaidRewardsScreen(payload.name(), payload.stars(), payload.tera(), payload.items(), payload.preview(), payload.caught(),
                payload.species(), payload.aspects(), max);
    }

    public static boolean showing() {
        return shown != null;
    }

    static boolean throwing() {
        return throwing && SvRaidFxClient.inDen();
    }

    public static void next(boolean isPreview) {
        if (flashAt >= 0) return;
        if (!isPreview && shown != null && shown.tera().equals(MegaDens.CARD)
                && !RaidUtils.isRaidDimension(Minecraft.getInstance().level)) {
            shown = null;
            clear();
            SvRaidFxClient.clearAll();
            Minecraft.getInstance().setScreen(null);
            if (PacketsClient.canSend(SvRaidWin.Next.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.Next());
            RaidDenPlus.LOGGER.debug("Raid rewards: Next pressed, at home already");
            return;
        }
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

    static void whiteOnly() {
        next(true);
    }

    private static void tick(Minecraft mc) {
        if (winAt > 0 && System.nanoTime() >= winAt) {
            winAt = 0;
            RaidMusic.playScene(SvRaidIntroClient.MAX_WIN_MUSIC, WIN_FADE, WIN_FROM_DB);
            RaidDenPlus.LOGGER.debug("Max raid win theme started");
        }
        if (throwing && !SvRaidFxClient.inDen()) throwing = false;
        if (shown != null && flashAt < 0 && mc.screen == null && mc.level != null) mc.setScreen(screen(shown));
        if (flashAt < 0) return;
        double t = since(flashAt);
        if (!sent && t >= WHITE_IN) {
            sent = true;
            whiteAt = System.nanoTime();
            levelAtNext = new WeakReference<>(mc.level);
            posAtNext = mc.player == null ? null : mc.player.position();
            if (mc.screen instanceof RaidRewardsScreen) mc.setScreen(null);
            if (!preview) SvRaidFxClient.clearAll();
            if (PacketsClient.canSend(SvRaidWin.Next.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.Next());
            if (preview) arrivedAt = System.nanoTime();
            return;
        }
        if (!sent) return;
        if (arrivedAt < 0) {
            boolean moved = mc.level != levelAtNext.get()
                    || mc.player != null && posAtNext != null && mc.player.position().distanceTo(posAtNext) > ARRIVED;
            boolean loading = mc.screen instanceof LevelLoadingScreen || mc.screen instanceof ReceivingLevelScreen;
            if (moved && !loading || since(whiteAt) > HOLD_MAX) {
                arrivedAt = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Raid rewards: {} after {} s of white", moved ? "home" : "not moved",
                        String.format(Locale.ROOT, "%.2f", since(whiteAt)));
            }
            return;
        }
        if (fadeAt < 0 && since(arrivedAt) >= SETTLE) fadeAt = System.nanoTime();
        if (fadeAt >= 0 && since(fadeAt) >= WHITE_OUT) clear();
    }

    public static void drawFlash(GuiGraphics graphics) {
        SvRaidFxClient.drawOverlay(graphics);
        if (flashAt < 0) return;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        graphics.flush();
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

    private static final double RESULT_END = 1170732 / 48000.0;
    private static final double FADE_OUT = 1.5;
    private static @Nullable ResultMusic result;

    public static void resultMusic() {
        if (SvRaidDensClient.max() && (maxMusic || shown != null && shown.preview())) return;
        Minecraft mc = Minecraft.getInstance();
        if (result != null && (mc.getSoundManager().isActive(result) || System.nanoTime() < result.start)) return;
        RaidMusic.stop();
        BattleMusicController.INSTANCE.endMusic();
        double wait = MegaDefeatClient.stoneTune();
        result = new ResultMusic(wait);
        if (wait > 0) {
            mc.getSoundManager().playDelayed(result, (int) Math.round(wait * 20));
        } else {
            mc.getSoundManager().play(result);
        }
        RaidDenPlus.LOGGER.debug("Raid rewards music: {} once through ({} s), then a {} s fade", SvRaidIntroClient.RESULT_MUSIC,
                String.format(Locale.ROOT, "%.1f", RESULT_END), FADE_OUT);
    }

    private static boolean maxMusic;
    private static long winAt;
    private static final double WIN_FADE = 1.5;
    private static final double WIN_FROM_DB = -30;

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

    static void stopResultMusic() {
        if (result != null) result.fadeOut();
    }

    private static final class ResultMusic extends AbstractTickableSoundInstance {
        private final long start;
        private double outFrom = -1;

        ResultMusic(double wait) {
            super(SoundEvent.createVariableRangeEvent(SvRaidIntroClient.RESULT_MUSIC), SoundSource.MUSIC,
                    SoundInstance.createUnseededRandom());
            start = System.nanoTime() + (long) (wait * 1e9);
            looping = false;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 1f;
        }

        void fadeOut() {
            if (outFrom < 0) outFrom = Math.max(0, (System.nanoTime() - start) / 1e9);
        }

        @Override
        public boolean canPlaySound() {
            return outFrom != 0;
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
        levelAtNext = new WeakReference<>(null);
        posAtNext = null;
    }
}
