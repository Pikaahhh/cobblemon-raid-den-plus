package dev.raiddenplus.arena;

import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gesture;
import dev.raiddenplus.battleanim.gestures.Gestures;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A transformation's sequence on each client. It is planned when Transform arrives (ArenaTransform holds the battle before the effect
 * for Mega Evolution, Terastallization and form changes; a Dynamax's growth has already started), with all times in seconds on this
 * client's clock (System.nanoTime).
 * <ul>
 * <li>This client answers with TransformGo: when it wants the effect to start, in seconds after Transform (for a Dynamax, when the
 *     sequence ends so the battle can go on). The server's TransformPlan gives the timing it settled on and this client's times move
 *     to it.</li>
 * <li>The trainer's gesture (battleanim.BattleAnims.transform) starts at gesture with the kind's item (ArenaTransform.item), and holds
 *     the item up while it gathers (gestures.Gestures.held) so its release lines up with the effect.</li>
 * <li>The camera (ArenaCamera) is close on the trainer, framed on the item hand and face, then from pull eases back over PULL seconds
 *     to a wide shot of the trainer and the Pokémon, holding through the reveal and TAIL after it before returning to the battle
 *     cameras.</li>
 * <li>Every kind but Dynamax raises the item (gestures.RaiseGesture), holds it for RAISE_HOLD while it sparkles or glows, then sends
 *     streaks to the Pokémon (ArenaFx) that take ArenaFx.STREAK_FLIGHT, so Mega Showdown's effect starts as they arrive. Mega holds
 *     longer (RAISE_HOLD_MEGA) with its sounds (ShowSounds). After a Terastallization the battle waits ArenaTransform.TERA_PAUSE so
 *     the whole effect plays on camera.</li>
 * <li>Dynamax (DynamaxShow): the recall beam, the ball growing into a Premier Ball in a pink grid in both hands
 *     (gestures.DynamaxGesture), the heavy throw and its high arc, then the burst, the Pokémon coming out at 2x and stepping up to Mega
 *     Showdown's Dynamax size.</li>
 * </ul>
 */
public final class ArenaShow {
    /** The least time of close shot before the gesture, and the earliest the gesture starts (seconds into the sequence). */
    static final double SETTLE = 0.3, GESTURE_FROM = 0.15;
    /** The longest Dynamax sequence, a little under the server's longest hold for it. */
    static final double DYNAMAX_MOST = ArenaTransform.DYNAMAX_MOST - 0.1;
    /** The pull-back's length, and how long the wide shot stays after the reveal. */
    static final double PULL = 1.2;
    static final double TAIL_MEGA = 2.0, TAIL_FORM = 1.5, TAIL_DYNAMAX = 0.4;
    static final double TAIL_TERA = 1.4;
    /** How long the raised item is held before its release: a short fixed pause, so the arm is up about 1.7 s from the raise to the
     *  streaks landing (RaiseGesture's 0.80 to the release, this, then ArenaFx.STREAK_FLIGHT). Mega holds longer (RAISE_HOLD_MEGA): the
     *  release comes 1.40 s after the raise starts and the effect at 2.10 s, with ShowSounds under it. Any spare time goes before the
     *  raise, with the close shot starting CLOSE_LEAD before the gesture. */
    static final double RAISE_HOLD = 0.25, RAISE_HOLD_MEGA = 0.60, CLOSE_LEAD = 0.55;

    /** The raised item's hold for a kind. */
    static double raiseHold(int kind) {
        return kind == ArenaNet.MEGA ? RAISE_HOLD_MEGA : RAISE_HOLD;
    }

    /** A sequence: Transform's fields, when it arrived, and its times (seconds, this client's clock). */
    static final class Show {
        final int token, kind, trainer, pokemon;
        final double revealAfter, release, got;
        /** The gesture's hold start and release, in seconds into it, not counting the hold. */
        final double holdAt, gRelease;
        final boolean held;
        /** A Terastallization's Tera type, or "" if unknown. */
        final String type;
        /** The item id for the gesture, or "" for none. */
        final String item;
        /** Where the item is: ArenaNet.HELD in the hand, or worn on a wrist (ArenaTransform.wristOf). */
        final int wrist;
        final boolean drawn;
        /** For a Dynamax: the Pokémon's scale before and after, and whether it Gigantamaxes. */
        final float fromScale, toScale;
        final boolean gmax;
        /** Where a Dynamaxed Pokémon comes out behind its trainer (DynamaxBehind), or null for where it stands. */
        final net.minecraft.world.phys.@Nullable Vec3 behind;
        double hold;
        double effect, reveal, gesture, pull, end;
        /** The pull-back's length (PULL, or a quick cut for a Dynamax). */
        double pullLen = PULL;
        boolean gestured;

