package dev.raiddenplus.arena;

import dev.raiddenplus.mega.DynamaxPalette;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The Pokémon's side of the Dynamax and Gigantamax sequence, on each client. When Transform arrives Mega Showdown has already started
 * its Dynamax on the server (ArenaTransform.dynamax): the growth from the original size to MegaShowdownConfig.dynamaxScaleFactor over
 * 60 ticks, the red glow, and the aspects (msd:dmax, or the Gigantamax form) that bring its red clouds. This class only changes how the
 * Pokémon is drawn, timed from the gesture's start g (the trainer's side is gestures.DynamaxGesture):
 * <ul>
 * <li>Recall: a beam (DynamaxFx.beam) leaves the ball at g + BEAM_FROM and reaches the Pokémon at BEAM_REACH. The Pokémon shrinks into
 *     it (through PokemonClientDelegate.activeSendoutScale, set against the server's growing scale so it keeps its own size until it
 *     shrinks) and is in the ball at CATCH.</li>
 * <li>In the ball (CATCH to the burst) it isn't drawn at all (hides, through battleanim.mixin.DynamaxHideMixin). Its aspects update is
 *     held back meanwhile (holdsAspects, through BattleAnims.synced), so the Gigantamax form appears at the burst.</li>
 * <li>The ball grows in the hands and is thrown (DynamaxGesture); from when it stops being the Pokémon's own ball it is drawn in
 *     battleanim.GiantBall's look. From the release it flies on a slow, high arc (FLIGHT, APEX above the higher end) to the Pokémon's
 *     spot, lands, and bursts there (DynamaxFx.burst).</li>
 * <li>The Pokémon comes out at FIRST (2x) its size, then swells twice (STEP1, STEP2), each by sqrt(R / 2) where R is Mega Showdown's
 *     Dynamax size over the original (for 4.0: 2.00x, 2.83x, 4.00x), with a pulse of red cloud each time. At SETTLED it is exactly
 *     Mega Showdown's size, the send-out scale goes back to 1 and Mega Showdown carries on as normal.</li>
 * </ul>
 */
public final class DynamaxShow {
    /** The timings, from DynamaxFx. */
    public static final double FLIGHT = DynamaxFx.FLIGHT, APEX = DynamaxFx.APEX, STEP1 = DynamaxFx.STEP1, STEP2 = DynamaxFx.STEP2, SETTLED = DynamaxFx.SETTLED,
            AFTER = DynamaxFx.AFTER, FIRST = DynamaxFx.FIRST;

    private static @Nullable Run run;

    private static final class Run {
        final ArenaShow.Show s;
        final String name;
        /** The Pokémon's scale modifier before and after, their ratio, and the first two step sizes relative to its own. */
        final double from, to, ratio, first, second;
        boolean beamed, caught, grew, thrown, burst, step1, step2, handed, aspectsHeld, aspectsShown;
        /** The ball's flight from where it was held at the release to the Pokémon's spot (world), and its radius in blocks. */
        Vec3 flightFrom, flightTo;
        double flightR;

        Run(ArenaShow.Show s, String name) {
            this.s = s;
            this.name = name;
            from = s.fromScale > 0 ? s.fromScale : 1;
            to = s.toScale > 0 ? s.toScale : from;
            ratio = to / from;
            // out at twice its size, then two equal steps to Mega Showdown's size (fewer when that isn't bigger)
            double[] st = DynamaxFx.steps(ratio);
            first = st[0];
            second = st[1];
        }

        double g() {
            return s.gesture;
        }

        double burstAt() {
            return s.gesture + DynamaxGesture.RELEASE + DynamaxFx.TO_BURST;
        }

        /** When the giant comes out of the cloud, EMERGE after the burst; its growth and the hand-over count from here. */
        double outAt() {
            return burstAt() + DynamaxFx.EMERGE;
        }
    }

    private DynamaxShow() {
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    /** Starts the Pokémon's side of a planned Dynamax sequence (ArenaShow.start). */
    static void start(ArenaShow.Show s) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || s.pokemon < 0 ? null : mc.level.getEntity(s.pokemon);
        String name = e instanceof PokemonEntity mon ? mon.getPokemon().getSpecies().getName() : "its Pokemon";
        Run r = new Run(s, name);
        // a sequence already playing hands its Pokémon back straight away
        if (run != null) handOver(run, "a new Dynamax");
        run = r;
        if (!RaidDenPlus.LOGGER.isDebugEnabled()) return;
        double g = s.gesture - s.got, b = r.burstAt() - s.got;
        RaidDenPlus.LOGGER.debug("{} {} ({}): scale {} -> {} ({}x); out at {}x, then {}x, then {}x (each step x{}); "
                        + "beam {}, in the ball {}, ball grows {}-{}, thrown {}, burst {}, steps {} and {}, settled {} (s after Transform)",
                name, s.gmax ? "Gigantamaxes" : "Dynamaxes", e == null ? "NOT here" : "id " + s.pokemon, f(r.from), f(r.to), f(r.ratio), f(r.first),
                f(r.second), f(r.ratio), f(r.ratio > FIRST ? Math.sqrt(r.ratio / FIRST) : 1), f(g + DynamaxGesture.BEAM_FROM), f(g + DynamaxGesture.CATCH),
                f(g + DynamaxGesture.GROW_FROM), f(g + DynamaxGesture.GROW_TO), f(g + DynamaxGesture.RELEASE), f(b), f(b + STEP1), f(b + STEP2), f(b + SETTLED));
    }

