package dev.raiddenplus.arena;

import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gesture;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** A transformation's sequence on each client. */
public final class ArenaShow {
    static final double SETTLE = 0.3;
    static final double GESTURE_FROM = 0.15;
    static final double DYNAMAX_MOST = ArenaTransform.DYNAMAX_MOST - 0.1;
    static final double PULL = 1.2;
    static final double TAIL_MEGA = 2.0;
    static final double TAIL_FORM = 1.5;
    static final double TAIL_DYNAMAX = 0.4;
    static final double TAIL_TERA = 1.4;
    static final double RAISE_HOLD = 0.25;
    static final double RAISE_HOLD_MEGA = 0.60;
    static final double CLOSE_LEAD = 0.55;

    static final double QUICK_LEAD = 0.45;
    static final double QUICK_CUT = 0.32;
    static final double QUICK_TAIL = 2.2;

    static double raiseHold(Show s) {
        return s.quick ? 0 : s.kind == ArenaNet.MEGA ? RAISE_HOLD_MEGA : RAISE_HOLD;
    }

    static final class Show {
        final int token, kind, trainer, pokemon;
        final double revealAfter, release, got;
        final double holdAt, gRelease;
        final boolean held;
        final String type;
        final String item;
        final int wrist;
        final boolean drawn;
        final float fromScale, toScale;
        final boolean gmax;
        final boolean quick;
        final net.minecraft.world.phys.@Nullable Vec3 behind;
        double hold;
        double effect, reveal, gesture, pull, end;
        double pullLen = PULL;
        boolean gestured, started;

        Show(ArenaNet.Transform t, Gesture g, double got) {
            token = t.token();
            kind = t.kind();
            trainer = t.trainer();
            pokemon = t.pokemon();
            revealAfter = t.kind() == ArenaNet.DYNAMAX ? 0 : t.reveal();
            held = t.held();
            fromScale = t.fromScale();
            toScale = t.toScale();
            gmax = t.gmax();
            quick = t.quick();
            behind = t.behind();
            item = t.item();
            wrist = t.wrist();
            drawn = t.drawn();
            type = t.teraType() == null ? "" : t.teraType();
            holdAt = g.holdAt();
            gRelease = g.release();
            release = quick ? QUICK_LEAD
                    : t.kind() == ArenaNet.DYNAMAX ? g.release() + DynamaxFx.TO_BURST
                            : g.release() + (t.held() ? ArenaFx.STREAK_FLIGHT : 0);
            this.got = got;
        }

        boolean timed() {
            return held || kind == ArenaNet.DYNAMAX;
        }

        double closeFrom() {
            return Math.max(got, gesture - CLOSE_LEAD);
        }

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

    static boolean active() {
        Show s = show;
        return s != null && now() < s.end;
    }

    static @Nullable Show current() {
        Show s = show;
        return s != null && now() < s.end ? s : null;
    }

    static void start(ArenaNet.Transform t) {
        double now = now();
        Gesture g = Gestures.of(t.quick() ? Gestures.RING : t.kind());
        Show s = new Show(t, g, now);
        plan(s, now);
        show = s;
        if (s.kind == ArenaNet.DYNAMAX) DynamaxShow.start(s);
        double delay = s.held ? s.effect - now : s.end - now;
        if (PacketsClient.canSend(ArenaNet.TransformGo.TYPE))
            PacketDistributor.sendToServer(new ArenaNet.TransformGo(s.token, (float) delay));
        if (RaidDenPlus.LOGGER.isDebugEnabled()) {
            RaidDenPlus.LOGGER.debug("{} sequence (token {}): {}", ArenaTransform.name(s.kind), s.token, times(s));
        }
        update();
    }

    static void plan(ArenaNet.TransformPlan p) {
        Show s = show;
        if (s == null || s.token != p.token()) return;
        double now = now();
        if (!s.held) {
            double end = s.got + p.delay();
            if (end < s.end - 0.05) {
                if (s.kind == ArenaNet.DYNAMAX && !s.gestured) {
                    double by = Math.max(now - s.gesture, end - s.end);
                    s.gesture += by;
                    s.effect += by;
                    s.reveal += by;
                    s.pull += by;
                    s.end = end;
                    DynamaxShow.retime(s);
                } else {
                    s.end = Math.max(Math.max(now, end),
                            s.kind == ArenaNet.DYNAMAX ? s.effect + DynamaxFx.EMERGE + DynamaxShow.SETTLED : now);
                }
                RaidDenPlus.LOGGER.debug("The battle goes on at {} s, so the sequence ends then", f(p.delay()));
            }
            return;
        }
        double effect = s.got + p.delay();
        if (Math.abs(effect - s.effect) < 0.04) return;
        s.effect = effect;
        s.reveal = effect + s.revealAfter;
        if (!s.gestured) {
            s.gesture = Math.max(now, Math.min(Math.max(s.got + GESTURE_FROM, effect - s.release - raiseHold(s)), effect - s.release));
            s.hold = Math.max(0, effect - s.gesture - s.release);
        } else {
            s.hold = Math.max(0, effect - s.gesture - s.release);
            if (!BattleAnims.retime(s.trainer, s.hold))
                RaidDenPlus.LOGGER.debug("The gesture's hold is already over, so its release stays");
        }
        pullFor(s);
        s.end = endFor(s);
        if (RaidDenPlus.LOGGER.isDebugEnabled()) RaidDenPlus.LOGGER.debug("Server timing ({} s): {}", f(p.delay()), times(s));
    }

    static void update() {
        Show s = show;
        if (s == null) return;
        double now = now();
        if (!s.gestured && now >= s.gesture) {
            s.gestured = true;
            BattleAnims.transform(s.trainer, s.pokemon, s.quick ? Gestures.RING : s.kind, s.hold, s.item, s.wrist, s.drawn,
                    s.behind != null);
            if (s.quick) MegaEvolveFx.ring(s.trainer, s.pokemon, s.wrist, s.hold);
        }
        if (s.quick && !s.started && now >= s.effect) {
            s.started = true;
            MegaEvolveFx.play(s.pokemon);
        }
        ShowSounds.update(s, now);
        if (now >= s.end) {
            show = null;
            RaidDenPlus.LOGGER.debug("Transformation sequence over");
        }
    }

    static @Nullable Show last() {
        return show;
    }

    static void clear() {
        show = null;
        ShowSounds.clear();
        DynamaxShow.clear();
    }

    private static void plan(Show s, double now) {
        double lead = SETTLE + s.release + (s.held ? raiseHold(s) : 0);
        if (s.timed()) {
            s.effect = now + lead;
            double hold = s.held ? raiseHold(s) : 0;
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

    private static void pullFor(Show s) {
        if (s.kind == ArenaNet.DYNAMAX) {
            s.pull = s.effect - 0.05;
            s.pullLen = 0.05;
            return;
        }
        s.pull = s.effect - 0.3;
        s.pullLen = PULL;
    }

    private static double endFor(Show s) {
        if (s.kind == ArenaNet.DYNAMAX) return Math.min(s.effect + DynamaxFx.EMERGE + DynamaxShow.AFTER, s.got + DYNAMAX_MOST);
        if (s.quick) return s.reveal + QUICK_TAIL;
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
        return String.format(Locale.ROOT,
                "%s; gesture %+.2f (held %.2f, %s), pull-back %+.2f over %.2f, effect %+.2f, reveal %+.2f, end %+.2f (s after Transform)",
                s.held ? "held" : "unheld", s.gesture - g, s.hold, s.item.isEmpty() ? "no item" : s.item, s.pull - g, s.pullLen,
                s.effect - g, s.reveal - g, s.end - g);
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