        Show(ArenaNet.Transform t, Gesture g, double got) {
            token = t.token();
            kind = t.kind();
            trainer = t.trainer();
            pokemon = t.pokemon();
            // for a Dynamax the burst is both the effect and the reveal
            revealAfter = t.kind() == ArenaNet.DYNAMAX ? 0 : t.reveal();
            held = t.held();
            fromScale = t.fromScale();
            toScale = t.toScale();
            gmax = t.gmax();
            behind = t.behind();
            item = t.item();
            wrist = t.wrist();
            drawn = t.drawn();
            type = t.teraType() == null ? "" : t.teraType();
            holdAt = g.holdAt();
            gRelease = g.release();
            // the effect starts as the streaks reach the Pokémon (ArenaFx.STREAK_FLIGHT); for a Dynamax, when the thrown ball bursts
            release = t.kind() == ArenaNet.DYNAMAX ? g.release() + DynamaxFx.TO_BURST : g.release() + (t.held() ? ArenaFx.STREAK_FLIGHT : 0);
            this.got = got;
        }

        /** Whether the effect's start is planned ahead (held sequences and Dynamax). */
        boolean timed() {
            return held || kind == ArenaNet.DYNAMAX;
        }

        /** When the close shot on the trainer starts; the battle cameras run until then. */
        double closeFrom() {
            return Math.max(got, gesture - CLOSE_LEAD);
        }

        /** When the gesture's item is up (its hold starts), and when it is released. */
        double raised() {
            return gesture + holdAt;
        }

        double released() {
            return gesture + hold + gRelease;
        }
    }

    private static @Nullable Show show;

