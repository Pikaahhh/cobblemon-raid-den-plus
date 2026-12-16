package dev.raiddenplus.battle;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.client.sound.instances.BattleMusicInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.mixin.SoundEngineAccessor;
import dev.raiddenplus.battle.mixin.SoundManagerAccessor;
import dev.raiddenplus.battle.mixin.SoundVolumeAccessor;
import dev.raiddenplus.look.LoopStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

/**
 * Plays a raid theme through Cobblemon's battle music (BattleMusicController) so it carries on into the battle: a battle music packet
 * for the same theme doesn't restart it (BattleMusicKeepMixin, keeps). A cutscene's theme (playScene: the raid intro, win and capture
 * music) starts on the scene's first frame, and the scene sets its battle start (battleAt). Until that many seconds into the theme the
 * battle offers no actions (BattleHoldMixin, choice), so the first choice lands on the scene's beat. A theme started with play holds the
 * actions for HOLD seconds. With no battle by NO_BATTLE seconds past the hold, the theme fades out.
 *
 * <p>Every time here counts from the moment the theme's sound channel really started playing (MusicChannelStartMixin on Channel.play,
 * after the stream is open and its first buffers are decoded), not from the request, because opening the stream takes a noticeable
 * moment. Until that is known, or if the sound engine never starts it (master or music volume at 0), times count from the request.
 *
 * <p>Loops (LOOPS, LoopStream through LoopStreamMixin): each raid theme plays its intro once and then only its loop, as the games do.
 * Scarlet and Violet's Tera Raid Battle theme (PLAY_BGM_TI_VS_RAID: a 7.84 s intro, then the loop the game's Wwise data marks, frames
 * 376471 to 5872941 at 48 kHz) and its rewards music (VS_RAID_RESULT: the 20 s fanfare once, then a 4.39 s loop); Sword and Shield's
 * Max Raid Battle theme, its capture music and its win fanfare.
 */
public final class RaidMusic {
    private static final double HOLD = 13.0, NO_BATTLE = 10.0;
    private static final Map<ResourceLocation, LoopStream.Loop> LOOPS = Map.of(
            RaidDenPlus.id("sounds/battle/sv_raid.ogg"), new LoopStream.Loop(376471, 5872941, 2400, 48000),
            RaidDenPlus.id("sounds/battle/sv_raid_result.ogg"), new LoopStream.Loop(960000, 1170732, 2400, 48000),
            RaidDenPlus.id("sounds/battle/max_raid.ogg"), new LoopStream.Loop(1297185, 3606419, 2205, 44100),
            RaidDenPlus.id("sounds/battle/max_raid_get.ogg"), new LoopStream.Loop(1345050, 1609650, 2205, 44100),
            RaidDenPlus.id("sounds/battle/max_raid_win.ogg"), new LoopStream.Loop(65333, 588000, 2205, 44100));
    /** How long the theme is still known after the battle starts, so a battle music packet that comes a moment late keeps it too. */
    private static final double KEEP_AFTER = 5.0;
    /** A channel start later than this after the request is ignored, since the clock would jump back; the request time stands. */
    private static final double NOT_PLAYING = 1.0;

    /** nanoTime of the theme's request. */
    private static long requested;
    /** nanoTime its channel started playing (0 if not yet or never), set on the sound thread; the channel watched for it, and which
     *  request it belongs to, so a late callback for an older theme is ignored. */
    private static volatile long playedAt;
    @Nullable private static volatile Object watched;
    private static volatile int generation;
    private static boolean startLogged, freeLogged, choiceLogged;
    @Nullable private static ResourceLocation theme;
    private static boolean battleSeen;
    /** The theme was started again in a battle that is already on (resume): no battle start to wait for, nothing held. */
    private static boolean resumed;
    /** The theme was started by a cutscene (playScene), so its battle start comes from the scene (battleAt) and is unknown until then. */
    private static boolean scene;
    private static double sceneHold = Double.NaN;
    /** The instance play started last, the one being faded in (or null), and its fade. */
    @Nullable private static BattleMusicInstance playing, fading;
    private static double fadeSeconds, fadeFromDb;

