package dev.raiddenplus.battle;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.mixin.*;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.look.LoopStream;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.locks.LockSupport;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

// Takes over from Cobblemon's battle music so a theme can carry on from the intro into the battle
public final class RaidMusic {
    private static final Map<ResourceLocation, LoopStream.Loop> LOOPS = Map.of(
            RaidDenPlus.id("sounds/battle/sv_raid.ogg"), new LoopStream.Loop(376471, 5872941, 2400, 48000),
            RaidDenPlus.id("sounds/battle/sv_raid_result.ogg"), new LoopStream.Loop(960000, 1170732, 2400, 48000),
            RaidDenPlus.id("sounds/battle/max_raid.ogg"), new LoopStream.Loop(1297185, 3606419, 2205, 44100),
            RaidDenPlus.id("sounds/battle/max_raid_get.ogg"), new LoopStream.Loop(1345050, 1609650, 2205, 44100),
            RaidDenPlus.id("sounds/battle/max_raid_win.ogg"), new LoopStream.Loop(65333, 588000, 2205, 44100),
            RaidDenPlus.id("sounds/battle/mega_raid.ogg"), new LoopStream.Loop(1053257, 7311499, 2400, 48000),
            RaidDenPlus.id("sounds/battle/mega_raid_win.ogg"), new LoopStream.Loop(276381, 300381, 480, 48000));
    private static final double DEFAULT_BATTLE_START = 13.0;
    private static final double NO_BATTLE_SECONDS = 10.0;
    private static final double KEEP_SECONDS = 5.0;
    private static final double START_TIMEOUT = 1.0;
    private static final double RESUME_FADE_SECONDS = 1.0;
    private static final double RESUME_DECIBELS = -24;

    public record Opening(ResourceLocation file, long startFrame, long requestedAt) {}

    public interface ChannelStart {
        long raid_den_plus$playedAt();
    }

    private static @Nullable ResourceLocation currentTheme, clockTheme;
    // A theme picks up where it would be if it had never stopped
    private static long clockStart;
    private static long resumedStart;
    private static boolean hasSeenBattle;
    private static boolean skipsIntro;
    private static boolean isScene;
    private static boolean isLevelChanging;
    private static double sceneBattleStart;
    private static @Nullable BattleMusicInstance fadingIn, fadingOut, fightMusic;
    private static double fadeInSeconds;
    private static double fadeInDecibels;
    private static double fadeOutSeconds;
    private static volatile @Nullable Opening opening;

