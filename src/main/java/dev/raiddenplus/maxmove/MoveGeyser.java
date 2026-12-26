package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

/** Max Geyser's effect, timed like Sword and Shield's. */
final class MoveGeyser extends MaxMoveFx.Move {
    static final double RINGS = 11 / 60.0;
    static final double MUZZLE = 78 / 60.0;
    static final double BEAM_AT = 105 / 60.0;
    static final double HEAD = 151 / 60.0;
    static final double HIT = 202 / 60.0;
    static final double BOOM = 242 / 60.0;
    static final double LAST = 337 / 60.0;
    private static final int CYAN = 0x5AD8FF;
    private static final int BLUE = 0x2C8CFF;
    private static final int PALE = 0xD8F6FF;
    private static final int[] WATER = {CYAN, PALE, BLUE, 0xFFFFFF};

    private static final int TOP = 330 * CELL;
    private static final int SPRAY = TOP;
    private static final int JET = TOP + 256;
    private static final int LIGHT = TOP + 288;
    private static final int CUPS = TOP + 320;
    private static final int ORBS = TOP + 416;
    private static final int SMALL = TOP + 480;
    private static final int GROUND = TOP + 512;
    private static final int LOOP = 240;
    private static final double[][] SWELL = {{0, 0.12}, {0.41, 0.3}, {0.58, 0.84}, {0.75, 1}, {1, 1}};
    private static final double[][] OPEN = {{0, 0.41}, {0.1, 0.72}, {0.28, 0.9}, {1, 1.05}};
    private static final double[][][] COLUMN = {{{1.05, 2.9}, {0.8, 2.0}, {0.62, 1.0}, {0.5, 0}},
            {{1.9, 2.2}, {1.35, 1.5}, {0.95, 0.75}, {0.7, 0}}, {{2.5, 1.25}, {1.9, 0.85}, {1.35, 0.4}, {0.95, 0}}};

    MoveGeyser() {
        super("maxgeyser", "Max Geyser", 765, 7.1);
    }

    @Override
    public double launch() {
        return MUZZLE;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the water orb at the mouth", 0), new Beat("bubbles swell round it", RINGS),
                new Beat("it flares, a chain of rings", MUZZLE), new Beat("the jet out", BEAM_AT),
                new Beat("it comes down at the target", HEAD), new Beat("hit: water and rock", HIT), new Beat("the great spray", BOOM),
                new Beat("shock: water over the field", LAST), new Beat("rain", 6.2)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("geyser", 4 / 60.0, Cue.ALWAYS), new Cue("geyser_shock", LAST, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, MUZZLE, MaxMoveCam.USER, MaxMoveCam.pose(24, 2.4, 0.45, 0.5, 50),
                        MaxMoveCam.pose(20, 2.15, 0.5, 0.5, 47)),
                MaxMoveCam.shot(MUZZLE, HEAD, MaxMoveCam.USER, MaxMoveCam.pose(66, 1.9, 0.5, 0.6, 58, 0.06),
                        MaxMoveCam.pose(74, 2.3, 0.5, 0.7, 60, 0.12)),
                MaxMoveCam.shot(HEAD, HIT + 0.05, MaxMoveCam.TARGET, MaxMoveCam.pose(46, 4.6, 0.4, 1.3, 64),
                        MaxMoveCam.pose(40, 4.3, 0.45, 1.0, 62)),
                MaxMoveCam.shot(HIT + 0.05, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(34, 4.1, 0.8, 0.9, 62),
                        MaxMoveCam.pose(22, 5.0, 1.4, 1.1, 64)),
                MaxMoveCam.shot(LAST, 7.1, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 5.0, 1.6, 0.5, 62),
                        MaxMoveCam.pose(12, 6.0, 1.9, 0.4, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double[] mouth = s.atStart(0.2, 0.3);
        if (t < BEAM_AT + 0.9) user(s, p, t, mouth);
        if (t >= BEAM_AT && t < HIT + 0.75) jet(s, p, t, mouth);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            target(s, p, b, t);
        }
    }