    private ArenaShow() {
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    /** Whether a sequence is playing now. */
    static boolean active() {
        Show s = show;
        return s != null && now() < s.end;
    }

    static @Nullable Show current() {
        Show s = show;
        return s != null && now() < s.end ? s : null;
    }

    /** Starts the sequence for a Transform (client thread). */
    static void start(ArenaNet.Transform t) {
        double now = now();
        Gesture g = Gestures.of(t.kind());
        Show s = new Show(t, g, now);
        plan(s, now);
        show = s;
        if (s.kind == ArenaNet.DYNAMAX) DynamaxShow.start(s);
        double delay = s.held ? s.effect - now : s.end - now;
        if (PacketsClient.canSend(ArenaNet.TransformGo.TYPE)) PacketDistributor.sendToServer(new ArenaNet.TransformGo(s.token, (float) delay));
        if (RaidDenPlus.LOGGER.isDebugEnabled()) RaidDenPlus.LOGGER.debug("{} sequence (token {}): {}", ArenaTransform.name(s.kind), s.token, times(s));
        update();
    }

    /** Moves this client's sequence to the server's timing (TransformPlan, seconds after Transform). */
    static void plan(ArenaNet.TransformPlan p) {
        Show s = show;
        if (s == null || s.token != p.token()) return;
        double now = now();
        if (!s.held) {
            double end = s.got + p.delay();
            if (end < s.end - 0.05) {
                // a Dynamax: shift the whole sequence while its gesture hasn't started, otherwise never end it before the growth
                if (s.kind == ArenaNet.DYNAMAX && !s.gestured) {
                    double by = Math.max(now - s.gesture, end - s.end);
                    s.gesture += by;
                    s.effect += by;
                    s.reveal += by;
                    s.pull += by;
                    s.end = end;
                    DynamaxShow.retime(s);
                } else s.end = Math.max(Math.max(now, end), s.kind == ArenaNet.DYNAMAX ? s.effect + DynamaxFx.EMERGE + DynamaxShow.SETTLED : now);
                RaidDenPlus.LOGGER.debug("The battle goes on at {} s, so the sequence ends then", f(p.delay()));
            }
            return;
        }
        double effect = s.got + p.delay();
        if (Math.abs(effect - s.effect) < 0.04) return;
        s.effect = effect;
        s.reveal = effect + s.revealAfter;
        if (!s.gestured) {
            s.gesture = Math.max(now, Math.min(Math.max(s.got + GESTURE_FROM, effect - s.release - raiseHold(s.kind)), effect - s.release));
            s.hold = Math.max(0, effect - s.gesture - s.release);
        } else {
            s.hold = Math.max(0, effect - s.gesture - s.release);
            if (!BattleAnims.retime(s.trainer, s.hold)) RaidDenPlus.LOGGER.debug("The gesture's hold is already over, so its release stays");
        }
        pullFor(s);
        s.end = endFor(s);
        if (RaidDenPlus.LOGGER.isDebugEnabled()) RaidDenPlus.LOGGER.debug("Server timing ({} s): {}", f(p.delay()), times(s));
    }

    /** Called each frame (ArenaCamera) and tick (ArenaClient): starts the gesture and sounds when due, and ends the sequence. */
    static void update() {
        Show s = show;
        if (s == null) return;
        double now = now();
        if (!s.gestured && now >= s.gesture) {
            s.gestured = true;
            BattleAnims.transform(s.trainer, s.pokemon, s.kind, s.hold, s.item, s.wrist, s.drawn, s.behind != null);
        }
        ShowSounds.update(s, now);
        if (now >= s.end) {
            show = null;
            RaidDenPlus.LOGGER.debug("Transformation sequence over");
        }
    }

    /** The sequence playing or last played (DynamaxShow). */
    static @Nullable Show last() {
        return show;
    }

    static void clear() {
        show = null;
        ShowSounds.clear();
        DynamaxShow.clear();
    }

    /** Plans the sequence's times (see the class doc). */
    private static void plan(Show s, double now) {
        double lead = SETTLE + s.release + (s.held ? raiseHold(s.kind) : 0);
        if (s.timed()) {
            s.effect = now + lead;
            // spare time goes before the raise: the gesture starts as late as its short hold allows, never before GESTURE_FROM
            double hold = s.held ? raiseHold(s.kind) : 0;
            s.gesture = Math.min(Math.max(now + GESTURE_FROM, s.effect - s.release - hold), s.effect - s.release);
            s.hold = s.held ? Math.max(0, s.effect - s.gesture - s.release) : 0;
        } else {
            s.effect = now;
            s.gesture = now;
        }
        s.reveal = s.effect + s.revealAfter;
        pullFor(s);
        s.end = endFor(s);
        if (!s.held) s.end = Math.min(s.end, now + DYNAMAX_MOST);
    }

    /** The pull-back: from just before the effect, over PULL. For a Dynamax it is a cut to the Pokémon's front just before the burst
     *  (ArenaCamera.dynamaxBeats). */
    private static void pullFor(Show s) {
        if (s.kind == ArenaNet.DYNAMAX) {
            // cut to the Pokémon's front just before the burst
            s.pull = s.effect - 0.05;
            s.pullLen = 0.05;
            return;
        }
        // the release still reads in the close shot (the eased pull has barely moved 0.3 s in), and the shot is wide early in the effect
        s.pull = s.effect - 0.3;
        s.pullLen = PULL;
    }

    /** The sequence's end: tail seconds after the reveal, and at least until the effect's particles end (ArenaVfx), but not past Mega
     *  Showdown's battle pause for it, when the battle goes on. */
    private static double endFor(Show s) {
        if (s.kind == ArenaNet.DYNAMAX) return Math.min(s.effect + DynamaxFx.EMERGE + DynamaxShow.AFTER, s.got + DYNAMAX_MOST);
        double end = s.reveal + tail(s.kind);
        ArenaVfx.Reach r = ArenaVfx.of(s.kind, s.item, s.revealAfter, 1.0, 1.0);
        double pause = ArenaVfx.pause(s.kind, s.item);
        end = Math.max(end, Math.min(s.effect + r.ends(), s.effect + pause));
        return s.held ? end : Math.min(end, s.got + DYNAMAX_MOST);
    }

    static double tail(int kind) {
        return switch (kind) {
            case ArenaNet.MEGA -> TAIL_MEGA;
            case ArenaNet.TERA -> TAIL_TERA;
            case ArenaNet.DYNAMAX -> TAIL_DYNAMAX;
            default -> TAIL_FORM;
        };
    }

    private static String times(Show s) {
        double g = s.got;
        return String.format(Locale.ROOT, "%s; gesture %+.2f (held %.2f, %s), pull-back %+.2f over %.2f, effect %+.2f, reveal %+.2f, end %+.2f (s after Transform)",
                s.held ? "held" : "unheld", s.gesture - g, s.hold, s.item.isEmpty() ? "no item" : s.item, s.pull - g, s.pullLen, s.effect - g, s.reveal - g, s.end - g);
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
