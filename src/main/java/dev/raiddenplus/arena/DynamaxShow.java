package dev.raiddenplus.arena;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** The Pokémon's side of the Dynamax and Gigantamax sequence, on each client. */
public final class DynamaxShow {
    public static final double FLIGHT = DynamaxFx.FLIGHT;
    public static final double APEX = DynamaxFx.APEX;
    public static final double STEP1 = DynamaxFx.STEP1;
    public static final double STEP2 = DynamaxFx.STEP2;
    public static final double SETTLED = DynamaxFx.SETTLED;
    public static final double AFTER = DynamaxFx.AFTER;
    public static final double FIRST = DynamaxFx.FIRST;

    private static @Nullable Run run;

    private static final class Run {
        final ArenaShow.Show s;
        final String name;
        final double from, to, ratio, first, second;
        boolean beamed, caught, grew, thrown, burst, step1, step2, handed, aspectsHeld, aspectsShown;
        Vec3 flightFrom, flightTo;
        double flightR;

        Run(ArenaShow.Show s, String name) {
            this.s = s;
            this.name = name;
            from = s.fromScale > 0 ? s.fromScale : 1;
            to = s.toScale > 0 ? s.toScale : from;
            ratio = to / from;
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

        double outAt() {
            return burstAt() + DynamaxFx.EMERGE;
        }
    }

    private DynamaxShow() {
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    static void start(ArenaShow.Show s) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || s.pokemon < 0 ? null : mc.level.getEntity(s.pokemon);
        String name = e instanceof PokemonEntity mon ? mon.getPokemon().getSpecies().getName() : "its Pokemon";
        Run r = new Run(s, name);
        if (run != null) handOver(run, "a new Dynamax");
        run = r;
        if (!RaidDenPlus.LOGGER.isDebugEnabled()) return;
        double g = s.gesture - s.got;
        double b = r.burstAt() - s.got;
        RaidDenPlus.LOGGER.debug(
                "{} {} ({}): scale {} -> {} ({}x); out at {}x, then {}x, then {}x (each step x{}); "
                        + "beam {}, in the ball {}, ball grows {}-{}, thrown {}, burst {}, steps {} and {}, settled {} (s after Transform)",
                name, s.gmax ? "Gigantamaxes" : "Dynamaxes", e == null ? "NOT here" : "id " + s.pokemon, f(r.from), f(r.to), f(r.ratio),
                f(r.first), f(r.second), f(r.ratio), f(r.ratio > FIRST ? Math.sqrt(r.ratio / FIRST) : 1), f(g + DynamaxGesture.BEAM_FROM),
                f(g + DynamaxGesture.CATCH), f(g + DynamaxGesture.GROW_FROM), f(g + DynamaxGesture.GROW_TO), f(g + DynamaxGesture.RELEASE),
                f(b), f(b + STEP1), f(b + STEP2), f(b + SETTLED));
    }

    static void retime(ArenaShow.Show s) {
        Run r = run;
        if (r != null && r.s == s) {
            RaidDenPlus.LOGGER.debug("{}: moved to the server's timing (burst {} s after Transform)", r.name, f(r.burstAt() - s.got));
        }
    }

    static void clear() {
        Run r = run;
        if (r != null) handOver(r, "cleared");
        run = null;
    }

    static double size(Run r, double t) {
        double g = r.g();
        double b = r.outAt();
        if (t < b) return DynamaxFx.recallSize(t - g, DynamaxGesture.BEAM_REACH, DynamaxGesture.CATCH);
        return DynamaxFx.outSize(t - b, r.ratio);
    }

    public static boolean hides(Entity e) {
        Run r = run;
        if (r == null || e.getId() != r.s.pokemon || !(e instanceof PokemonEntity)) return false;
        double t = now();
        return t >= r.g() + DynamaxGesture.CATCH && t < r.outAt();
    }

    public static boolean holdsAspects(PokemonEntity e) {
        Run r = run;
        if (r == null || e.getId() != r.s.pokemon) return false;
        if (now() >= r.outAt() || r.aspectsShown) return false;
        if (!r.aspectsHeld) {
            r.aspectsHeld = true;
            RaidDenPlus.LOGGER.debug("{}: aspects update held until it comes out of the ball{}", r.name,
                    r.s.gmax ? " (Gigantamax form)" : "");
        }
        return true;
    }

    public static boolean holding(Entity e) {
        Run r = run;
        return r != null && e.getId() == r.s.pokemon && !r.aspectsShown && now() < r.outAt();
    }

