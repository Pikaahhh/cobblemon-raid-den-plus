package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;

/**
 * Max Knuckle, timed from Sword's eg761_shock sequence (60 frames a second). The user's punch bursts in shards of light, a great
 * red fist comes down on the target out of the sky, and the ground bursts out from under it and is left a burning crater.
 */
final class MoveKnuckle extends MaxMoveFx.Move {
    static final double AURA = 2 / 60.0, PUNCH = 41 / 60.0, GLINT = 78 / 60.0, HAND = 111 / 60.0, HIT = 189 / 60.0, BLOWN = 194 / 60.0, LAST = 289 / 60.0;
    private static final int ORANGE = 0xFF8A1E, GOLD = 0xFFD040, PALE = 0xFFF2B0, WHITE = 0xFFFFFF, CYAN = 0x50D0FF;
    private static final int[] RAINBOW = {0xFF5A5A, 0xFFB040, 0xFFF060, 0x7CFF8A, 0x6AD8FF, 0xB48CFF, 0xFF8AE0};

    private static final int AT = TOP + 2848, SKIN = AT, SHARDS = AT + 64, FIRE = AT + 128, FIRE_CORE = AT + 192, BLOW = AT + 256, CRATER = AT + 448;
    /** When each frame of the ground starts, in seconds after it bursts. The last two are the crater it leaves. */
    private static final double[] CRATER_AT = {0, 0.05, 0.13, 0.35, 0.75, 1.15, LAST - BLOWN + 0.02, LAST - BLOWN + 0.35};
    /** How high over the target the fist comes from and how far off to its side, times its size. */
    static final double DROP_FROM = 4.2, SLANT = 2.6;

    MoveKnuckle() {
        super("maxknuckle", "Max Knuckle", 761, 6.4);
    }

    @Override
    public double launch() {
        return PUNCH;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("power welling up", AURA), new Beat("the punch's burst", PUNCH), new Beat("a glint over the target", GLINT),
                new Beat("the fist coming down", HAND), new Beat("hit: the ground bursts", HIT), new Beat("shock: the crater glows", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("knuckle", 10 / 60.0, Cue.ALWAYS), new Cue("knuckle_shock", 258 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, PUNCH - 0.03, MaxMoveCam.USER, MaxMoveCam.pose(12, 1.9, 0.3, 0.52, 58), MaxMoveCam.pose(8, 1.6, 0.35, 0.55, 58)),
                MaxMoveCam.shot(PUNCH - 0.03, GLINT, MaxMoveCam.USER, MaxMoveCam.pose(6, 2.1, 0.3, 0.55, 62), MaxMoveCam.pose(2, 2.35, 0.35, 0.55, 62)),
                MaxMoveCam.shot(GLINT, HIT - 0.6, MaxMoveCam.TARGET, MaxMoveCam.pose(20, 4.4, 0.35, 2.7, 64), MaxMoveCam.pose(24, 4.6, 0.5, 2.3, 64)),
                MaxMoveCam.shot(HIT - 0.6, HIT, MaxMoveCam.TARGET, MaxMoveCam.pose(22, 4.6, 1.3, 1.5, 62), MaxMoveCam.pose(20, 4.0, 1.3, 0.8, 62)),
                MaxMoveCam.shot(HIT, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 4.0, 2.0, 0.6, 64), MaxMoveCam.pose(10, 5.0, 2.4, 0.7, 64)),
                MaxMoveCam.ending(LAST, 6.4)};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private static final Look POWER = look(new double[][]{{0, ORANGE}}, new double[][]{{0, PALE}}, HEAT, 0xE85008, 0xFFD040, SPARK, GOLD);

