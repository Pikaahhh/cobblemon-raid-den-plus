package dev.raiddenplus.battle;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.mixin.BattleMusicControllerAccessor;
import dev.raiddenplus.battle.mixin.BattleMusicFadeAccessor;
import dev.raiddenplus.battle.mixin.SoundEngineAccessor;
import dev.raiddenplus.battle.mixin.SoundManagerAccessor;
import dev.raiddenplus.battle.mixin.SoundVolumeAccessor;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.look.LoopStream;
import dev.raiddenplus.look.MusicStall;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

/** Plays a raid theme through Cobblemon's battle music so it carries on into the battle: a battle music packet for the same theme doesn't
 * restart it. */
public final class RaidMusic {
    private static final double HOLD = 13.0;
    private static final double NO_BATTLE = 10.0;
    private static final Map<ResourceLocation, LoopStream.Loop> LOOPS = Map.of(RaidDenPlus.id("sounds/battle/sv_raid.ogg"),
            new LoopStream.Loop(376471, 5872941, 2400, 48000), RaidDenPlus.id("sounds/battle/sv_raid_result.ogg"),
            new LoopStream.Loop(960000, 1170732, 2400, 48000), RaidDenPlus.id("sounds/battle/max_raid.ogg"),
            new LoopStream.Loop(1297185, 3606419, 2205, 44100), RaidDenPlus.id("sounds/battle/max_raid_get.ogg"),
            new LoopStream.Loop(1345050, 1609650, 2205, 44100), RaidDenPlus.id("sounds/battle/max_raid_win.ogg"),
            new LoopStream.Loop(65333, 588000, 2205, 44100), RaidDenPlus.id("sounds/battle/mega_raid.ogg"),
            new LoopStream.Loop(1053257, 7311499, 2400, 48000), RaidDenPlus.id("sounds/battle/mega_raid_win.ogg"),
            new LoopStream.Loop(276381, 300381, 480, 48000));
    private static final double KEEP_AFTER = 5.0;
    private static final double NOT_PLAYING = 1.0;

    private static long requested;
    private static volatile long playedAt;
    @Nullable
    private static volatile Object watched;
    private static volatile int generation;
    private static boolean startLogged, freeLogged, choiceLogged;
    @Nullable
    private static ResourceLocation theme;
    private static boolean battleSeen;
    private static boolean resumed;
    private static boolean scene;
    private static double sceneHold = Double.NaN;
    @Nullable
    private static BattleMusicInstance playing, fading;
    private static double fadeSeconds, fadeFromDb;
    @Nullable
    private static ResourceLocation clockTheme;
    private static long clockZero;
    private static long resumedZero;
    private static final double RESUME_FADE = 1.0;
    private static final double RESUME_DB = -24;
    @Nullable
    private static volatile Opening opening;

    public record Opening(ResourceLocation file, long frame, long asked) {
    }

    @Nullable
    private static BattleMusicInstance leaving;
    private static double leavingSeconds;
    @Nullable
    private static BattleMusicInstance carried;
    private static boolean levelChanging;