    /** Notes that ArenaShow moved the sequence to the server's timing. */
    static void retime(ArenaShow.Show s) {
        Run r = run;
        if (r != null && r.s == s) RaidDenPlus.LOGGER.debug("{}: moved to the server's timing (burst {} s after Transform)", r.name, f(r.burstAt() - s.got));
    }

    static void clear() {
        Run r = run;
        if (r != null) handOver(r, "cleared");
        run = null;
    }

    // ------------------------------------------------------------------ the Pokémon

    /** How big the Pokémon is drawn now relative to its own size (1 for its own, 0 in the ball). */
    static double size(Run r, double t) {
        double g = r.g(), b = r.outAt();
        if (t < b) return DynamaxFx.recallSize(t - g, DynamaxGesture.BEAM_REACH, DynamaxGesture.CATCH);
        return DynamaxFx.outSize(t - b, r.ratio);
    }

    /** Whether this Pokémon is inside the Dynamax ball now and so not drawn (battleanim.mixin.DynamaxHideMixin). */
    public static boolean hides(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.s.pokemon || !(e instanceof PokemonEntity)) return false;
        double t = now();
        return t >= r.g() + DynamaxGesture.CATCH && t < r.outAt();
    }

    /** Whether this Pokémon's aspects update (the Gigantamax form, msd:dmax) is held back until it comes out of the ball
     *  (battleanim.BattleAnims.synced). */
    public static boolean holdsAspects(PokemonEntity e) {
        Run r = run;
        if (r == null || e.getId() != r.s.pokemon) return false;
        // never hold again once handed over at the burst: an update arriving between the burst and the giant leaving its cloud would
        // otherwise be swallowed for good and Mega Showdown's clouds would miss it
        if (now() >= r.outAt() || r.aspectsShown) return false;
        if (!r.aspectsHeld) {
            r.aspectsHeld = true;
            RaidDenPlus.LOGGER.debug("{}: aspects update held until it comes out of the ball{}", r.name, r.s.gmax ? " (Gigantamax form)" : "");
        }
        return true;
    }

    /** Whether this Pokémon's aspects are held back, or would be, right now, without recording it (mega.DynamaxCloud leaves them alone
     *  meanwhile). */
    public static boolean holding(Entity e) {
        Run r = run;
        return r != null && e.getId() == r.s.pokemon && !r.aspectsShown && now() < r.outAt();
    }

    /** Called each frame (ArenaFx): updates the Pokémon's drawn size, the beats and the hand-over. */
    static void frame() {
        Run r = run;
        if (r == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            run = null;
            return;
        }
        double t = now(), g = r.g(), b = r.burstAt();
        Entity e = r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        PokemonEntity mon = e instanceof PokemonEntity p ? p : null;
        if (!r.beamed && t >= g + DynamaxGesture.BEAM_FROM) {
            r.beamed = true;
            log(r, "the recall beam leaves the ball for it");
        }
        if (!r.caught && t >= g + DynamaxGesture.CATCH) {
            r.caught = true;
            log(r, "in the ball (not drawn until the burst)");
        }
        if (!r.grew && t >= g + DynamaxGesture.GROW_FROM) {
            r.grew = true;
            log(r, "the ball grows into the Dynamax ball in %s's hands", trainerName(mc, r));
        }
        if (!r.thrown && t >= g + DynamaxGesture.RELEASE) {
            r.thrown = true;
            throwBall(mc, r, mon);
        }
        if (!r.burst && t >= b) {
            r.burst = true;
            burst(r, mon);
        }
        b = r.outAt();
        if (!r.step1 && t >= b + STEP1 && r.ratio > FIRST) {
            r.step1 = true;
            log(r, "grows to %.2fx", r.second);
        }
        if (!r.step2 && t >= b + STEP2 && r.ratio > FIRST) {
            r.step2 = true;
            log(r, "grows to %.2fx", r.ratio);
        }
        if (t >= b + SETTLED) {
            handOver(r, "settled");
            run = null;
            return;
        }
        if (mon != null && mon.getDelegate() instanceof PokemonClientDelegate d) {
            double now = mon.getPokemon().getScaleModifier();
            double want = r.from * size(r, t);
            d.setActiveSendoutScale(now > 1e-4 ? (float) Math.max(0, want / now) : 0f);
        }
    }

    /** The ball leaves the hands: sets up its flight from where it was held. */
    private static void throwBall(Minecraft mc, Run r, @Nullable PokemonEntity mon) {
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 held = BattleAnims.bigBallInWorld(r.s.trainer, r.g() + DynamaxGesture.RELEASE - 1e-3, partial);
        r.flightR = BattleAnims.bigBallRadius(r.s.trainer);
        Vec3 spot = r.s.behind != null ? r.s.behind : mon != null ? mon.position() : held;
        r.flightFrom = held != null ? held : spot.add(0, 1, 0);
        r.flightTo = spot.add(0, r.flightR, 0);
        // the throw's sound is played by ShowSounds
        log(r, "the Dynamax ball is thrown from %s, %.1f blocks to its spot (%.2f s, %.1f up)", held != null ? "the hands" : "its spot (trainer not posed)",
                r.flightFrom.distanceTo(r.flightTo), FLIGHT, APEX);
    }

    private static void burst(Run r, @Nullable PokemonEntity mon) {
        if (mon != null && r.aspectsHeld && !r.aspectsShown) {
            r.aspectsShown = true;
            BattleAnims.replayAspects(mon);
        }
        // the burst's sound is played by ShowSounds
        log(r, "the ball bursts on its spot: out at %.2fx its size%s", r.first, r.s.gmax ? " in its Gigantamax form" : "");
    }

    /** Hands back to Mega Showdown: the send-out scale goes back to 1 (the synced scale modifier is its Dynamax size by now). */
    private static void handOver(Run r, String why) {
        if (r.handed) return;
        r.handed = true;
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        if (e instanceof PokemonEntity mon && mon.getDelegate() instanceof PokemonClientDelegate d) {
            if (r.aspectsHeld && !r.aspectsShown) {
                r.aspectsShown = true;
                BattleAnims.replayAspects(mon);
            }
            d.setActiveSendoutScale(1f);
            double now = mon.getPokemon().getScaleModifier();
            log(r, "handed to Mega Showdown (%s): drawn at its scale %.3f (Dynamax size %.3f%s)", why, now, r.to,
                    Math.abs(now - r.to) < 1e-3 ? "" : ": NOT reached yet, Mega Showdown's own growth shows the rest");
        } else log(r, "its Pokemon isn't here: nothing to hand over (%s)", why);
    }

    // ------------------------------------------------------------------ drawing (ArenaFx)

    /** Draws the Dynamax ball in flight (centre, roll, yaw and scale), through battleanim.BattleBall.world in GiantBall's look. */
    interface Ball {
        void draw(Vec3 at, double roll, double yaw, double size);
    }

    /** Draws the recall beam, the ball's flight, its burst and the growth pulses, in the Pokémon's Dynamax colours. */
    static void draw(TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp, Ball ball) {
        Run r = run;
        if (r == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        DynamaxPalette before = DynamaxPalette.use(palette(r));
        try {
            draw(r, mc, out, cam, eyeRight, eyeUp, ball);
        } finally {
            DynamaxPalette.use(before);
        }
    }

    /** The Dynamax colours of the Pokémon in this sequence. */
    private static DynamaxPalette palette(Run r) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        return e != null ? DynamaxPalette.of(e) : DynamaxPalette.of(r.name);
    }

    private static void draw(Run r, Minecraft mc, TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp, Ball ball) {
        double t = now(), g = r.g(), b = r.burstAt();
        Entity e = r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        double[] eye = xyz(cam), er = xyz(eyeRight), eu = xyz(eyeUp);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        // the recall beam
        double b0 = g + DynamaxGesture.BEAM_FROM, b1 = g + DynamaxGesture.BEAM_REACH, c = g + DynamaxGesture.CATCH;
        if (e != null && t >= b0 && t < c + 0.25) {
            Vec3 hand = BattleAnims.ballInHand(r.s.trainer, partial);
            if (hand != null) {
                // its own height: the box grows with the server's scale, but it is drawn at its own size until it shrinks
                double h = Math.max(0.4, e.getBbHeight() * ownShare(r, e));
                Vec3 mid = e.getPosition(partial).add(0, Math.min(h, 2.5) * 0.5, 0);
                double reach = (t - b0) / (b1 - b0), tail = (t - (c - 0.05)) / 0.25;
                double light = t < b1 ? 0 : t < c ? (t - b1) / (c - b1) : 1 - (t - c) / 0.25;
                DynamaxFx.beam(out, xyz(hand), xyz(mid), reach, tail, 3 / 16.0, light, Math.min(h, 2.5), t, eye, er, eu);
            }
        }
        // the ball's flight
        if (r.thrown && r.flightFrom != null && t < b) {
            double u = Math.max(0, Math.min(1, (t - (g + DynamaxGesture.RELEASE)) / FLIGHT));
            Vec3 at = arc(r, u);
            double yaw = Math.toDegrees(Math.atan2(r.flightTo.x - r.flightFrom.x, r.flightTo.z - r.flightFrom.z));
            double roll = 300 * u, grow = 1;
            // once landed it bounces twice, rolls on a little as its spin runs down, then shakes and swells until it bursts
            double s = (t - (g + DynamaxGesture.RELEASE + FLIGHT)) / DynamaxFx.SIT;
            if (s > 0) {
                double hop = 0.55 * hop(s / 0.36) + 0.18 * hop((s - 0.36) / 0.2), slow = Math.min(1, s / 0.62);
                double ahead = r.flightR * 0.9 * (1 - (1 - slow) * (1 - slow));
                double shake = r.flightR * 0.07 * s * s * Math.sin(t * 47);
                Vec3 way = r.flightTo.subtract(r.flightFrom).multiply(1, 0, 1);
                way = way.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : way.normalize();
                Vec3 side = new Vec3(-way.z, 0, way.x);
                at = r.flightTo.add(way.scale(ahead)).add(side.scale(shake)).add(0, r.flightR * hop, 0);
                roll = 300 + 330 * (1 - (1 - slow) * (1 - slow)) + 6 * s * s * Math.sin(t * 39);
                grow = 1 + 0.16 * s * s * s;
            }
            ball.draw(at, roll, yaw, r.flightR * grow / BattleBall.MIDDLE);
        }
        // the burst and the steps' pulses
        if (r.burst && r.flightTo != null) {
            Vec3 feet = e != null ? e.getPosition(partial) : r.flightTo.subtract(0, r.flightR, 0);
            double h0 = e != null ? Math.max(0.4, e.getBbHeight() * ownShare(r, e)) : 1;
            double grown = h0 * r.ratio;
            DynamaxFx.burst(out, xyz(feet), grown, t - b, r.s.token, eye, er, eu);
            if (r.ratio > FIRST) {
                DynamaxFx.pulse(out, xyz(feet), grown, t - (r.outAt() + STEP1), r.s.token + 1, eye, er, eu);
                DynamaxFx.pulse(out, xyz(feet), grown, t - (r.outAt() + STEP2), r.s.token + 2, eye, er, eu);
            }
        }
    }

    /** A hop x of the way through (0 to 1): up and back down, 0 outside it. */
    private static double hop(double x) {
        return x <= 0 || x >= 1 ? 0 : 4 * x * (1 - x);
    }

    /** Its own size as a share of its current box, since the server's scale modifier grows underneath it. */
    private static double ownShare(Run r, Entity e) {
        double now = e instanceof PokemonEntity p ? p.getPokemon().getScaleModifier() : r.from;
        return now > 1e-4 ? r.from / now : 1;
    }

    /** Whether there is a Dynamax sequence to draw now. */
    static boolean active() {
        return run != null;
    }

    /** The ball on its arc u of the way (0 to 1): even across, a parabola APEX above the higher end and down onto the spot. */
    static Vec3 arc(Run r, double u) {
        double[] p = DynamaxFx.arc(xyz(r.flightFrom), xyz(r.flightTo), u);
        return new Vec3(p[0], p[1], p[2]);
    }

    /** The playing sequence's growth ratio R (Dynamax size over original), or NaN (ArenaCamera, ArenaVfx). */
    static double ratio() {
        Run r = run;
        return r == null ? Double.NaN : r.ratio;
    }

    private static String trainerName(Minecraft mc, Run r) {
        Entity e = mc.level == null || r.s.trainer < 0 ? null : mc.level.getEntity(r.s.trainer);
        return e == null ? "the trainer" : e.getName().getString();
    }

    /** Logs a step of the sequence at debug (what: a String.format pattern for args). */
    private static void log(Run r, String what, Object... args) {
        if (!RaidDenPlus.LOGGER.isDebugEnabled()) return;
        RaidDenPlus.LOGGER.debug("{}: {} ({} s after Transform)", r.name, String.format(Locale.ROOT, what, args), f(now() - r.s.got));
    }

    private static double[] xyz(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
