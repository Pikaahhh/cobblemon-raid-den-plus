package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;

public final class SvRaidWinClient {
    private static final double WHITE_IN_SECONDS = 50 / 60.0;
    private static final double SETTLE_SECONDS = 0.25;
    private static final double MAX_WHITE_SECONDS = 5.0;
    private static final double WHITE_OUT_SECONDS = 0.6;

    private static final double ARRIVED_DISTANCE = 8;
    private static final double RESULT_MUSIC_SECONDS = 1170732 / 48000.0;
    private static final double RESULT_FADE_SECONDS = 1.5;
    private static final double WIN_MUSIC_FADE_SECONDS = 1.5;
    private static final double WIN_MUSIC_START_DB = -30;

    private static boolean throwing;
    private static boolean previewing;
    private static boolean maxMusic;
    private static boolean winMusicNext;
    private static long flashAt = -1;
    private static long whiteAt = -1;
    private static long arrivedAt = -1;
    private static long fadeAt = -1;
    private static WeakReference<ClientLevel> levelAtNext = new WeakReference<>(null);
    private static @Nullable Vec3 posAtNext;
    private static SvRaidWin.@Nullable Rewards shownRewards;
    private static @Nullable ResultMusic resultMusic;

    public static void register() {
        Packets.setClientHandler(SvRaidWin.CatchPacket.TYPE, payload -> {
            if (!payload.canThrow()) return;
            throwing = true;
            RaidCamera.releaseView();
            if (SvRaidFxClient.hasWonOutside()) RaidCamera.switchToFirstPerson();
            SvRaidFxClient.faceBoss();
        });

        Packets.setClientHandler(SvRaidWin.Rewards.TYPE, payload -> {
            throwing = false;
            MaxCatchClient.onRewardsShown();
            TeraCatchClient.onRewards();
            RaidCamera.releaseView();
            if (shownRewards == null && !payload.preview() && SvRaidDensClient.isMax()) startMaxMusic(payload.caught());
            shownRewards = payload;
            Minecraft.getInstance().setScreen(createScreen(payload));
        });

        LeftWorld.onLeave(SvRaidWinClient::clear);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        MaxCatchClient.register();
        TeraCatchClient.init();
    }

    private static RaidRewardsScreen createScreen(SvRaidWin.Rewards rewards) {
        boolean isMax;
        if (rewards.preview()) isMax = MaxRaids.STELLAR.equalsIgnoreCase(rewards.tera());
        else isMax = SvRaidDensClient.isMax();
        return new RaidRewardsScreen(rewards.name(), rewards.stars(), rewards.tera(), rewards.items(), rewards.preview(), rewards.caught(),
                rewards.species(), rewards.aspects(), isMax);
    }

    public static boolean isShowing() { return shownRewards != null; }
    static boolean isThrowing() { return throwing && SvRaidFxClient.isInDen(); }
    public static boolean isFlashing() { return flashAt >= 0; }
    static void previewFlash() { leaveRewards(true); }

    public static void leaveRewards(boolean isPreview) {
        if (isFlashing()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!isPreview && shownRewards != null && shownRewards.tera().equals(MegaDens.MAP_CARD) && !RaidUtils.isRaidDimension(mc.level)) {
            clear();
            SvRaidFxClient.clearAll();
            mc.setScreen(null);
            sendNext();
            return;
        }
        stopResultMusic();
        winMusicNext = false;
        shownRewards = null;
        flashAt = System.nanoTime();
        previewing = isPreview;
    }

    private static void sendNext() {
        if (PacketsClient.canSend(SvRaidWin.NextPacket.TYPE)) PacketDistributor.sendToServer(new SvRaidWin.NextPacket());
    }

    private static double secondsSince(long time) { return (System.nanoTime() - time) / 1e9; }

