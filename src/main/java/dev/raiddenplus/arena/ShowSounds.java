package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sounds for a transformation sequence (ArenaShow), timed on the sequence's own clock like its gesture, streaks and camera, so they
 * follow the server's timing (TransformPlan) too. Mega Evolution uses Ultra Sun and Ultra Moon's in-battle Mega sounds; Dynamax uses
 * Sword and Shield's.
 * <p>Each Beat names a sound event, when it starts (an anchor in the sequence plus an offset in seconds), its volume, and optionally a
 * fade out. Anchors: RELEASE when the streaks leave the item (ArenaShow.Show.released), EFFECT when Mega Showdown's effect starts as
 * they land, GESTURE the start of the trainer's gesture and BURST when the Dynamax ball bursts. The sounds are
 * non-positional and play in the PLAYERS category, the same as Mega Showdown's own Mega sound.
 * <p>Mega Showdown's Mega sound (mega_showdown:mega at pitch 0.55, played as the effect starts) has about 0.6 s of silence at its start
 * and is at full volume by about 1.3 s, so the streams fade out from EFFECT + 0.6 over 0.7 s and the two never play at full together.
 */
public final class ShowSounds {
    /** Where a beat is timed from. */
    enum At { RELEASE, EFFECT, GESTURE, BURST }

    /**
     * A beat: the sound event (raid_den_plus:event), its start (at + offset seconds), volume (0 to 1), and its fade out (from fadeAt +
     * fadeFrom over fadeLen seconds; with fadeAt null it plays to its end).
     */
    record Beat(String event, At at, double offset, float volume, At fadeAt, double fadeFrom, double fadeLen) {
    }

    /** Mega Evolution. The Key Stone's release comes 1.40 s after the raise starts (ArenaShow.RAISE_HOLD_MEGA) and the effect 0.70 s
     *  after that. */
    static final Beat[] MEGA = {
            // the shine swells as the Key Stone reaches the top, 0.83 s before the streams as in the game
            new Beat("arena.mega.shine", At.RELEASE, -0.83, 1f, null, 0, 0),
            // the energy streams leave with the streaks and fade under Mega Showdown's own sound
            new Beat("arena.mega.streams", At.RELEASE, 0, 1f, At.EFFECT, 0.6, 0.7),
    };

    /** Dynamax and Gigantamax, each sound on the matching beat of DynamaxGesture and DynamaxShow. In Sword's ball sequence they play at
     *  frames 34, 54 and 106 (the ball growing), 260 (the throw), 346 and 408 (landing and burst), and 488 and 824 (the giant rising and
     *  settled). */
    static final Beat[] DYNAMAX = {
            new Beat("max_raid.dyn_signal", At.GESTURE, 0, 1f, null, 0, 0),                                  // the band's call, with the recall
            new Beat("max_raid.dyn_ball1", At.GESTURE, DynamaxGesture.GROW_FROM, 1f, null, 0, 0),           // the ball starts to grow
            new Beat("max_raid.dyn_ball2", At.GESTURE, DynamaxGesture.GROW_FROM + 20 / 60.0, 1f, null, 0, 0),
            new Beat("max_raid.dyn_ball3", At.GESTURE, DynamaxGesture.GROW_FROM + 72 / 60.0, 1f, null, 0, 0), // grown, the heave
            new Beat("max_raid.dyn_ball4", At.GESTURE, DynamaxGesture.RELEASE - 0.1, 1f, null, 0, 0),      // the throw
            new Beat("max_raid.dyn_ball5", At.BURST, -DynamaxFx.SIT, 1f, null, 0, 0),                        // the landing
            new Beat("max_raid.dyn_ball6", At.BURST, 0, 1f, null, 0, 0),                                     // the burst
            new Beat("max_raid.dyn_ball7", At.BURST, 80 / 60.0, 1f, null, 0, 0),                            // the giant rising, 80 frames after the burst
            new Beat("max_raid.dyn_ball9", At.BURST, DynamaxFx.EMERGE + DynamaxFx.SETTLED, 1f, null, 0, 0),  // settled
    };