    private static void user(Scene s, Painter p, double t, double[] mouth) {
        double ku = s.ku();
        double full = smooth(t / MUZZLE);
        double r = ku * (0.07 + 0.17 * full);
        if (t < BEAM_AT + 0.15) {
            double beat = t < MUZZLE ? 1 + 0.05 * Math.floor(Math.sin(t * 18) * 1.5 + 0.5) : 1.12 - 0.5 * smooth((t - BEAM_AT) / 0.15);
            p.glow(mouth, r * 1.9, BLUE, 0.45 + 0.35 * full);
            sprite(p, mouth, r * beat, r * beat, 0, 64 * ((int) (t * 9) % 4), ORBS, 64, 64, WHITE, false);
        }
        if (t < MUZZLE) {
            for (int i = 0; i < 70; i++) {
                double u = aged(t, MUZZLE * 0.95 * hash(s.seed + 91, i), 0.24);
                if (u < 0) continue;
                double az = 2 * Math.PI * hash(s.seed + 92, i);
                double far = ku * (0.45 + 0.8 * hash(s.seed + 93, i));
                double d = r + far * (1 - u * u);
                double l = ku * (0.10 + 0.12 * hash(s.seed + 94, i));
                double[] out = add(mul(p.right, Math.cos(az)), mul(p.up, Math.sin(az)));
                double[] q = add(mouth, mul(out, d));
                if (q[1] > s.user.y()) {
                    p.ribbon(SOLID, q, add(q, mul(out, l)), ku * 0.006, argb(WATER[i % 4], quarter(u * 3)), false);
                }
            }
        }
        for (int i = 0; i < 120 && t < MUZZLE + 0.12; i++) {
            double born = RINGS + 0.62 * hash(s.seed + 101, i);
            double u = (t - born) / 0.9;
            if (u < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + 102, i);
            double el = Math.asin(2 * hash(s.seed + 103, i) - 1);
            double in = inCubic((t - MUZZLE + 0.12) / 0.24);
            double far = ku * (0.42 + 0.75 * hash(s.seed + 104, i)) * (0.85 + 0.15 * u) * (1 - in);
            double[] at = add(mouth, new double[]{Math.cos(az) * Math.cos(el) * far, Math.sin(el) * far * 0.8 + ku * 0.06 * u,
                    Math.sin(az) * Math.cos(el) * far});
            if (at[1] < s.user.y() + ku * 0.05) continue;
            double size = p.fit(at, ku * (i % 9 == 0 ? 0.10 : 0.022 + 0.036 * hash(s.seed + 105, i)) * keyed(SWELL, Math.min(1, u)));
            sprite(p, at, size * (1 + 0.06 * Math.sin(t * 14 + i)), size * (1 - 0.06 * Math.sin(t * 14 + i)), 0, 32 * (i % 2), SMALL, 32,
                    32, argb(0xFFFFFF, quarter(1 - in * 0.5)), false);
        }
        double flare = t < MUZZLE ? 0 : t < MUZZLE + 0.06 ? (t - MUZZLE) / 0.06 : 1 - (t - MUZZLE - 0.06) / 0.36;
        if (flare > 0) {
            double near = p.nearFade(mouth);
            p.spin(RAYS, mouth, p.fit(mouth, ku * 0.75), 0.4, argb(CYAN, quarter(flare) * near), true);
            p.spin(FLASH, mouth, p.fit(mouth, ku * 0.5), 0, argb(0xFFFFFF, quarter(flare) * near), true);
        }
        double since = t - MUZZLE;
        if (since >= 0 && since < 0.6) {
            for (int i = 0; i < 4; i++) {
                double out = ku * (0.08 + (0.22 + 0.24 * i) * outCubic(since / 0.3));
                double rr = ku * (0.40 - 0.07 * i) * (0.6 + 0.4 * outCubic(since / 0.2));
                double a = quarter((0.6 - since) / 0.2);
                double[] q = add(mouth, mul(s.fwd, out));
                p.plane(RING, q, mul(s.side, rr), new double[]{0, rr, 0}, argb(i % 2 == 0 ? CYAN : PALE, a), true);
                if (i > 0) {
                    plane(p, q, mul(s.fwd, rr * 0.20), new double[]{0, rr * 0.42, 0}, 64 * ((int) (t * 12 + i) % 4), ORBS, 64, 64,
                            argb(0xFFFFFF, a), false);
                }
            }
        }
        double[] way = way(s, s.target(), mouth, 0.02, 0.05);
        for (int i = 0; i < 5; i++) {
            double u = aged(t, BEAM_AT - 0.02 + (i < 3 ? 0.05 * i : 0.16 * (i - 1)), i < 3 ? 0.5 : 0.42);
            if (u < 0) continue;
            double rr = ku * (0.40 + 0.15 * (i % 3)) * keyed(OPEN, u) * (1 + 0.35 * u);
            double out = ku * (0.05 + 0.36 * i * 0.7 + 0.35 * outCubic(u));
            double deep = rr * 0.55;
            bowl(p, add(mouth, mul(way, out)), way, new double[][]{{rr, -deep}, {rr * 0.92, -deep * 0.45}, {rr * 0.45, 0}}, i * 1.7 + 2 * u,
                    24, 0, CUPS + 32 * Math.min(2, (int) (u * 3)), 256, 32, argb(0xFFFFFF, quarter((1 - u) / 0.3)));
        }
    }