    private RaidMusic() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("stall")
                .then(ClientCommandManager.argument("seconds", DoubleArgumentType.doubleArg(0.1, 30)).executes(c -> {
                    long until = System.nanoTime() + Math.round(DoubleArgumentType.getDouble(c, "seconds") * 1e9);
                    while (System.nanoTime() < until) {
                        LockSupport.parkNanos(until - System.nanoTime());
                    }
                    return 1;
                }))));
    }

    public static @Nullable LoopStream.Loop loop(ResourceLocation file) {
        return LOOPS.get(file);
    }

    public static @Nullable Opening opening(ResourceLocation file) {
        Opening at = opening;
        opening = null;
        return at != null && at.file().equals(file) ? at : null;
    }

    private static double hold() {
        if (scene) return Double.isNaN(sceneHold) ? Double.POSITIVE_INFINITY : sceneHold;
        if (resumed) return 0;
        return HOLD;
    }

    public static void play(ResourceLocation sound) {
        play(sound, 1f);
    }

    public static void resume(ResourceLocation sound) {
        BattleMusicInstance now = BattleMusicController.INSTANCE.getMusic();
        if (now != null && sound.equals(now.getLocation()) && !now.isFading() && Minecraft.getInstance().getSoundManager().isActive(now))
            return;
        long at = System.nanoTime();
        long zero = clockZero;
        ResourceLocation file = file(sound);
        LoopStream.Loop loop = file == null ? null : loop(file);
        if (loop != null && sound.equals(clockTheme) && at > zero) {
            long frame = MusicStall.frameAt(Math.round((at - zero) / 1e9 * loop.rate()), loop.start(), loop.end());
            opening = new Opening(file, frame, at);
            play(sound, (float) Math.pow(10, RESUME_DB / 20));
            opening = null;
            resumedZero = clockZero = zero;
            fading = playing;
            fadeSeconds = RESUME_FADE;
            fadeFromDb = RESUME_DB;
            RaidDenPlus.LOGGER.debug("{} resumes {} s into its file", sound,
                    String.format(Locale.ROOT, "%.3f", frame / (double) loop.rate()));
        } else {
            play(sound, 1f);
        }
        resumed = true;
        battleSeen = true;
        RaidDenPlus.LOGGER.debug("Raid theme {} started again mid-battle, nothing held", sound);
    }

    public static void playFight(ResourceLocation sound) {
        fight(sound, false);
    }

    public static void next(ResourceLocation sound, double seconds) {
        BattleMusicInstance before = carried;
        boolean under = before != null && before == BattleMusicController.INSTANCE.getMusic() && !before.isFading()
                && Minecraft.getInstance().getSoundManager().isActive(before);
        fight(sound, under);
        if (!under) return;
        leaving = before;
        leavingSeconds = Math.max(0.05, seconds);
    }

    private static void fight(ResourceLocation sound, boolean under) {
        play(sound, 1f, under);
        resumed = true;
        battleSeen = true;
        carried = playing;
    }

    public static void end(double seconds) {
        BattleMusicInstance music = carried;
        if (music == null) return;
        theme = null;
        if (leaving != null) Minecraft.getInstance().getSoundManager().stop(leaving);
        leaving = null;
        if (music != BattleMusicController.INSTANCE.getMusic() || music.isFading()) return;
        ((BattleMusicFadeAccessor) (Object) music).raid_den_plus$setFadeTime(Math.max(1, seconds * 20));
        music.setFade();
        RaidDenPlus.LOGGER.debug("{} fades out over {} s, {} s into it", music.getLocation(), seconds, s3(System.nanoTime()));
    }

    public static boolean fightPlays(ResourceLocation sound) {
        BattleMusicInstance music = carried;
        return music != null && music == BattleMusicController.INSTANCE.getMusic() && !music.isFading() && sound.equals(music.getLocation())
                && Minecraft.getInstance().getSoundManager().isActive(music);
    }

    public static double at() {
        return seconds();
    }

    public static double startDelay() {
        return playedAt == 0 ? 0 : (playedAt - requested) / 1e9;
    }

    public static void levelChanging(boolean now) {
        levelChanging = now;
    }

    public static @Nullable SoundInstance carried() {
        return levelChanging && carried == BattleMusicController.INSTANCE.getMusic() ? carried : null;
    }

    private static void leave() {
        BattleMusicInstance music = leaving;
        if (music == null) return;
        boolean sounding = playedAt != 0 || (System.nanoTime() - requested) / 1e9 > NOT_PLAYING;
        double left = sounding ? 1 - seconds() / leavingSeconds : 1;
        if (left > 0) {
            ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume((float) Math.min(1, left));
            return;
        }
        Minecraft.getInstance().getSoundManager().stop(music);
        leaving = null;
    }

    private static @Nullable ResourceLocation file(ResourceLocation sound) {
        var events = Minecraft.getInstance().getSoundManager().getSoundEvent(sound);
        return events == null ? null : events.getSound(RandomSource.create()).getPath();
    }

    public static void forgetClock() {
        clockTheme = null;
    }

    private static void play(ResourceLocation sound, float volume) {
        play(sound, volume, false);
    }

    private static void play(ResourceLocation sound, float volume, boolean under) {
        fading = null;
        if (leaving != null) Minecraft.getInstance().getSoundManager().stop(leaving);
        leaving = null;
        carried = null;
        theme = sound;
        requested = System.nanoTime();
        playedAt = 0;
        watched = null;
        int request = ++generation;
        startLogged = freeLogged = choiceLogged = false;
        battleSeen = false;
        resumed = false;
        scene = false;
        sceneHold = Double.NaN;
        clockTheme = sound;
        clockZero = requested;
        resumedZero = 0;
        BattleMusicInstance music = new BattleMusicInstance(SoundEvent.createVariableRangeEvent(sound), 1f, 1f);
        if (volume != 1f) ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume(volume);
        playing = music;
        BattleMusicInstance before = BattleMusicController.INSTANCE.getMusic();
        if (!under && Minecraft.getInstance().getSoundManager().isActive(before)) {
            RaidDenPlus.LOGGER.debug("{} was still playing, stopped for {}", before.getLocation(), sound);
            Minecraft.getInstance().getSoundManager().stop(before);
        }
        if (under) {
            BattleMusicControllerAccessor.raid_den_plus$setMusic(music);
            Minecraft.getInstance().getSoundManager().play(music);
        } else {
            BattleMusicController.INSTANCE.initializeMusic(music);
        }
        RaidDenPlus.LOGGER.debug("Theme {} requested (battle mark {})", sound, markText());
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) Minecraft.getInstance().getSoundManager())
                .raid_den_plus$soundEngine()).raid_den_plus$channels().get(music);
        if (handle == null) {
            startLogged = true;
            RaidDenPlus.LOGGER.debug("Sound engine didn't start {} (master or music volume 0?), timing from the request", sound);
            return;
        }
        long asked = requested;
        handle.execute(channel -> {
            if (request != generation) return;
            watched = channel;
            long at = ((ChannelStart) channel).raid_den_plus$playedAt();
            if (at >= asked && at - asked <= NOT_PLAYING * 1e9) playedAt = at;
        });
    }

    public static void channelPlayed(Object channel, long at) {
        if (channel == watched && playedAt == 0 && at >= requested && at - requested <= NOT_PLAYING * 1e9) playedAt = at;
    }

    public interface ChannelStart {
        long raid_den_plus$playedAt();
    }

    public static void playScene(ResourceLocation sound) {
        play(sound);
        scene = true;
    }

    public static void playScene(ResourceLocation sound, double seconds, double fromDb) {
        play(sound, (float) Math.pow(10, fromDb / 20));
        scene = true;
        if (seconds > 0) {
            fading = playing;
            fadeSeconds = seconds;
            fadeFromDb = fromDb;
            RaidDenPlus.LOGGER.debug("{} fades in from {} dB over {} s", sound, fromDb, seconds);
        }
    }

    private static void fade() {
        BattleMusicInstance music = fading;
        if (music == null) return;
        if (music != BattleMusicController.INSTANCE.getMusic() || music.isFading() || music.isStopped()) {
            fading = null;
            return;
        }
        double w = Math.max(0, Math.min(1, sincePlayed() / fadeSeconds));
        w = w * w * (3 - 2 * w);
        float volume = w >= 1 ? 1f : (float) Math.pow(10, fadeFromDb * (1 - w) / 20);
        ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume(volume);
        if (w >= 1) {
            fading = null;
            RaidDenPlus.LOGGER.debug("{} faded in, {} s into it", theme, s3(System.nanoTime()));
        }
    }

    public static void battleAt(double seconds) {
        if (scene) sceneHold = seconds;
    }

    public static void stop() {
        if (theme == null) return;
        BattleMusicController.INSTANCE.endMusic();
        theme = null;
        scene = false;
    }

    private static long zero() {
        if (resumedZero != 0) return resumedZero;
        long at = playedAt;
        return at != 0 ? at : requested;
    }

    private static double sincePlayed() {
        long at = playedAt;
        return (System.nanoTime() - (at != 0 ? at : requested)) / 1e9;
    }

    private static double seconds() {
        return (System.nanoTime() - zero()) / 1e9;
    }

    private static long markNanos() {
        double hold = hold();
        return Double.isInfinite(hold) ? Long.MAX_VALUE : zero() + Math.round(hold * 1e9);
    }

    private static boolean holding() {
        return theme != null && seconds() < hold();
    }

    public static boolean choice(boolean mustChoose) {
        boolean hold = holding();
        if (theme != null && !hold) {
            long now = System.nanoTime();
            if (!freeLogged) {
                freeLogged = true;
                sync("battle actions free (first battle frame past the hold)", now, true);
            }
            if (mustChoose && !choiceLogged) {
                choiceLogged = true;
                sync("action choice shown", now, true);
            }
        }
        return mustChoose && !hold;
    }

    private static void sync(String what, long at, boolean withMark) {
        if (theme == null || !RaidDenPlus.LOGGER.isDebugEnabled()) return;
        long mark = markNanos();
        String off = withMark && mark != Long.MAX_VALUE
                ? String.format(Locale.ROOT, " (battle mark %s, %+d ms)", markText(), Math.round((at - mark) / 1e6))
                : "";
        RaidDenPlus.LOGGER.debug("{} at {} ms, {} s into the theme{}", what, Math.round((at - requested) / 1e6), s3(at), off);
    }

    private static String s3(long at) {
        return String.format(Locale.ROOT, "%.3f", (at - zero()) / 1e9);
    }

    private static String markText() {
        double hold = hold();
        return Double.isInfinite(hold) ? "not set yet" : String.format(Locale.ROOT, "%.3f s", hold);
    }

    public static boolean keeps(@Nullable ResourceLocation music) {
        return theme != null && theme.equals(music)
                && Minecraft.getInstance().getSoundManager().isActive(BattleMusicController.INSTANCE.getMusic());
    }

    private static void tick() {
        leave();
        if (theme == null) {
            fading = null;
            return;
        }
        if (theme.equals(clockTheme)) clockZero = zero();
        fade();
        long played = playedAt;
        if (!startLogged && played != 0) {
            startLogged = true;
            RaidDenPlus.LOGGER.debug("Theme playing {} ms after its request, timing from here", Math.round((played - requested) / 1e6));
        } else if (!startLogged && (System.nanoTime() - requested) / 1e9 > NOT_PLAYING) {
            startLogged = true;
            RaidDenPlus.LOGGER.debug("No channel start seen for {} within {} s, timing from the request", theme, NOT_PLAYING);
        }
        if (CobblemonClient.INSTANCE.getBattle() != null) battleSeen = true;
        double at = seconds();
        if (!battleSeen && at > hold() + NO_BATTLE) {
            BattleMusicController.INSTANCE.endMusic();
            theme = null;
            scene = false;
        } else if (battleSeen && (resumed ? sincePlayed() : at) > hold() + KEEP_AFTER) {
            theme = null;
            scene = false;
        }
    }
}