    private static void tick(Minecraft mc) {
        if (winMusicNext) {
            winMusicNext = false;
            RaidMusic.playScene(SvRaidIntroClient.MAX_WIN_MUSIC, WIN_MUSIC_FADE_SECONDS, WIN_MUSIC_START_DB);
        }
        if (throwing && !SvRaidFxClient.isInDen()) throwing = false;
        boolean wasClosed = shownRewards != null && !isFlashing() && mc.screen == null && mc.level != null;
        if (wasClosed) mc.setScreen(createScreen(shownRewards));

        if (!isFlashing()) return;
        if (whiteAt < 0) {
            if (secondsSince(flashAt) < WHITE_IN_SECONDS) return;
            whiteAt = System.nanoTime();
            levelAtNext = new WeakReference<>(mc.level);
            posAtNext = mc.player == null ? null : mc.player.position();
            if (mc.screen instanceof RaidRewardsScreen) mc.setScreen(null);
            if (!previewing) SvRaidFxClient.clearAll();
            sendNext();
            if (previewing) arrivedAt = System.nanoTime();
        } else if (arrivedAt < 0) {
            boolean moved = mc.level != levelAtNext.get()
                    || mc.player != null && posAtNext != null && mc.player.position().distanceTo(posAtNext) > ARRIVED_DISTANCE;
            boolean loading = mc.screen instanceof LevelLoadingScreen || mc.screen instanceof ReceivingLevelScreen;
            if (moved && !loading || secondsSince(whiteAt) > MAX_WHITE_SECONDS) arrivedAt = System.nanoTime();
        } else {
            if (fadeAt < 0 && secondsSince(arrivedAt) >= SETTLE_SECONDS) fadeAt = System.nanoTime();
            if (fadeAt >= 0 && secondsSince(fadeAt) >= WHITE_OUT_SECONDS) clear();
        }
    }

    public static void drawFlash(GuiGraphics graphics) {
        SvRaidFxClient.drawReviveTimer(graphics);
        if (!isFlashing()) return;
        graphics.flush();
        double white;
        if (whiteAt < 0) white = TeraCatchPlan.smooth(secondsSince(flashAt) / WHITE_IN_SECONDS);
        else if (fadeAt < 0) white = 1;
        else white = 1 - TeraCatchPlan.smooth(secondsSince(fadeAt) / WHITE_OUT_SECONDS);
        int alpha = (int) Math.round(255 * white);
        if (alpha > 0) graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | 0xFFFFFF);
    }

    public static void playResultMusic() {
        if (SvRaidDensClient.isMax() && (maxMusic || shownRewards != null && shownRewards.preview())) return;
        Minecraft mc = Minecraft.getInstance();
        if (resultMusic != null && (mc.getSoundManager().isActive(resultMusic) || System.nanoTime() < resultMusic.startsAt)) return;
        RaidMusic.stop();
        BattleMusicController.INSTANCE.endMusic();
        double delaySeconds = MegaDefeatClient.getStoneTuneSeconds();
        resultMusic = new ResultMusic(delaySeconds);
        if (delaySeconds > 0) mc.getSoundManager().playDelayed(resultMusic, (int) Math.round(delaySeconds * 20));
        else mc.getSoundManager().play(resultMusic);
    }

    private static void startMaxMusic(boolean caught) {
        maxMusic = true;
        if (caught) {
            RaidMusic.stop();
            BattleMusicController.INSTANCE.endMusic();
            winMusicNext = true;
        } else if (!RaidMusic.shouldKeep(SvRaidIntroClient.MAX_GET_MUSIC)) RaidMusic.playScene(SvRaidIntroClient.MAX_GET_MUSIC);
    }

    static void stopResultMusic() { if (resultMusic != null) resultMusic.fadeOut(); }

    private static final class ResultMusic extends AbstractTickableSoundInstance {
        private final long startsAt;
        private double fadeStart = -1;

        ResultMusic(double delaySeconds) {
            super(SoundEvent.createVariableRangeEvent(SvRaidIntroClient.RESULT_MUSIC), SoundSource.MUSIC,
                    SoundInstance.createUnseededRandom());
            startsAt = System.nanoTime() + (long) (delaySeconds * 1e9);
            looping = false;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 1f;
        }

        void fadeOut() { if (fadeStart < 0) fadeStart = Math.max(0, secondsSince(startsAt)); }
        @Override public boolean canPlaySound() { return fadeStart != 0; }

        @Override
        public void tick() {
            double seconds = secondsSince(startsAt);
            if (fadeStart < 0 && seconds >= RESULT_MUSIC_SECONDS) fadeStart = RESULT_MUSIC_SECONDS;
            if (fadeStart < 0) return;
            double fade = (seconds - fadeStart) / RESULT_FADE_SECONDS;
            if (fade >= 1) stop();
            else volume = (float) Math.max(0.001, 1 - fade);
        }
    }

    private static void clear() {
        stopResultMusic();
        throwing = maxMusic = winMusicNext = false;
        shownRewards = null;
        flashAt = whiteAt = arrivedAt = fadeAt = -1;
        levelAtNext = new WeakReference<>(null);
        posAtNext = null;
    }
}