    /** The Dynamax gesture's sounds (DYNAMAX's GESTURE beats, in order) for compat.MaxCatchClient: each event with its seconds from the
     *  gesture's start and its volume. */
    public static List<Map.Entry<String, double[]>> dynamaxGestureSounds() {
        List<Map.Entry<String, double[]>> out = new ArrayList<>();
        for (Beat b : DYNAMAX) if (b.at() == At.GESTURE) out.add(Map.entry(b.event(), new double[] {b.offset(), b.volume()}));
        return out;
    }

    /** A beat more than this many seconds late (a hitch, or the server's timing moving it into the past) is skipped. */
    static final double LATE = 0.3;

    private static int token = Integer.MIN_VALUE;
    private static boolean[] played = new boolean[0];
    private static final List<Playing> PLAYING = new ArrayList<>();

    private ShowSounds() {
    }

    static Beat[] beats(int kind) {
        return kind == ArenaNet.MEGA ? MEGA : kind == ArenaNet.DYNAMAX ? DYNAMAX : new Beat[0];
    }

    /** Called each tick while a sequence plays (ArenaShow.update): plays any beat whose time has come. */
    static void update(ArenaShow.Show s, double now) {
        if (!s.held && s.kind != ArenaNet.DYNAMAX) return;
        Beat[] beats = beats(s.kind);
        if (beats.length == 0) return;
        if (token != s.token) {
            token = s.token;
            played = new boolean[beats.length];
        }
        for (int i = 0; i < beats.length; i++) {
            if (played[i]) continue;
            Beat b = beats[i];
            double due = time(s, b.at()) + b.offset();
            if (now < due) continue;
            played[i] = true;
            if (now - due > LATE) {
                RaidDenPlus.LOGGER.debug("Skipped sound {}: {} s late", b.event(), f(now - due));
                continue;
            }
            play(s, b);
        }
    }

    private static void play(ArenaShow.Show s, Beat b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Playing p = new Playing(s, b);
        PLAYING.removeIf(q -> q.isStopped() || !mc.getSoundManager().isActive(q));
        PLAYING.add(p);
        mc.getSoundManager().play(p);
        if (RaidDenPlus.LOGGER.isDebugEnabled())
            RaidDenPlus.LOGGER.debug("Sound {} at {} s after Transform ({} {}; effect {}, reveal {}){}", b.event(), f(ArenaShow.now() - s.got),
                    b.at().name().toLowerCase(Locale.ROOT), String.format(Locale.ROOT, "%+.2f", b.offset()), f(s.effect - s.got), f(s.reveal - s.got),
                    b.fadeAt() == null ? "" : String.format(Locale.ROOT, ", fading from %s s over %s", f(time(s, b.fadeAt()) + b.fadeFrom() - s.got), f(b.fadeLen())));
    }

    static double time(ArenaShow.Show s, At at) {
        return switch (at) {
            case RELEASE -> s.released();
            case EFFECT -> s.effect;
            case GESTURE -> s.gesture;
            case BURST -> s.gesture + DynamaxGesture.RELEASE + DynamaxFx.TO_BURST;
        };
    }

    /** Stops the sequence's sounds when it is cleared (battle over or world left). */
    static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (Playing p : PLAYING) if (!p.isStopped()) mc.getSoundManager().stop(p);
        PLAYING.clear();
        token = Integer.MIN_VALUE;
    }

    /** A beat's sound: non-positional, with its fade on the sequence's clock (read each tick, so a retimed effect moves it). */
    private static final class Playing extends AbstractTickableSoundInstance {
        private final ArenaShow.Show show;
        private final Beat beat;

        Playing(ArenaShow.Show show, Beat beat) {
            super(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(beat.event())), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.show = show;
            this.beat = beat;
            looping = false;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = beat.volume();
            pitch = 1f;
        }

        @Override
        public void tick() {
            if (beat.fadeAt() == null) return;
            double from = time(show, beat.fadeAt()) + beat.fadeFrom(), u = (ArenaShow.now() - from) / Math.max(0.05, beat.fadeLen());
            if (u >= 1) {
                stop();
                return;
            }
            // fade evenly in decibels down to -40 dB, then stop
            volume = u <= 0 ? beat.volume() : (float) (beat.volume() * Math.pow(10, -2 * u));
        }
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