    private RaidMusic() {
    }

    /** The client's init. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick());
    }

    /** The loop for a theme's sound file, or null (LoopStreamMixin). */
    public static @Nullable LoopStream.Loop loop(ResourceLocation file) {
        return LOOPS.get(file);
    }

    private static double hold() {
        if (scene) return Double.isNaN(sceneHold) ? Double.POSITIVE_INFINITY : sceneHold;
        if (resumed) return 0;
        return HOLD;
    }

    /** The theme starts now. */
    public static void play(ResourceLocation sound) {
        play(sound, 1f);
    }

    /** The theme started again in a battle that is already on (a raid theme that went quiet mid-raid, a raid battle's music packet
     *  with it off, a refused Run): as play, but with no battle start to hold the move menu for. play's hold is meant for the battle's
     *  first choice; started again mid-battle it would close the move menu that is up (BattleHoldMixin) and leave the shared raid
     *  round waiting on a pick the player can't make. */
    public static void resume(ResourceLocation sound) {
        play(sound, 1f);
        resumed = true;
        battleSeen = true;
        RaidDenPlus.LOGGER.debug("Raid theme {} started again mid-battle, nothing held", sound);
    }

    /** As play, with the instance's volume starting at volume for a scene's fade in. The sound engine skips a sound at volume 0. */
    private static void play(ResourceLocation sound, float volume) {
        fading = null;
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
        BattleMusicInstance music = new BattleMusicInstance(SoundEvent.createVariableRangeEvent(sound), 1f, 1f);
        if (volume != 1f) ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume(volume);
        playing = music;
        // Cobblemon's initializeMusic doesn't stop the music it had, so an earlier theme still playing would double up
        BattleMusicInstance before = BattleMusicController.INSTANCE.getMusic();
        if (Minecraft.getInstance().getSoundManager().isActive(before)) {
            RaidDenPlus.LOGGER.debug("{} was still playing, stopped for {}", before.getLocation(), sound);
            Minecraft.getInstance().getSoundManager().stop(before);
        }
        BattleMusicController.INSTANCE.initializeMusic(music);
        RaidDenPlus.LOGGER.debug("Theme {} requested (battle mark {})", sound, markText());
        // The sound thread stamps Channel.play (MusicChannelStartMixin) once the stream is open and its first buffers are decoded.
        // This callback runs on that thread too, queued before the stream's attach and play.
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) Minecraft.getInstance().getSoundManager()).raid_den_plus$soundEngine())
                .raid_den_plus$channels().get(music);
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

    /** Called from Channel.play on the sound thread (MusicChannelStartMixin). The theme's own channel starting is its clock's zero. */
    public static void channelPlayed(Object channel, long at) {
        if (channel == watched && playedAt == 0 && at >= requested && at - requested <= NOT_PLAYING * 1e9) playedAt = at;
    }

    /** A sound channel that remembers when it was first played (MusicChannelStartMixin on com.mojang.blaze3d.audio.Channel). */
    public interface ChannelStart {
        long raid_den_plus$playedAt();
    }

    /** Starts a cutscene's theme on the scene's first frame. It plays on into the battle with no restart, and battleAt sets its battle
     *  start once the scene knows it. */
    public static void playScene(ResourceLocation sound) {
        play(sound);
        scene = true;
    }

    /** As playScene, fading in from fromDb (decibels, below 0) to full over seconds on the theme's own clock. The fade is smoothstep
     *  eased in decibels so loudness rises evenly, and it sets the instance's volume (BattleMusicInstance is tickable, so the sound
     *  engine copies it to the channel every tick). */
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

    /** One tick of the fade in: sets the instance's volume for where the theme's clock is. */
    private static void fade() {
        BattleMusicInstance music = fading;
        if (music == null) return;
        if (music != BattleMusicController.INSTANCE.getMusic() || music.isFading() || music.isStopped()) {
            fading = null;
            return;
        }
        double w = Math.max(0, Math.min(1, seconds() / fadeSeconds));
        w = w * w * (3 - 2 * w);
        float volume = w >= 1 ? 1f : (float) Math.pow(10, fadeFromDb * (1 - w) / 20);
        ((SoundVolumeAccessor) (Object) music).raid_den_plus$setVolume(volume);
        if (w >= 1) {
            fading = null;
            RaidDenPlus.LOGGER.debug("{} faded in, {} s into it", theme, s3(System.nanoTime()));
        }
    }

    /** The scene's battle starts this many seconds into its theme (counted from playScene). The battle's actions are held until then,
     *  and the theme ends NO_BATTLE seconds later if no battle came. */
    public static void battleAt(double seconds) {
        if (scene) sceneHold = seconds;
    }

    /** Stops the theme now. */
    public static void stop() {
        if (theme == null) return;
        BattleMusicController.INSTANCE.endMusic();
        theme = null;
        scene = false;
    }

    /** The theme's zero: when its channel started playing, or the request until that's known. */
    private static long zero() {
        long at = playedAt;
        return at != 0 ? at : requested;
    }

    private static double seconds() {
        return (System.nanoTime() - zero()) / 1e9;
    }

    /** The nanoTime the playing theme reaches its battle start, or Long.MAX_VALUE when none is set yet (a scene's before battleAt). */
    private static long markNanos() {
        double hold = hold();
        return Double.isInfinite(hold) ? Long.MAX_VALUE : zero() + Math.round(hold * 1e9);
    }

    /** Whether the battle's actions are held back because the theme hasn't reached its battle start. */
    private static boolean holding() {
        return theme != null && seconds() < hold();
    }

    /** Whether the battle screen offers the action choice (BattleHoldMixin, each frame): not while the theme holds it. Logs the first
     *  frame past the hold and the first with a choice to make. */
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

    /** Logs what happened at nanoTime at: milliseconds since the request and seconds into the theme, plus the battle mark and how far
     *  off it is when withMark. */
    private static void sync(String what, long at, boolean withMark) {
        if (theme == null || !RaidDenPlus.LOGGER.isDebugEnabled()) return;
        long mark = markNanos();
        String off = withMark && mark != Long.MAX_VALUE ? String.format(Locale.ROOT, " (battle mark %s, %+d ms)", markText(), Math.round((at - mark) / 1e6)) : "";
        RaidDenPlus.LOGGER.debug("{} at {} ms, {} s into the theme{}", what, Math.round((at - requested) / 1e6), s3(at), off);
    }

    private static String s3(long at) {
        return String.format(Locale.ROOT, "%.3f", (at - zero()) / 1e9);
    }

    private static String markText() {
        double hold = hold();
        return Double.isInfinite(hold) ? "not set yet" : String.format(Locale.ROOT, "%.3f s", hold);
    }

    /** Whether a battle music packet for this sound is the theme already playing, so it should be left alone. */
    public static boolean keeps(@Nullable ResourceLocation music) {
        return theme != null && theme.equals(music) && Minecraft.getInstance().getSoundManager().isActive(BattleMusicController.INSTANCE.getMusic());
    }

    private static void tick() {
        if (theme == null) {
            fading = null;
            return;
        }
        fade();
        long played = playedAt;
        if (!startLogged && played != 0) {
            startLogged = true;
            RaidDenPlus.LOGGER.debug("Theme playing {} ms after its request, timing from here",
                    Math.round((played - requested) / 1e6));
        } else if (!startLogged && (System.nanoTime() - requested) / 1e9 > NOT_PLAYING) {
            startLogged = true;
            RaidDenPlus.LOGGER.debug("No channel start seen for {} within {} s, timing from the request", theme, NOT_PLAYING);
        }
        if (CobblemonClient.INSTANCE.getBattle() != null) battleSeen = true;
        double at = seconds();
        if (!battleSeen && at > hold() + NO_BATTLE) {
            BattleMusicController.INSTANCE.endMusic();   // the battle never started
            theme = null;
            scene = false;
        } else if (battleSeen && at > hold() + KEEP_AFTER) {
            theme = null;
            scene = false;
        }
    }
}
