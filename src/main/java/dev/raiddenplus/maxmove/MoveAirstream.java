package dev.raiddenplus.maxmove;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;

/**
 * Max Airstream, timed from Sword's eg766_shock sequence (60 frames a second). The user winds up a spiral of wind that runs over
 * the ground to the target as a tunnel, sweeps blades round it and blows apart over the field.
 */
final class MoveAirstream extends MaxMoveFx.Move {
    static final double LET_GO = 53 / 60.0, STORM = 117 / 60.0, BIGHIT = 153 / 60.0, BURST = 163 / 60.0, LAST = 289 / 60.0;
    private static final int WHITE = 0xFFFFFF, SKY = 0xC8E6FF, DARK = 0x201E26;

    private static final int AT = TOP + 1088, TUNNEL = AT, CORE = AT + 64, GLASS = AT + 128, NAVY = AT + 144, CYAN = AT + 160, DUST = AT + 192, SCOUR = AT + 320;
    /** Sheets of wind to a strip's length of the tunnel. */
    private static final int SHEETS = 8;
    private static final double STEP = 0.20;
    /** When each frame of the scoured ground starts, in seconds after the burst. */
    private static final double[] SCOUR_AT = {0, 0.05, 0.12, 0.22, 2.0, 2.3, 2.5, 2.7};

    MoveAirstream() {
        super("maxairstream", "Max Airstream", 766, 6.4);
    }