    private static long requestedAt;
    private static volatile long playedAt;
    private static volatile @Nullable Object watchedChannel;
    private static volatile int lastRequest;

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        if (DevBuild.isDevBuild()) DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("stall")
                .then(ClientCommandManager.argument("seconds", DoubleArgumentType.doubleArg(0.1, 30)).executes(command -> {
                    long endTime = System.nanoTime() + Math.round(DoubleArgumentType.getDouble(command, "seconds") * 1e9);
                    while (System.nanoTime() < endTime) LockSupport.parkNanos(endTime - System.nanoTime());
                    return 1;
                }))));
    }

    private static SoundManager getSoundManager() { return Minecraft.getInstance().getSoundManager(); }
    private static BattleMusicController getController() { return BattleMusicController.INSTANCE; }
    private static float toVolume(double decibels) { return (float) Math.pow(10, decibels / 20); }

    private static void setVolume(BattleMusicInstance music, float volume) {
        ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume(volume);
    }

    private static boolean isPlaying(@Nullable BattleMusicInstance music) {
        return music != null && music == getController().getMusic() && !music.isFading() && getSoundManager().isActive(music);
    }

    public static @Nullable LoopStream.Loop getLoop(ResourceLocation file) { return LOOPS.get(file); }

    public static @Nullable Opening takeOpening(ResourceLocation file) {
        Opening taken = opening;
        opening = null;
        if (taken != null && taken.file.equals(file)) return taken;
        return null;
    }

    public static void playScene(ResourceLocation sound) {
        play(sound, 1f, false);
        isScene = true;
    }

    public static void playScene(ResourceLocation sound, double seconds, double fromDecibels) {
        BattleMusicInstance music = play(sound, toVolume(fromDecibels), false);
        isScene = true;
        if (seconds > 0) startFadeIn(music, seconds, fromDecibels);
    }

    public static void resume(ResourceLocation sound) {
        BattleMusicInstance current = getController().getMusic();
        if (isPlaying(current) && sound.equals(current.getLocation())) return;
        long now = System.nanoTime();
        long start = clockStart;
        ResourceLocation file = getFile(sound);
        LoopStream.Loop loop = file == null ? null : getLoop(file);
        if (loop != null && sound.equals(clockTheme) && now > start) {
            opening = new Opening(file, loop.getFrameAfter(Math.round((now - start) / 1e9 * loop.sampleRate())), now);
            startFadeIn(play(sound, toVolume(RESUME_DECIBELS), false), RESUME_FADE_SECONDS, RESUME_DECIBELS);
            opening = null;
            resumedStart = clockStart = start;
        } else {
            play(sound, 1f, false);
        }
        skipsIntro = hasSeenBattle = true;
    }

    public static void forgetClock() { clockTheme = null; }
    public static void playFight(ResourceLocation sound) { startFight(sound, false); }

    public static void switchFight(ResourceLocation sound, double seconds) {
        BattleMusicInstance previous = fightMusic;
        boolean keepsPrevious = isPlaying(previous);
        startFight(sound, keepsPrevious);
        if (!keepsPrevious) return;
        fadingOut = previous;
        fadeOutSeconds = Math.max(0.05, seconds);
    }

    private static void startFight(ResourceLocation sound, boolean keepsPrevious) {
        fightMusic = play(sound, 1f, keepsPrevious);
        skipsIntro = hasSeenBattle = true;
    }

    public static void endFight(double seconds) {
        BattleMusicInstance music = fightMusic;
        if (music == null) return;
        currentTheme = null;
        stopFadingOut();
        if (music != getController().getMusic() || music.isFading()) return;
        ((BattleMusicFadeAccessor) (Object) music).raid_den_plus$setFadeTime(Math.max(1, seconds * 20));
        music.setFade();
    }

    public static void stop() {
        if (currentTheme == null) return;
        getController().endMusic();
        currentTheme = null;
        isScene = false;
    }

    public static boolean isFightPlaying(ResourceLocation sound) {
        BattleMusicInstance music = fightMusic;
        return isPlaying(music) && sound.equals(music.getLocation());
    }

    public static double getStartDelay() {
        if (playedAt == 0) return 0;
        return (playedAt - requestedAt) / 1e9;
    }
    public static void setLevelChanging(boolean isChanging) { isLevelChanging = isChanging; }

    public static @Nullable SoundInstance getCarriedMusic() {
        if (isLevelChanging && fightMusic == getController().getMusic()) return fightMusic;
        return null;
    }

    private static @Nullable ResourceLocation getFile(ResourceLocation sound) {
        var events = getSoundManager().getSoundEvent(sound);
        if (events == null) return null;
        return events.getSound(RandomSource.create()).getPath();
    }

    private static BattleMusicInstance play(ResourceLocation sound, float volume, boolean keepsPrevious) {
        fadingIn = null;
        stopFadingOut();
        fightMusic = null;
        currentTheme = clockTheme = sound;
        requestedAt = clockStart = System.nanoTime();
        playedAt = resumedStart = 0;
        watchedChannel = null;
        int request = ++lastRequest;
        hasSeenBattle = skipsIntro = isScene = false;
        sceneBattleStart = Double.POSITIVE_INFINITY;
        BattleMusicInstance music = new BattleMusicInstance(SoundEvent.createVariableRangeEvent(sound), 1f, 1f);
        if (volume != 1f) setVolume(music, volume);
        if (keepsPrevious) {
            BattleMusicControllerAccessor.raid_den_plus$setMusic(music);
            getSoundManager().play(music);
        } else {
            BattleMusicInstance previous = getController().getMusic();
            if (getSoundManager().isActive(previous)) getSoundManager().stop(previous);
            getController().initializeMusic(music);
        }

        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) getSoundManager()).raid_den_plus$soundEngine())
                .raid_den_plus$channels().get(music);
        if (handle != null) {
            handle.execute(channel -> {
                if (request != lastRequest) return;
                watchedChannel = channel;
                onChannelPlayed(channel, ((ChannelStart) channel).raid_den_plus$playedAt());
            });
        }
        return music;
    }

    public static void onChannelPlayed(Object channel, long startedAt) {
        if (channel == watchedChannel && playedAt == 0 && startedAt >= requestedAt && startedAt - requestedAt <= START_TIMEOUT * 1e9) {
            playedAt = startedAt;
        }
    }

    private static void startFadeIn(BattleMusicInstance music, double seconds, double fromDecibels) {
        fadingIn = music;
        fadeInSeconds = seconds;
        fadeInDecibels = fromDecibels;
    }

    private static void updateFadeIn() {
        BattleMusicInstance music = fadingIn;
        if (music == null) return;
        boolean isOver = music != getController().getMusic() || music.isFading() || music.isStopped();
        double progress = smooth(getSecondsSincePlayed() / fadeInSeconds);
        if (!isOver) setVolume(music, progress >= 1 ? 1f : toVolume(fadeInDecibels * (1 - progress)));
        if (isOver || progress >= 1) fadingIn = null;
    }

    private static void updateFadeOut() {
        BattleMusicInstance music = fadingOut;
        if (music == null) return;
        boolean hasStarted = playedAt != 0 || (System.nanoTime() - requestedAt) / 1e9 > START_TIMEOUT;
        double volume = hasStarted ? 1 - getThemeSeconds() / fadeOutSeconds : 1;
        if (volume > 0) setVolume(music, (float) Math.min(1, volume));
        else stopFadingOut();
    }

    private static void stopFadingOut() {
        if (fadingOut != null) getSoundManager().stop(fadingOut);
        fadingOut = null;
    }

    private static double getBattleStart() {
        if (isScene) return sceneBattleStart;
        return skipsIntro ? 0 : DEFAULT_BATTLE_START;
    }

    public static void setSceneBattleStart(double seconds) { if (isScene) sceneBattleStart = seconds; }

    public static boolean canChoose(boolean mustChoose) {
        return mustChoose && (currentTheme == null || getThemeSeconds() >= getBattleStart());
    }

    private static double getSecondsSincePlayed() {
        return (System.nanoTime() - (playedAt != 0 ? playedAt : requestedAt)) / 1e9;
    }

    private static long getThemeStart() {
        if (resumedStart != 0) return resumedStart;
        return playedAt != 0 ? playedAt : requestedAt;
    }

    public static double getThemeSeconds() { return (System.nanoTime() - getThemeStart()) / 1e9; }

    public static boolean shouldKeep(@Nullable ResourceLocation music) {
        return currentTheme != null && currentTheme.equals(music) && getSoundManager().isActive(getController().getMusic());
    }

    private static void tick() {
        updateFadeOut();
        if (currentTheme == null) {
            fadingIn = null;
            return;
        }
        if (currentTheme.equals(clockTheme)) clockStart = getThemeStart();
        updateFadeIn();
        if (CobblemonClient.INSTANCE.getBattle() != null) hasSeenBattle = true;
        if (!hasSeenBattle && getThemeSeconds() > getBattleStart() + NO_BATTLE_SECONDS) {
            stop();
        } else if (hasSeenBattle && (skipsIntro ? getSecondsSincePlayed() : getThemeSeconds()) > getBattleStart() + KEEP_SECONDS) {
            currentTheme = null;
            isScene = false;
        }
    }
}