    private static double[] at(Scene s, Body b, double[] mouth, double u) {
        double[] aim = b.at(0.4);
        double[] out = lerp(mouth, aim, 0.38);
        double[] over = lerp(mouth, aim, 0.74);
        out[1] = lerp(mouth[1], aim[1], 0.2) + s.dist * 0.08;
        over[1] = Math.max(mouth[1], aim[1]) + Math.max(s.dist * 0.62, s.kt(b) * 2.1);
        double v = 1 - u;
        double c0 = v * v * v;
        double c1 = 3 * v * v * u;
        double c2 = 3 * v * u * u;
        double c3 = u * u * u;
        return new double[]{c0 * mouth[0] + c1 * out[0] + c2 * over[0] + c3 * aim[0],
                c0 * mouth[1] + c1 * out[1] + c2 * over[1] + c3 * aim[1], c0 * mouth[2] + c1 * out[2] + c2 * over[2] + c3 * aim[2]};
    }

    private static double[] way(Scene s, Body b, double[] mouth, double u0, double u1) {
        return norm(sub(at(s, b, mouth, u1), at(s, b, mouth, u0)));
    }

    private static void jet(Scene s, Painter p, double t, double[] mouth) {
        Body b = s.target();
        double ku = s.ku();
        double kt = s.kt(b);
        double w0 = ku * 0.23;
        double w1 = Math.max(kt * 0.30, Math.min(kt * 0.36, w0 + s.dist * 0.10));
        double head = t < HEAD ? 0.62 * Math.pow((t - BEAM_AT) / (HEAD - BEAM_AT), 1.4)
                : lerp(0.62, 1, Math.pow(clamp01((t - HEAD) / (HIT - HEAD)), 1.5));
        double tail = inCubic((t - HIT - 0.05) / 0.62);
        if (head <= tail + 0.01) return;
        int n = 44;
        double[][] q = new double[n + 1][];
        double[] w = new double[n + 1];
        double[] run = new double[n + 1];
        for (int i = 0; i <= n; i++) {
            double u = tail + (head - tail) * i / n;
            q[i] = at(s, b, mouth, u);
            w[i] = lerp(w0, w1, u) * (0.92 + 0.10 * Math.sin(u * 40 - t * 30));
            if (i > 0) run[i] = run[i - 1] + len(sub(q[i], q[i - 1])) / (Math.PI * lerp(w0, w1, u)) * 32;
        }
        double squeeze = Math.min(1, 15.0 * n / Math.max(1, run[n]));
        for (int i = 0; i <= n; i++) {
            double front = (run[n] - run[i]) / 40;
            double back = tail > 0 ? run[i] / 90 : 9;
            w[i] *= Math.sqrt(clamp01(front / 0.6 + 0.04)) * (0.1 + 0.9 * Math.sqrt(clamp01(back)));
            w[i] = Math.min(w[i], 0.13 * len(sub(q[i], p.eye)));
            run[i] *= squeeze;
        }
        tube(p, q, w, run, 1, JET, LOOP, t * 90, WHITE);
        tube(p, q, w, run, 1.05, LIGHT, LOOP, t * 190, WHITE);
        if (t < HIT) {
            double[] way = way(s, b, mouth, Math.max(0, head - 0.03), head);
            double wide = lerp(w0, w1, head);
            for (int i = 0; i < 3; i++) {
                double beat = (t * 3.4 + i / 3.0) % 1;
                double r = wide * (1.35 + 1.1 * beat);
                double deep = r * 0.8;
                bowl(p, add(q[n], mul(way, wide * (0.25 - 1.2 * beat))), way,
                        new double[][]{{r, -deep}, {r * 0.86, -deep * 0.35}, {r * 0.35, 0}}, i * 2 + t * 5, 24, 0,
                        CUPS + 32 * (int) (beat * 3), 256, 32, argb(0xFFFFFF, quarter((1 - beat) / 0.35)));
            }
            if (t > HEAD) p.light(q[n], Math.min(wide * 2.2, p.fit(q[n], wide * 2.2)), PALE, 0.5);
        }
        for (int i = 0; i < 26; i++) {
            double u = (t * 1.7 + hash(s.seed + 111, i)) % 1;
            double along = tail + (head - tail) * hash(s.seed + 112, i + 26L * (long) (t * 1.7 + hash(s.seed + 111, i)));
            double wide = lerp(w0, w1, along);
            double az = 2 * Math.PI * hash(s.seed + 113, i);
            double[] c = add(at(s, b, mouth, along), add(mul(p.right, Math.cos(az) * wide * (1 + 1.2 * u)),
                    mul(p.up, Math.sin(az) * wide * (1 + 1.2 * u) - wide * 1.5 * u * u)));
            p.sprite(DROP, c, p.fit(c, wide * 0.22 * (1 - 0.5 * u)), argb(WATER[i % 4], 0.9), false);
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < HIT) return;
        double kt = s.kt(b);
        double foot = Math.max(1, b.w() * 0.55 / (kt * 0.5));
        double lift = 0.014 + kt * 0.0015;
        double since = t - HIT;
        double up = t - BOOM;
        double[] feet = {b.x(), b.y() + 0.02, b.z()};
        double gone = quarter(1 - (t - LAST - 0.1) / 0.4);
        if (gone > 0) {
            int f = since < 0.1 ? 0 : up < 0.6 ? 1 : up < 1.3 ? 2 : 3;
            double half = kt * foot * (since < 0.1 ? 1.5 : 1.7 + 0.5 * outCubic(since / 0.4) + 1.1 * outCubic(up / 0.45));
            ground(p, feet, half, 0.4, 128 * (f % 2), GROUND + 128 * (f / 2), 128, argb(0xFFFFFF, gone));
            if (f == 1) {
                ground(p, new double[]{feet[0], feet[1] + lift, feet[2]}, half * 0.7, 2.2, 128 * ((int) (t * 12) % 2), GROUND, 128,
                        argb(0xFFFFFF, gone));
            }
            spray(p, t, kt, foot, feet, gone);
            rock(s, p, b, t, kt, foot);
        }
        double flash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.12;
        if (flash > 0) p.lightOn(b, 0.4, kt * 0.9, PALE, flash);
        burst(s, p, b.at(0.3), kt * 4.2, kt * 5, 26, since, 0.9, DROP, kt * 0.10, WATER, false, 121);
        burst(s, p, b.at(0.3), kt * 6.5, kt * 8, 44, up, 1.2, DROP, kt * 0.11, WATER, false, 122);
        if (b == s.target()) shock(s, p, t - LAST, CYAN, PALE, 3.8);
        if (s.hit && t >= LAST) {
            field(p, b, kt, t - LAST, 0, GROUND + 128, 128, 0, CUPS, 32, 3, 0.55);
            double u = t - LAST;
            double reach = kt * (0.6 + 3.6 * outCubic(Math.min(1, u / 1.0)));
            double left = 1 - smooth((u - 0.9) / 0.5);
            if (left > 0) {
                rising(s, p, feet, reach, kt * 1.2, 24, 0.8, t, LAST, LAST + 1.2, BUBBLE, kt * 0.06, new int[]{PALE, CYAN}, 131);
            }
            rain(s, p, b, t, 6.0, 7.1, kt);
        }
    }