    @Override
    public double launch() {
        return LET_GO;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the spiral gathers", 0), new Beat("the wind let go", LET_GO), new Beat("the storm at the target", STORM),
                new Beat("hit: the big gust", BIGHIT), new Beat("its burst", BURST), new Beat("shock: wind over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("airstream", 6 / 60.0, Cue.ALWAYS), new Cue("airstream_shock", 294 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, LET_GO + 0.1, MaxMoveCam.USER, MaxMoveCam.pose(8, 2.35, 0.45, 0.52, 56), MaxMoveCam.pose(14, 2.1, 0.5, 0.52, 56)),
                MaxMoveCam.shot(LET_GO + 0.1, 1.6, MaxMoveCam.USER, MaxMoveCam.pose(32, 2.1, 0.7, 0.5, 62, 0.12), MaxMoveCam.pose(42, 2.5, 0.85, 0.45, 62, 0.24)),
                MaxMoveCam.shot(1.6, BIGHIT - 0.1, MaxMoveCam.TARGET, MaxMoveCam.pose(48, 4.0, 0.8, 0.8, 62), MaxMoveCam.pose(54, 3.7, 0.8, 0.85, 62)),
                MaxMoveCam.shot(BIGHIT - 0.1, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(58, 3.9, 1.2, 0.7, 64), MaxMoveCam.pose(72, 4.5, 1.8, 0.6, 64)),
                MaxMoveCam.ending(LAST, 6.4)};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        spiral(s, p, t);
        if (t >= LET_GO && t < LAST + 0.42) tunnel(s, p, s.target(), t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    /** The spiral facing the foe, its middle set back a little so it makes a cone. */
    private static void spiral(Scene s, Painter p, double t) {
        double ku = s.ku(), left = quarter(1 - smooth((t - LET_GO) / 0.3));
        if (left <= 0) return;
        double[] front = s.atStart(0.16, 0.5);
        double gather = smooth(t / 0.35), away = 1 + 0.9 * smooth((t - LET_GO) / 0.3), turn = -t * 7;
        // closes in over the first second (Sword's scale keys), then a tighter one inside it
        double r = ku * 0.62 * lerp(1.7, 1, smooth(t / 0.7)) * away;
        for (int arm = 0; arm < 3; arm++) wind(s, p, front, r, turn + arm * 2 * Math.PI / 3, 1.5, 0.46, argb(WHITE, gather * left), t);
        if (t > 25 / 60.0) {
            double in = smooth((t - 25 / 60.0) / 0.25);
            for (int arm = 0; arm < 2; arm++) wind(s, p, front, r * 0.5 * in, turn * 1.5 + arm * Math.PI + 0.5, 1.2, 0.42, argb(SKY, left), t);
        }
        corona(p, front, p.fit(front, ku * (0.08 + 0.14 * smooth((t - LET_GO + 0.25) / 0.25)) * away), t, argb(WHITE, quarter(0.4 + t) * left * p.nearFade(front)));
        p.light(front, p.fit(front, ku * (0.10 + 0.12 * smooth((t - LET_GO + 0.25) / 0.25)) * gather), SKY, 0.7 * left);
        rising(s, p, s.user.feet(), waist(s) * 1.6, ku * 0.7, 10, 0.5, t, 0, LET_GO, SPARK, ku * 0.03, new int[]{WHITE, SKY}, 602);
    }

    /** One arm of the spiral: a ribbon from the rim in to the middle over turns turns, its width growing with its distance out. */
    private static void wind(Scene s, Painter p, double[] mid, double r, double turn, double turns, double wide, int argb, double t) {
        int n = 26;
        double[][] a = new double[n + 1][], b = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double k = (double) i / n, d = r * Math.pow(1 - k, 1.25) + r * 0.04, g = turn + k * turns * 2 * Math.PI, w = d * wide * Math.min(1, k * 6 + 0.1);
            a[i] = on(s, mid, d + w * 0.5, g, (d - r) * 0.45);
            b[i] = on(s, mid, Math.max(0, d - w * 0.5), g, (d - r) * 0.45 - w * 0.25);
        }
        band(p, a, b, GLASS, 16, 10, -t * 50, argb, false);
    }

    /** A point d out from mid at angle g in the plane facing the foe, moved towards it by along. */
    private static double[] on(Scene s, double[] mid, double d, double g, double along) {
        double c = Math.cos(g) * d, u = Math.sin(g) * d;
        return new double[]{mid[0] + s.side[0] * c + s.fwd[0] * along, mid[1] + u, mid[2] + s.side[2] * c + s.fwd[2] * along};
    }

    /** The tunnel's radius over a target: it swallows one the user's size or smaller, and most of a giant. */
    private static double radius(Scene s, Body b) {
        double kt = s.kt(b);
        return Math.max(kt * 0.85, Math.min(kt * 1.05, s.ku() * 1.3));
    }

    private static void tunnel(Scene s, Painter p, Body b, double t) {
        double w0 = s.ku() * 0.42, w1 = radius(s, b);
        double[] from = s.atStart(0.1, 0.4), over = {b.x(), b.y() + w1 * 0.86, b.z()};
        double past = w1 * 2.6, len = Math.max(1e-3, len(sub(over, from)));
        // it runs on past the target, lets go of the user after the hit, and blows apart at the end
        double head = t < STORM ? len * lerp(smooth((t - LET_GO) / (STORM - LET_GO)), clamp01((t - LET_GO) / (STORM - LET_GO)), 0.6) : len + past * outCubic((t - STORM) / 0.35);
        double gone = smooth((t - LAST) / 0.4), open = 1 + 0.9 * gone, left = quarter(1 - gone);
        double tail = t < BURST ? 0 : Math.max(0, len - w1 * 2.2) * smooth((t - BURST) / 0.8);
        double[] way = mul(sub(over, from), 1 / len);
        // points 8 texels apart, so the texels stay square as the tunnel widens
        double[][] at = new double[64][];
        double[] w = new double[64];
        int n = 0;
        for (double d = tail; n < 64; n++) {
            double wide = lerp(w0, w1, Math.pow(clamp01(d / len), 1.3)) * open;
            boolean end = d >= head || n == 63;
            d = Math.min(d, head);
            at[n] = along(s, from, way, over, len, d);
            // pointed at the running end, and where it has let go of the user
            double tip = t < STORM + 0.35 ? Math.sqrt(clamp01((head - d) / (wide * 0.9) + 0.06)) : 1, back = t < BURST ? 1 : 0.35 + 0.65 * clamp01((d - tail) / (w1 * 1.5));
            w[n] = wide * tip * back;
            d += wide * 0.40;
            if (end) {
                n++;
                break;
            }
        }
        if (n < 2) return;
        double[][] points = Arrays.copyOf(at, n);
        double spin = Math.floor(t * 60) * 0.11;
        tube(p, points, (i, x, g) -> w[i] * 0.74, CORE, t * 110, -spin * 0.7, argb(WHITE, left), NEAR);
        tube(p, points, (i, x, g) -> w[i] * (1 + STEP * 0.5 - STEP * frac(x / LOOP * SHEETS + g * 2)), TUNNEL, t * 60, -spin, argb(WHITE, left), NEAR);
        // thin arcs flung round it
        for (int i = 0; i < 5; i++) {
            double c = t * 1.7 + i * 0.2, k = frac(c), d = tail + (head - tail) * hash(s.seed + 603, (long) Math.floor(c) * 8 + i), wide = lerp(w0, w1, Math.pow(clamp01(d / len), 1.3)) * open;
            arc(s, p, along(s, from, way, over, len, d), wide * (1.12 + 0.25 * k), 2 * Math.PI * hash(s.seed + 604, i) - t * 9, 1.9, wide * 0.10 * (1 - k * 0.6), wide * 0.25, GLASS, t,
                    argb(WHITE, quarter(1.3 - k) * left));
        }
    }

    /** A point d blocks along the tunnel: straight to over the target, then level past it. */
    private static double[] along(Scene s, double[] from, double[] way, double[] over, double len, double d) {
        return d <= len ? add(from, mul(way, d)) : add(over, mul(s.fwd, d - len));
    }

    private static double frac(double x) {
        return x - Math.floor(x);
    }

    /**
     * A crescent swept round the wind's path about mid, span radians long and half wide at its middle, leaning along the path by
     * lean.
     */
    private static void arc(Scene s, Painter p, double[] mid, double r, double g0, double span, double half, double lean, int strip, double t, int argb) {
        int n = 14;
        double[][] a = new double[n + 1][], b = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double k = (double) i / n, w = half * Math.sin(Math.PI * Math.pow(k, 0.7)), g = g0 + span * k, m = lean * (k - 0.5) * 2;
            a[i] = on(s, mid, r + w, g, m + w * 0.6);
            b[i] = on(s, mid, r - w, g, m - w * 0.6);
        }
        band(p, a, b, strip, 16, 8, t * 40, argb, false);
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b), r = radius(s, b), since = t - BIGHIT, wide = kt * 1.5 + r * 2.4;
        double[] foot = {b.x(), b.y() + 0.02 + kt * 0.002, b.z()};
        if (t >= BURST) {
            // the scoured ground and two rings rolling out of it
            double u = t - BURST, left = quarter(1 - smooth((t - LAST - 0.3) / 0.4));
            int f = 0;
            while (f + 1 < SCOUR_AT.length && u >= SCOUR_AT[f + 1]) f++;
            ground(p, foot, wide * (0.94 + 0.06 * clamp01(u)), Math.floor(u * 20) * 0.05, 128 * (f % 2), SCOUR + 128 * (f / 2), 128, argb(WHITE, left));
            for (int i = 0; i < 2 && u < 1.4; i++)
                wave(p, new double[]{foot[0], foot[1] + 0.01, foot[2]}, wide * 1.1, (u - 0.22 * i) * 1.4, look("maxairstream", 0, 0), i * 2.0, quarter((1.4 - u) / 0.3));
        }
        dust(s, p, b, t, kt, r);
        if (since >= 0) {
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            double[] over = {b.x(), b.y() + r * 0.86, b.z()};
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.2, WHITE, flash * 0.8);
            // a navy and a cyan blade swept right round the tunnel, then smaller ones
            double u = since / 0.7;
            if (u < 1) {
                double w = r * 0.34 * (1 - 0.7 * u * u), open = r * (1.22 + 0.25 * u), g = 2.6 - 4.4 * outCubic(u);
                arc(s, p, over, open, g, 2.5, w, r * 0.35, NAVY, t, argb(WHITE, quarter(1.25 - u)));
                arc(s, p, add(over, mul(s.fwd, r * 0.5)), open * 1.1, g + 2.9, 2.3, w * 0.7, r * 0.35, CYAN, t, argb(WHITE, quarter(1.25 - u)));
            }
            for (int i = 0; i < 3; i++) {
                double k = (t - BIGHIT - 0.75 - 0.45 * i) / 0.5;
                if (k < 0 || k >= 1) continue;
                arc(s, p, add(over, mul(s.fwd, r * (hash(s.seed + 605, i) * 2 - 1))), r * (1.18 + 0.2 * k), 6 * hash(s.seed + 606, i) - 4 * outCubic(k), 1.8, r * 0.13 * (1 - 0.6 * k), r * 0.3,
                        i % 2 == 0 ? CYAN : NAVY, t, argb(WHITE, quarter(1.2 - k)));
            }
            burst(s, p, b.at(0.35), kt * 4.2, kt * 3, 18, t - BURST, 1.0, SHARD, kt * 0.11, new int[]{DARK, 0x3A3840}, false, 621);
        }
        shock(s, p, t - LAST, SKY, WHITE, 3.6);
        if (s.hit && t >= LAST) {
            // the rest of the tunnel flies off in crescents
            double u = t - LAST, left = quarter(1 - smooth((u - 0.45) / 0.45));
            for (int i = 0; i < 6 && left > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 631, i)) / 6, d = r * (0.9 + 3.2 * outCubic(u / 0.9)), w = r * 0.16 * (1 - 0.6 * clamp01(u / 0.9));
                crescent(p, new double[]{b.x(), b.y() + r * (0.25 + 1.1 * u), b.z()}, d, az + u * 1.6, 0.85, w, r, t, argb(WHITE, left));
            }
        }
    }

    /** A crescent standing round the vertical, rising along its length. */
    private static void crescent(Painter p, double[] mid, double r, double g0, double span, double half, double rise, double t, int argb) {
        int n = 10;
        double[][] a = new double[n + 1][], b = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double k = (double) i / n, w = half * Math.sin(Math.PI * Math.pow(k, 0.6)), g = g0 + span * k, y = mid[1] + rise * k * k;
            a[i] = new double[]{mid[0] + Math.cos(g) * (r + w * 0.5), y + w, mid[2] + Math.sin(g) * (r + w * 0.5)};
            b[i] = new double[]{mid[0] + Math.cos(g) * (r - w * 0.5), y - w, mid[2] + Math.sin(g) * (r - w * 0.5)};
        }
        band(p, a, b, GLASS, 16, 12, t * 40, argb, false);
    }

    /** Grey dust along both sides of the tunnel's foot with black bits flying up out of it, thrown out wide at the end. */
    private static void dust(Scene s, Painter p, Body b, double t, double kt, double r) {
        if (t >= STORM - 0.15 && t < LAST + 0.1) {
            for (int i = 0; i < 18; i++) {
                double c = (t - STORM + 0.15) / 0.75 - hash(s.seed + 611, i), k = frac(c);
                if (c < 0) continue;
                long gen = (long) Math.floor(c) * 32 + i;
                double go = ((i / 2 + hash(s.seed + 612, gen)) / 9 * 4.6 - 1.9) * r, size = r * (0.32 + 0.20 * hash(s.seed + 613, gen)) * (0.6 + 0.5 * outCubic(k * 2));
                double out = r * (0.62 + 0.3 * hash(s.seed + 614, gen) + 0.45 * k) * (i % 2 == 0 ? 1 : -1);
                double[] at = {b.x() + s.fwd[0] * go + s.side[0] * out, b.y() + size * 0.72 + r * 0.22 * k, b.z() + s.fwd[2] * go + s.side[2] * out};
                billow(p, at, size, (int) (gen & 3), k > 0.7, quarter((1 - k) * 5));
                if (i % 2 == 0) p.spin(SHARD, add(at, new double[]{0, size * (0.6 + 1.2 * k), 0}), r * 0.05, t * 9 + i, argb(DARK, 1), false);
            }
        }
        double u = (t - LAST) / 1.25;
        if (!s.hit || u < 0 || u >= 1) return;
        for (int i = 0; i < 20; i++) {
            double az = 2 * Math.PI * (i + 0.7 * hash(s.seed + 615, i)) / 20, d = kt * (1.2 + (3.1 + 0.9 * hash(s.seed + 616, i)) * outCubic(u));
            double size = kt * (0.42 + 0.22 * hash(s.seed + 617, i)) * (0.7 + 0.3 * outCubic(u * 2));
            billow(p, new double[]{b.x() + Math.cos(az) * d, b.y() + size * 0.75 + kt * 0.25 * u, b.z() + Math.sin(az) * d}, size, i & 3, u > 0.6, quarter((1 - u) * 3));
        }
    }

    /** One of the four billows, whole or breaking up. */
    private static void billow(Painter p, double[] at, double half, int which, boolean torn, double a) {
        square(p, at, half, 0, 64 * which, DUST + (torn ? 64 : 0), 64, argb(WHITE, a * quarter(p.nearFade(at))), false);
    }
}
