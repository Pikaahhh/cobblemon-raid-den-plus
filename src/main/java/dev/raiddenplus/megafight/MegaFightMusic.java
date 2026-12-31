package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battle.mixin.SoundManagerAccessor;
import dev.raiddenplus.look.LoopStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

final class MegaFightMusic {
    static final ResourceLocation THEME = RaidDenPlus.id("battle.mega_raid");
    static final ResourceLocation WIN_THEME = RaidDenPlus.id("battle.mega_raid_win");
    static final double STONE_TUNE_SECONDS = 5.1;
    private static final double BEAT_SECONDS = 60 / 190.0;
    private static final double BEAT_TOLERANCE = 0.025;
    private static final double INTRO_SECONDS;
    private static final double LOOP_SECONDS;
    private static final double WIN_THEME_SECONDS;

    static {
        LoopStream.Loop theme = RaidMusic.getLoop(RaidDenPlus.id("sounds/battle/mega_raid.ogg"));
        LoopStream.Loop win = RaidMusic.getLoop(RaidDenPlus.id("sounds/battle/mega_raid_win.ogg"));
        INTRO_SECONDS = theme.startFrame() / (double) theme.sampleRate();
        LOOP_SECONDS = (theme.endFrame() - theme.startFrame()) / (double) theme.sampleRate();
        WIN_THEME_SECONDS = win.startFrame() / (double) win.sampleRate();
    }

    private enum Phase {
        OFF, FIGHT, WIN_NEXT, WIN
    }

    private static Phase phase = Phase.OFF;
    private static int silentTicks;
    private static int stopDelay;
    private static double winBeat;
    private static double startDelay;
    private static long pausedNanos;
    private static long lastTickNanos;

    private MegaFightMusic() {}

    static void start() {
        stopDelay = 0;
        if (phase == Phase.FIGHT) return;
        play();
        phase = Phase.FIGHT;
    }

    private static void play() {
        pausedNanos = 0;
        silentTicks = 0;
        RaidMusic.playFight(THEME);
    }

    static void startWinTheme() {
        if (phase != Phase.FIGHT) return;
        phase = Phase.WIN_NEXT;
        double themeSeconds = getThemeSeconds();
        winBeat = nextBeat(themeSeconds);
        startDelay = RaidMusic.getStartDelay();
        if (winBeat - startDelay < themeSeconds - BEAT_TOLERANCE) winBeat = nextBeat(winBeat + BEAT_TOLERANCE);
    }

    // The intro doesn't end on a beat so count the loop from its own start
    private static double nextBeat(double themeSeconds) {
        themeSeconds = Math.max(0, themeSeconds);
        double loopStart;
        if (themeSeconds < INTRO_SECONDS) loopStart = 0;
        else loopStart = INTRO_SECONDS + Math.floor((themeSeconds - INTRO_SECONDS) / LOOP_SECONDS) * LOOP_SECONDS;
        return loopStart + Math.min(themeSeconds < INTRO_SECONDS ? INTRO_SECONDS : LOOP_SECONDS,
                Math.ceil((themeSeconds - loopStart) / BEAT_SECONDS - 1.0E-6) * BEAT_SECONDS);
    }

    static void playStoneTune() { playOnce("battle.mega_stone"); }
    static void playStoneFormsTune() { playOnce("battle.mega_stone_forms"); }

    private static void playOnce(String tune) {
        fadeOut(0.5);
        SoundInstance music = new SimpleSoundInstance(RaidDenPlus.id(tune), SoundSource.MUSIC, 1f, 1f,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        ((SoundManagerAccessor) Minecraft.getInstance().getSoundManager()).raid_den_plus$soundEngine().play(music);
    }

    // Waits half a second because the scene after the fight can still take over
    static void stopSoon() { if (phase == Phase.FIGHT) stopDelay = 10; }
    static void onLeave() { if (phase != Phase.OFF) fadeOut(2); }

    private static void fadeOut(double fadeSeconds) {
        phase = Phase.OFF;
        RaidMusic.endFight(fadeSeconds);
    }

    private static double getThemeSeconds() { return RaidMusic.getThemeSeconds() - pausedNanos / 1e9; }

    static void tick(Minecraft mc) {
        long now = System.nanoTime();
        if (mc.isPaused()) pausedNanos += now - lastTickNanos;
        lastTickNanos = now;
        if (mc.isPaused()) return;

        switch (phase) {
            case FIGHT -> {
                if (stopDelay > 0 && --stopDelay == 0 && !MegaDefeatClient.isActive()) fadeOut(2);
                else if (RaidMusic.isFightPlaying(THEME) || !isMusicAudible(mc)) silentTicks = 0;
                else if (++silentTicks >= 20) play();
            }
            case WIN_NEXT -> {
                if (RaidMusic.isFightPlaying(THEME) && getThemeSeconds() + BEAT_TOLERANCE < winBeat - startDelay) return;
                phase = Phase.WIN;
                pausedNanos = 0;
                RaidMusic.switchFight(WIN_THEME, 0.5);
            }
            case WIN -> {
                if (!RaidMusic.isFightPlaying(WIN_THEME) || !(getThemeSeconds() < WIN_THEME_SECONDS)) fadeOut(0.1);
            }
            case OFF -> {
            }
        }
    }

    private static boolean isMusicAudible(Minecraft mc) {
        return mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0 && mc.options.getSoundSourceVolume(SoundSource.MUSIC) > 0;
    }
}