    private static void spray(Painter p, double t, double kt, double foot, double[] feet, double gone) {
        double since = t - HIT;
        double up = t - BOOM;
        for (int i = 0; i < 3; i++) {
            double grow = up < 0.03 * i ? (i == 0 ? 0 : 0.42 * outCubic((since - 0.02 * i) / 0.15) * (1 + 0.06 * Math.sin(t * 30 + i)))
                    : lerp(i == 0 ? 0.2 : 0.42, 1, outCubic((up - 0.03 * i) / 0.22));
            if (grow <= 0) continue;
            double sink = smooth((up - 0.85 - 0.08 * i) / 0.9);
            double wide = foot * (0.75 + 0.25 * grow) * (1 + 0.10 * Math.max(0, up));
            double high = grow * (1 - 0.62 * sink) * (0.6 + 0.4 * foot);
            int f = up > 1.15 ? 3 : up > 0.75 ? 2 : (int) (t * 11 + i) % 2;
            double[][] prof = new double[4][];
            for (int j = 0; j < 4; j++) {
                prof[j] = new double[]{COLUMN[i][j][0] * kt * wide * (1 + 0.16 * sink * (3 - j)), COLUMN[i][j][1] * kt * high};
            }
            wall(p, feet, prof, i * 1.9 + Math.floor(t * 11) * 0.8, 0, SPRAY + 64 * f, 256, 64, argb(0xFFFFFF, gone), false, BOTH);
        }
        for (int i = 0; i < 2; i++) {
            double u = aged(t, BOOM + 0.1 * i, 0.75);
            if (u < 0) continue;
            double r = kt * foot * (1.2 + 2.3 * outCubic(u));
            double h = kt * 0.5 * (1 - 0.45 * u);
            wall(p, feet, new double[][]{{r * 1.12, h}, {r, 0}}, i * 2, 0, CUPS + 32 * Math.min(2, (int) (u * 3)), 256, 32,
                    argb(0xFFFFFF, quarter((1 - u) / 0.3)), false, BOTH);
        }
    }