    private static void user(Scene s, Painter p, double t) {
        if (t > GLINT + 0.3) return;
        double ku = s.ku(), since = t - PUNCH;
        windup(s, p, t, AURA, PUNCH, POWER, since < 0, 1.25);
        if (since < 0) return;
        // the punch's burst: rings of light, with ragged shards and streaks flying out of them
        double[] fist = s.atStart(0.15);
        double near = p.nearFade(fist), left = quarter((GLINT - t) / 0.2);
        p.glow(fist, ku * 0.34, PALE, window(t, PUNCH, PUNCH + 0.35, 0.03, 0.25));
        for (int i = 0; i < 2; i++) {
            double u = (since - 0.10 * i) / 0.4;
            if (u >= 0 && u < 1) corona(p, fist, p.fit(fist, ku * (0.25 + 0.75 * outCubic(u))), t + i, argb(i == 0 ? PALE : ORANGE, quarter(1.2 - u) * near));
        }
        double out = outCubic(since / 0.45);
        for (int i = 0; i < 26; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 311, i)) / 26, lean = 0.1 + 0.5 * hash(s.seed + 312, i);
            double[] dir = norm(add(add(mul(s.side, Math.cos(az)), new double[]{0, Math.sin(az), 0}), mul(s.fwd, lean)));
            double len = ku * (0.75 + 0.85 * hash(s.seed + 313, i));
            double[] tip = add(fist, mul(dir, len * out));
            if (i % 2 == 0) {
                // the near shards are the biggest, and they get smaller as they go
                double half = ku * (0.10 + 0.09 * hash(s.seed + 314, i)) * (4 - Math.floor(clamp01(since / 0.6) * 3.99)) / 4;
                square(p, tip, half, Math.floor(since * 12) * 0.35 * (i % 4 == 0 ? 1 : -1) + i, 64 * (i / 2 % 4), SHARDS, 64, argb(WHITE, left * quarter(p.nearFade(tip))), false);
            } else {
                double a = window(t, PUNCH, PUNCH + 0.5, 0.03, 0.3);
                p.ribbon(STREAK, add(fist, mul(dir, len * 0.35 * out)), add(fist, mul(dir, len * 1.25 * out)), ku * 0.045, argb(i % 3 == 0 ? WHITE : RAINBOW[i / 2 % RAINBOW.length], 0.95 * a * p.nearFade(tip)), true);
            }
        }
        burst(s, p, fist, ku * 2.6, ku * 1.5, 20, since, 0.6, SPARK, ku * 0.04, RAINBOW, true, 315);
    }

    /**
     * The fist's blocks, in shares of its half width: from and to across the knuckles, out of the back of the hand, and along the
     * way it flies (knuckles near 0), then its shade. None runs into another, so they sort.
     */
    private static final double[][] BLOCKS = {
            {-0.92, 0.92, -0.12, 0.50, -1.35, -0.45, 0.86}, {-0.60, 0.60, -0.02, 0.40, -1.80, -1.35, 0.72},
            {-0.93, -0.53, -0.46, 0.38, -0.41, 0.00, 1.0}, {-0.44, -0.04, -0.50, 0.50, -0.41, 0.13, 1.0}, {0.05, 0.45, -0.52, 0.54, -0.41, 0.17, 1.0}, {0.54, 0.94, -0.48, 0.46, -0.41, 0.06, 1.0},
            {-0.91, -0.55, -0.46, -0.16, -0.98, -0.45, 0.80}, {-0.42, -0.06, -0.50, -0.16, -0.98, -0.45, 0.80}, {0.07, 0.43, -0.50, -0.16, -0.98, -0.45, 0.80},
            {0.56, 1.06, -0.60, -0.16, -1.20, -0.45, 0.92}, {0.10, 1.00, -0.80, -0.56, -0.36, -0.06, 0.95}};
    /** Texels of skin to its half width, and its faces' shades: sides, back of the hand, underside, knuckles, end of the arm. */
    private static final double DENSE = 14;
    private static final double[] SHADE = {0.62, 1.0, 0.46, 0.90, 0.62};

    /** The fist with its knuckles at at, half wide, flying along way. The folds of its skin slide back along it. */
    private static void fist(Painter p, double[] at, double half, double[] way, double t) {
        double level = Math.sqrt(way[0] * way[0] + way[2] * way[2]), yaw = Math.atan2(-way[0], way[2]), pitch = Math.atan2(-way[1], level);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double[] ax = {cy, 0, sy}, ay = {-sy * sp, cp, cy * sp}, az = {-sy * cp, -sp, cy * cp};
        double[][] axes = {ax, ay, az};
        int frame = 64 * Math.floorMod((int) Math.floor(t * 10), 4);
        for (double[] k : BLOCKS) {
            double[] mid = new double[3], size = new double[3];
            for (int d = 0; d < 3; d++) {
                mid[d] = (k[d * 2] + k[d * 2 + 1]) / 2;
                size[d] = (k[d * 2 + 1] - k[d * 2]) / 2;
            }
            double[] c = add(at, mul(add(add(mul(ax, mid[0]), mul(ay, mid[1])), mul(az, mid[2])), half));
            p.shell(SOLID, c, (size[0] + 0.07) * half, (size[1] + 0.07) * half, (size[2] + 0.07) * half, yaw, pitch, argb(0xFFB030, 1));
            for (int f = 0; f < 6; f++) {
                int n = f / 2, i = n == 0 ? 2 : 0, j = n == 1 ? 2 : 1, sgn = f % 2 == 0 ? 1 : -1;
                double[] face = mul(axes[n], sgn * size[n] * half), q = add(c, face);
                if (dot(face, sub(p.eye, q)) <= 0) continue;
                // its part of the skin, at one density all over
                double x0 = part(mid[i] * DENSE + 32, size[i] * DENSE), y0 = part(mid[j] * DENSE + 40, size[j] * DENSE);
                double own = k[6] * (n == 0 ? SHADE[0] : n == 1 ? SHADE[sgn > 0 ? 1 : 2] : sgn < 0 ? SHADE[4] : k[6] == 0.86 ? 0.35 : SHADE[3]);
                double[] a = mul(axes[i], size[i] * half), b = mul(axes[j], size[j] * half);
                p.piece(new double[]{q[0] - a[0] + b[0], q[1] - a[1] + b[1], q[2] - a[2] + b[2], q[0] + a[0] + b[0], q[1] + a[1] + b[1], q[2] + a[2] + b[2],
                                q[0] + a[0] - b[0], q[1] + a[1] - b[1], q[2] + a[2] - b[2], q[0] - a[0] - b[0], q[1] - a[1] - b[1], q[2] - a[2] - b[2]},
                        frame + x0, SKIN + y0, frame + x0 + size[i] * 2 * DENSE, SKIN + y0 + size[j] * 2 * DENSE, shade(0xFFFFFFFF, own), false);
            }
        }
    }

    /** Where a face of that half size starts in the 64 texels of skin, kept inside them. */
    private static double part(double mid, double half) {
        double from = mid - half;
        from -= Math.floor(from / 64) * 64;
        return Math.min(from, 64 - half * 2);
    }

    private static void fall(Scene s, Painter p, Body b, double t, double kt) {
        // it comes from high over the target, off to its left and a little behind, so it crosses the shot
        double[] start = add(new double[]{b.x(), b.y() + kt * DROP_FROM, b.z()}, add(mul(s.side, -kt * SLANT), mul(s.fwd, kt * 0.6)));
        double glint = window(t, GLINT, HAND + 0.1, 0.08, 0.2);
        if (glint > 0) {
            p.spin(FLASH, start, kt * 0.8 * glint, Math.floor(t * 12) * 0.2, argb(WHITE, 1), true);
            corona(p, start, kt * 0.45 * glint, t, argb(GOLD, quarter(glint)));
            p.light(start, kt * 0.4, GOLD, glint);
        }
        if (t < HAND || t >= HIT + 0.06) return;
        double u = Math.min(1, (t - HAND) / (HIT - HAND)), go = inCubic(u) * 0.75 + u * 0.25, half = kt * (0.75 + 0.45 * smooth(u));
        double[] to = add(b.at(0.25), mul(s.side, kt * 0.1)), way = norm(sub(to, start)), at = lerp(start, to, go);
        fist(p, at, half, way, t);
        // the fire rolling back off it, fat at the wrist and torn to a tail
        double run = len(sub(at, start)), back = Math.min(run + half * 1.2, half * 5.5);
        int n = (int) Math.max(4, Math.min(16, Math.round(back / (half * 0.36))));
        double[][] line = line(sub(at, mul(way, half * 0.85)), sub(at, mul(way, half * 0.85 + back)), n);
        Wide w = (i, x, g) -> {
            double k = (double) i / n, puff = 0.10 * Math.sin(x / LOOP * 2 * Math.PI * 5 + Math.round(g * 4) * 1.6);
            return half * (k < 0.16 ? 0.70 + 2.4 * k : 1.08 - 1.0 * Math.pow((k - 0.16) / 0.84, 1.3)) * (1 + puff);
        };
        // only from behind its knuckles, where the near half of the fire covers the wrist
        tube(p, line, (i, x, g) -> w.at(i, x, g) * 0.72, FIRE_CORE, t * 150, t * 2, argb(WHITE, 1), NEAR);
        tube(p, line, w, FIRE, t * 110, -t * 2, argb(WHITE, 1), NEAR);
        // long thin streaks beside it, cyan and white
        double[] across = norm(cross(way, new double[]{0, 1, 0})), over = cross(across, way);
        for (int i = 0; i < 20; i++) {
            double c = t * 2.4 + hash(s.seed + 321, i), k = c - Math.floor(c), az = 2 * Math.PI * (i + hash(s.seed + 322, (long) Math.floor(c) * 32 + i)) / 20, d = half * (1.25 + 0.5 * hash(s.seed + 323, i));
            double[] off = add(mul(across, Math.cos(az) * d), mul(over, Math.sin(az) * d)), a = add(sub(at, mul(way, half * (4 * k - 1.2))), off);
            // never across the front of it
            if (dot(off, norm(sub(p.eye, at))) > half * 0.35) continue;
            p.ribbon(STREAK, a, sub(a, mul(way, half * 3.0)), half * 0.07, argb(i % 3 == 2 ? WHITE : CYAN, 0.9 * quarter(1.3 - k)), true);
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b), since = t - BLOWN, lift = kt * 0.002;
        fall(s, p, b, t, kt);
        if (t < HIT) return;
        double[] foot = {b.x(), b.y() + 0.02 + lift, b.z()};
        double flash = t < BLOWN ? (t - HIT) / (BLOWN - HIT) : 1 - since / 0.4;
        if (flash > 0) p.lightOn(b, 0.3, kt * 1.8, PALE, flash);
        if (since < 0) return;
        double[] mid = p.onFront(b, 0.3);
        if (since < 0.4) corona(p, mid, p.fit(mid, kt * (0.8 + 2.4 * outCubic(since / 0.35))), t, argb(PALE, quarter(1.1 - since / 0.4) * p.nearFade(mid)));
        // the ground: burning splinters, then the crater
        int f = 0;
        while (f + 1 < CRATER_AT.length && since >= CRATER_AT[f + 1]) f++;
        double gone = quarter(1 - smooth((t - LAST - 1.1) / 0.4));
        ground(p, foot, kt * 4.8, 0.3, 128 * (f % 2), CRATER + 128 * (f / 2), 128, argb(WHITE, gone));
        // walls of spikes round the middle, one after another, the first the tallest
        for (int i = 0; i < 4; i++) {
            double u = (since - new double[]{0, 0.10, 0.45, 0.85}[i]) / (i < 2 ? 0.75 : 0.65);
            if (u < 0 || u >= 1) continue;
            double r = kt * (lerp(0.7, 2.2 + 0.45 * i, outCubic(u)) - (i > 1 ? 0.6 : 0)), h = kt * (i == 0 ? 1.5 : i == 1 ? 1.0 : 0.7) * (u < 0.12 ? 0.4 + 5 * u : 1.06 - 0.5 * u);
            lathe(p, SPREAD, foot, r, h, i * 2.4, BLOW + 32 * (int) (u * 6), 32, 32, 1, argb(WHITE, quarter(1.5 - u)), false, BOTH);
        }
        if (t < LAST + 0.1) for (int i = 0; i < 3; i++)
            wave(p, new double[]{foot[0], foot[1] + lift, foot[2]}, kt * 4.2, (since - 0.3 * i) * 1.5, look("maxknuckle", 0, 0), i * 1.3, quarter((LAST + 0.1 - t) / 0.2));
        rays(s, p, b, t, kt);
        // shards of fire, rock and sparks thrown off it
        for (int i = 0; i < 16 && since < 1.3; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 331, i)) / 16, v = kt * (2.0 + 1.8 * hash(s.seed + 332, i)), up = kt * (2.6 + 2.6 * hash(s.seed + 333, i)), y = up * since - kt * 3.6 * since * since;
            if (y < -0.1) continue;
            double[] at = {b.x() + Math.cos(az) * (v * since + kt * 0.4), b.y() + y + kt * 0.1, b.z() + Math.sin(az) * (v * since + kt * 0.4)};
            square(p, at, kt * (0.16 + 0.16 * hash(s.seed + 334, i)), Math.floor(since * 12) * 0.5 * (i % 2 == 0 ? 1 : -1) + i, 64 * (i % 4), SHARDS, 64, argb(WHITE, quarter(p.nearFade(at))), false);
        }
        MoveGeyser.rocks(s, p, b, since, kt, 10, 0.1, 1.0, 0xFF6E6058, 335);
        rising(s, p, foot, kt * 2.6, kt * 1.6, 30, 0.8, t, BLOWN + 0.3, LAST + 0.3, SPARK, kt * 0.055, new int[]{GOLD, ORANGE, PALE}, 351);
        shock(s, p, t - LAST, ORANGE, GOLD, 3.6);
    }

    /** The outline of the wall the spikes stand on (eg761_wave01_m), leaning well out. */
    private static final double[][] SPREAD = {{1.55, 1}, {1.22, 0.55}, {1, 0}};

    /** Broad rays of light fanning up out of the middle, and the line of light they leave. */
    private static void rays(Scene s, Painter p, Body b, double t, double kt) {
        double since = t - BLOWN, u = since / 1.35;
        double[] from = {b.x(), b.y() + kt * 0.05, b.z()};
        for (int i = 0; i < 10 && u < 1; i++) {
            double born = 0.22 * hash(s.seed + 341, i), k = (since - born) / (1.05 - born);
            if (k < 0 || k >= 1) continue;
            double az = 2 * Math.PI * (i + 0.6 * hash(s.seed + 342, i)) / 10 + since * 0.25, tilt = 0.12 + 0.62 * hash(s.seed + 343, i), long_ = kt * (4.0 + 2.5 * hash(s.seed + 344, i)) * outCubic(k * 4);
            double[] dir = {Math.cos(az) * Math.sin(tilt), Math.cos(tilt), Math.sin(az) * Math.sin(tilt)}, side = norm(cross(dir, sub(p.eye, from)));
            // narrowing to nothing as it goes, with hard edges
            double wide = (0.07 + 0.07 * hash(s.seed + 345, i)) * (k < 0.5 ? 1 : 1 - smooth((k - 0.5) / 0.5));
            int n = 12;
            double[][] a = new double[n + 1][], c = new double[n + 1][];
            for (int j = 0; j <= n; j++) {
                double d = kt * 0.15 + long_ * j / n;
                double[] m = add(from, mul(dir, d)), o = mul(side, kt * 0.03 + d * wide);
                a[j] = add(m, o);
                c[j] = sub(m, o);
            }
            band(p, a, c, FIRE_CORE + 16 * (i % 4), 16, 12, t * 120, argb(i % 3 == 0 ? WHITE : i % 3 == 1 ? PALE : 0xFFC030, 1), false);
        }
        // the beam straight up, thinning to a line that stands till the end
        double r = kt * keyed(new double[][]{{0, 0.1}, {0.08, 0.42}, {0.45, 0.36}, {0.9, 0.14}, {1.5, 0.06}, {2.2, 0.05}, {2.7, 0.0}}, since);
        if (r <= kt * 0.004) return;
        tube(p, line(from, add(from, new double[]{0, kt * 7, 0}), 24), (i, x, g) -> r * (1 + 0.12 * Math.sin(x * 0.4)), FIRE_CORE, t * 160, 0, argb(since < 0.5 ? WHITE : 0xFFF0A0, 1), NEAR);
    }
}