    static void frame() {
        Run r = run;
        if (r == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            run = null;
            return;
        }
        double t = now();
        double g = r.g();
        double b = r.burstAt();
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

    private static void throwBall(Minecraft mc, Run r, @Nullable PokemonEntity mon) {
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 held = BattleAnims.bigBallInWorld(r.s.trainer, r.g() + DynamaxGesture.RELEASE - 1e-3, partial);
        r.flightR = BattleAnims.bigBallRadius(r.s.trainer);
        Vec3 spot = r.s.behind != null ? r.s.behind : mon != null ? mon.position() : held;
        r.flightFrom = held != null ? held : spot.add(0, 1, 0);
        r.flightTo = spot.add(0, r.flightR, 0);
        log(r, "the Dynamax ball is thrown from %s, %.1f blocks to its spot (%.2f s, %.1f up)",
                held != null ? "the hands" : "its spot (trainer not posed)", r.flightFrom.distanceTo(r.flightTo), FLIGHT, APEX);
    }

    private static void burst(Run r, @Nullable PokemonEntity mon) {
        if (mon != null && r.aspectsHeld && !r.aspectsShown) {
            r.aspectsShown = true;
            BattleAnims.replayAspects(mon);
        }
        log(r, "the ball bursts on its spot: out at %.2fx its size%s", r.first, r.s.gmax ? " in its Gigantamax form" : "");
    }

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
        } else {
            log(r, "its Pokemon isn't here: nothing to hand over (%s)", why);
        }
    }

    interface Ball {
        void draw(Vec3 at, double roll, double yaw, double size);
    }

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

    private static DynamaxPalette palette(Run r) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        return e != null ? DynamaxPalette.of(e) : DynamaxPalette.of(r.name);
    }

    private static void draw(Run r, Minecraft mc, TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp, Ball ball) {
        double t = now();
        double g = r.g();
        double b = r.burstAt();
        Entity e = r.s.pokemon < 0 ? null : mc.level.getEntity(r.s.pokemon);
        double[] eye = xyz(cam);
        double[] er = xyz(eyeRight);
        double[] eu = xyz(eyeUp);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double b0 = g + DynamaxGesture.BEAM_FROM;
        double b1 = g + DynamaxGesture.BEAM_REACH;
        double c = g + DynamaxGesture.CATCH;
        if (e != null && t >= b0 && t < c + 0.25) {
            Vec3 hand = BattleAnims.ballInHand(r.s.trainer, partial);
            if (hand != null) {
                double h = Math.max(0.4, e.getBbHeight() * ownShare(r, e));
                Vec3 mid = e.getPosition(partial).add(0, Math.min(h, 2.5) * 0.5, 0);
                double reach = (t - b0) / (b1 - b0);
                double tail = (t - (c - 0.05)) / 0.25;
                double light = t < b1 ? 0 : t < c ? (t - b1) / (c - b1) : 1 - (t - c) / 0.25;
                DynamaxFx.beam(out, xyz(hand), xyz(mid), reach, tail, 3 / 16.0, light, Math.min(h, 2.5), t, eye, er, eu);
            }
        }
        if (r.thrown && r.flightFrom != null && t < b) {
            double u = Math.max(0, Math.min(1, (t - (g + DynamaxGesture.RELEASE)) / FLIGHT));
            Vec3 at = arc(r, u);
            double yaw = Math.toDegrees(Math.atan2(r.flightTo.x - r.flightFrom.x, r.flightTo.z - r.flightFrom.z));
            double roll = 300 * u;
            double grow = 1;
            double s = (t - (g + DynamaxGesture.RELEASE + FLIGHT)) / DynamaxFx.SIT;
            if (s > 0) {
                double hop = 0.55 * hop(s / 0.36) + 0.18 * hop((s - 0.36) / 0.2);
                double slow = Math.min(1, s / 0.62);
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

    private static double hop(double x) {
        return x <= 0 || x >= 1 ? 0 : 4 * x * (1 - x);
    }

    private static double ownShare(Run r, Entity e) {
        double now = e instanceof PokemonEntity p ? p.getPokemon().getScaleModifier() : r.from;
        return now > 1e-4 ? r.from / now : 1;
    }

    static boolean active() {
        return run != null;
    }

    static Vec3 arc(Run r, double u) {
        double[] p = DynamaxFx.arc(xyz(r.flightFrom), xyz(r.flightTo), u);
        return new Vec3(p[0], p[1], p[2]);
    }

    static double ratio() {
        Run r = run;
        return r == null ? Double.NaN : r.ratio;
    }

    private static String trainerName(Minecraft mc, Run r) {
        Entity e = mc.level == null || r.s.trainer < 0 ? null : mc.level.getEntity(r.s.trainer);
        return e == null ? "the trainer" : e.getName().getString();
    }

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