    private static void rock(Scene s, Painter p, Body b, double t, double kt, double foot) {
        double since = t - HIT;
        double up = t - BOOM;
        for (int i = 0; i < 8 && up < 0; i++) {
            double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 141, i)) / 8;
            double r = kt * foot * (0.75 + 0.35 * hash(s.seed + 142, i));
            double size = kt * (0.30 + 0.20 * hash(s.seed + 143, i));
            double rise = outCubic((since - 0.02 * i) / 0.3);
            if (rise <= 0) continue;
            p.block(ROCK, new double[]{b.x() + Math.cos(az) * r, b.y() + size * (1.9 * rise - 0.9), b.z() + Math.sin(az) * r}, size * 0.75,
                    size * 1.15, size * 0.6, az, 0.35 + 0.3 * hash(s.seed + 144, i), 0xFF8A93A8);
        }
        if (up < 0) return;
        for (int i = 0; i < 110; i++) {
            double life = 0.9 + 0.7 * hash(s.seed + 145, i);
            double u = up / life;
            if (u >= 1) continue;
            double az = 2 * Math.PI * hash(s.seed + 146, i);
            double v = kt * foot * (0.9 + 2.5 * hash(s.seed + 147, i));
            double vy = kt * (2.2 + 4.2 * hash(s.seed + 148, i));
            double y = vy * up - 0.5 * kt * 5.2 * up * up;
            if (y < 0) continue;
            double slow = up * (1 - 0.3 * u);
            double size = kt * (i % 7 == 0 ? 0.24 : 0.07 + 0.09 * hash(s.seed + 149, i));
            double[] at = {b.x() + Math.cos(az) * (kt * foot * 0.4 + v * slow), b.y() + y,
                    b.z() + Math.sin(az) * (kt * foot * 0.4 + v * slow)};
            sprite(p, at, size, size, Math.floor((hash(s.seed + 150, i) + up * 1.3) * 8) * Math.PI / 4, 128 + 32 * (i & 3), SMALL, 32, 32,
                    WHITE, false);
        }
    }

    static void rocks(Scene s, Painter p, Body b, double since, double kt, int n, double size, double speed, int argb, long salt) {
        if (since < 0 || since > 1.7) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i);
            double v = kt * (2.2 + 1.6 * hash(s.seed + salt + 1, i)) * speed;
            double up = kt * (3.5 + 2.5 * hash(s.seed + salt + 2, i)) * speed;
            double g = kt * 9 * speed * speed;
            double y = up * since - 0.5 * g * since * since;
            if (y < -0.2 && since > 0.3) continue;
            double[] c = {b.x() + Math.cos(az) * v * since * 0.6, b.y() + Math.max(0, y) + kt * 0.1,
                    b.z() + Math.sin(az) * v * since * 0.6};
            double h = kt * size * (1 + hash(s.seed + salt + 3, i));
            p.block(ROCK, c, h, h * 0.8, h, since * 4 + i, since * 3, argb);
        }
    }

    static void rain(Scene s, Painter p, Body b, double t, double from, double to, double kt) {
        double a = window(t, from, to, 0.3, 0.4);
        if (a <= 0) return;
        for (int i = 0; i < 40; i++) {
            double az = 2 * Math.PI * hash(s.seed + 151, i);
            double d = kt * 4 * Math.sqrt(hash(s.seed + 152, i));
            double fall = ((t * 2.2 + hash(s.seed + 153, i)) % 1);
            double[] top = {b.x() + Math.cos(az) * d, b.y() + kt * (4.5 - 4.5 * fall), b.z() + Math.sin(az) * d};
            p.ribbon(STREAK, top, add(top, new double[]{0, -kt * 0.5, 0}), kt * 0.03, argb(0xB8E4FF, 0.5 * a), true);
        }
    }
}
