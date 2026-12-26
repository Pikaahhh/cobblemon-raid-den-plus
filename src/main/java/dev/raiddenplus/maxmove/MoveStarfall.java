package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;

/** Max Starfall's effect, timed like Sword and Shield's. */
final class MoveStarfall extends MaxMoveFx.Move {
    static final double SKY = 29 / 60.0;
    static final double GLINTS = 45 / 60.0;
    static final double STARS = 54 / 60.0;
    static final double MELT = 98 / 60.0;
    static final double AURA = 115 / 60.0;
    static final double BASE = 124 / 60.0;
    static final double COLUMN = 174 / 60.0;
    static final double LAST = 277 / 60.0;
    private static final int YELLOW = 0xFFF050;
    private static final int WHITE = 0xFFFFFF;
    private static final int PINK = 0xFF7CD8;
    private static final int VIOLET = 0xD070FF;
    private static final int CYAN = 0x7CF0FF;
    private static final int GOLD = 0xFFC828;
    private static final int MINT = 0x80FFB0;
    private static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, 0x7CF0FF, 0xB48CFF};

    private static final int AT = 640 * CELL + 1088;
    private static final int STAR_AT = AT;
    private static final int BIG_OUTLINE = AT + 64;
    private static final int MELT_AT = AT + 64;
    private static final int SPRAY = AT + 192;
    private static final int SPLASH_AT = AT + 320;
    private static final int HOOP = AT + 832;
    private static final int HOOP_LIGHT = AT + 848;
    private static final int GLINT = AT + 864;
    private static final int MIST = AT + 928;
    private static final int RAY = AT + 1056;
    private static final int SHINE = AT + 1072;
    private static final int SHINE_CORE = AT + 1136;
    private static final int COUNT = 6;
    private static final int FIRST = 4;
    private static final Look CALL = look(new double[][]{{0, PINK}}, new double[][]{{0, YELLOW}}, FLOW, 0xE060C8, 0xFFF4A0, STAR, YELLOW);

    MoveStarfall() {
        super("maxstarfall", "Max Starfall", 767, 5.9);
    }

    @Override
    public double launch() {
        return SKY;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the sky", SKY), new Beat("glints in the sky", GLINTS), new Beat("stars fall", STARS),
                new Beat("hit: they melt where they land", MELT), new Beat("light rising", AURA), new Beat("the column of light", COLUMN),
                new Beat("shock: mist and sparkles over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("starfall", 30 / 60.0, Cue.ALWAYS), new Cue("starfall_shock", 250 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, GLINTS - 0.05, MaxMoveCam.USER, MaxMoveCam.pose(-10, 2.1, 0.25, 0.6, 60),
                        MaxMoveCam.pose(-5, 2.0, 0.25, 0.7, 60)),
                MaxMoveCam.shot(GLINTS - 0.05, 1.25, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 3.8, 0.5, 4.3, 66),
                        MaxMoveCam.pose(23, 3.9, 0.5, 4.1, 66)),
                MaxMoveCam.shot(1.25, COLUMN - 0.05, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 4.5, 1.0, 1.5, 64),
                        MaxMoveCam.pose(18, 4.6, 1.2, 1.0, 64)),
                MaxMoveCam.shot(COLUMN - 0.05, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 4.4, 1.1, 1.2, 66),
                        MaxMoveCam.pose(4, 5.4, 1.6, 1.8, 66)),
                MaxMoveCam.ending(LAST, 5.9)};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        windup(s, p, t, 0.04, GLINTS - 0.25, CALL, true);
        if (t < GLINTS + 0.2) {
            double ku = s.ku();
            for (int i = 0; i < 12; i++) {
                double k = (t - 0.10 - 0.45 * hash(s.seed + 1301, i)) / 0.45;
                if (k < 0 || k >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 1302, i);
                double d = waist(s) * (0.9 + 0.5 * hash(s.seed + 1303, i));
                little(p, new double[]{s.user.x() + Math.cos(az) * d, s.user.y() + s.user.h() * (0.2 + 1.5 * k),
                        s.user.z() + Math.sin(az) * d}, ku * 0.09, t * 5 + i, 1);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            target(s, p, b, t);
        }
    }

    private static void star(Painter p, double[] at, double half, double roll, double tall, double clear, double shown) {
        double near = Math.min(0.5, clear / Math.max(1e-6, len(sub(p.eye, at))));
        at = lerp(at, p.eye, near);
        half *= 1 - near;
        double c = Math.cos(roll);
        double s = Math.sin(roll);
        double big = half * 64 / 48;
        double[] a = add(mul(p.right, c * big), mul(p.up, s * big * tall));
        double[] b = add(mul(p.right, -s * big), mul(p.up, c * big * tall));
        plane(p, at, a, b, 0, STAR_AT, 64, argb(WHITE, shown * quarter(p.nearFade(at))));
    }

    private static void little(Painter p, double[] at, double half, double ang, double shown) {
        square(p, at, half * 1.35, Math.floor(ang * 2) / 2, 192, STAR_AT, 32, argb(WHITE, shown * quarter(p.nearFade(at))), false);
    }

    private static void plane(Painter p, double[] at, double[] a, double[] b, int x, int y, int n, int argb) {
        double[] q = new double[12];
        for (int k = 0; k < 4; k++) {
            double i = k == 1 || k == 2 ? 1 : -1;
            double j = k >= 2 ? 1 : -1;
            for (int d = 0; d < 3; d++) {
                q[k * 3 + d] = at[d] + a[d] * i + b[d] * j;
            }
        }
        p.piece(q, x, y, x + n, y + n, argb, false);
    }

    private static void falling(Scene s, Painter p, Body b, double t, double kt, int i) {
        boolean first = i < FIRST;
        double show = GLINTS + (first ? 0.04 * i : 0.35 + 0.05 * i);
        double out = Math.max(STARS, show + 0.16);
        double land = MELT + (first ? 0.05 * i : 0.14 + 0.07 * i);
        double go = land - 0.42;
        double az = Math.atan2(s.fwd[2], s.fwd[0]) + 2.0 * new double[]{0, -0.95, 0.80, -0.35, 0.28, 1.05}[i]
                + 0.2 * hash(s.seed + 1321, i);
        double d = i == 0 ? 0 : kt * (1.9 + 0.8 * hash(s.seed + 1322, i));
        double half = kt * (i == 0 ? 0.80 : 0.50 + 0.22 * hash(s.seed + 1323, i));
        double high = kt * (4.2 + 1.3 * hash(s.seed + 1324, i));
        double[] spot = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
        double[] sky = {spot[0] + (hash(s.seed + 1325, i) - 0.5) * kt, spot[1] + high, spot[2]};
        double since = t - show;
        if (since >= 0 && since < 0.30) {
            square(p, sky, half * 1.9, 0, 64 * (int) Math.min(3, since * 13), GLINT, 64, argb(WHITE, 1), false);
        }
        double clear = b.w() * 0.75;
        double roll = (t - land) * (i % 2 == 0 ? 2.2 : -2.2);
        if (t >= out && t < land) {
            double k = (t - go) / (land - go);
            double in = outCubic((t - out) / 0.18);
            double[] at = k < 0 ? sky : lerp(sky, new double[]{spot[0], spot[1] + half * 0.85, spot[2]}, k * k);
            star(p, at, half * in * (1.7 - 0.7 * clamp01(k)), roll, 1, i == 0 ? clear * clamp01(k) : 0, 1);
            if (k > 0.1) outlines(p, at, half, k, 1);
        }
        double u = t - land;
        if (u < 0) return;
        if (u < 0.30) {
            double k = smooth(u / 0.30);
            double tall = 1 - 0.78 * k;
            star(p, new double[]{spot[0], spot[1] + half * 0.85 * tall, spot[2]},
                    half * (1 + 0.25 * Math.sin(Math.PI * Math.min(1, u / 0.2))), 0, tall, i == 0 ? clear : 0, 1);
            outlines(p, new double[]{spot[0], spot[1] + half, spot[2]}, half, 1, quarter(1.2 - u / 0.30));
        }
        double end = COLUMN + 0.35 - t;
        if (end <= 0) return;
        int f = (int) Math.min(3, u * 7);
        if (i > 0) {
            double[] puddle = {spot[0], spot[1] + 0.03 + kt * 0.004, spot[2]};
            double[] a = {half * 1.45, 0, 0};
            double[] c = {0, 0, -half * 1.45};
            plane(p, puddle, a, c, 128 + 64 * (f % 2), MELT_AT + 64 * (f / 2), 64, argb(WHITE, quarter(end / 0.2)));
        }
        if (u < 0.55) {
            lathe(p, SPREAD, spot, half * (0.55 + 0.9 * outCubic(u / 0.5)), half * 1.15 * (u < 0.1 ? 0.4 + 6 * u : 1), i * 1.3,
                    SPRAY + 32 * (int) Math.min(3, u * 7.5), 32, 16, 1, argb(WHITE, quarter(1.6 - u / 0.4)), false, BOTH);
        }
        double wake = u - Math.max(0.16, AURA - land - 0.1 + 0.05 * i);
        if (wake > 0 && i > 0) {
            double w = half * 0.42 * (0.3 + 0.7 * outCubic(wake / 0.2)) * (1 + 0.06 * Math.sin(Math.floor(t * 16) * 2.3 + i))
                    * smooth(end / 0.3);
            double[] foot = add(spot, new double[]{0, 0.03, 0});
            double[] top = add(foot, new double[]{0, kt * 8 * outCubic(wake / 0.25), 0});
            MoveMindstorm.beam(p, foot, top, w, 1, t * 130 + 30 * i, i % 2 == 0 ? VIOLET : PINK, 1);
            core(p, foot, top, w, t * 160 + 30 * i);
        }
    }

    private static final double[][] SPREAD = {{1.45, 1}, {1.16, 0.5}, {1, 0}};

    private static void core(Painter p, double[] a, double[] b, double wide, double slide) {
        double h = len(sub(b, a));
        double halfW = wide * 0.66;
        if (wide <= 0 || h <= 0) return;
        int n = (int) Math.max(3, Math.min(12, Math.round(h / (wide * 2))));
        double[] side = norm(cross(sub(b, a), sub(p.eye, mul(add(a, b), 0.5))));
        double[] out = mul(norm(new double[]{p.eye[0] - a[0], 0, p.eye[2] - a[2]}), halfW * 0.5);
        double[][] l = line(add(add(a, out), mul(side, halfW)), add(add(b, out), mul(side, halfW)), n);
        double[][] r = line(add(sub(a, mul(side, halfW)), out), add(sub(b, mul(side, halfW)), out), n);
        band(p, l, r, RAY, 16, 16, slide, argb(WHITE, 1), false);
    }

    private static void outlines(Painter p, double[] at, double half, double k, double shown) {
        for (int j = 0; j < 4; j++) {
            square(p, new double[]{at[0], at[1] + half * (1.35 + 0.95 * j) * k, at[2]}, half * (0.62 - 0.09 * j), 0, 128, STAR_AT, 64,
                    argb(j % 2 == 0 ? WHITE : CYAN, shown * quarter(1.05 - 0.2 * j)), false);
        }
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        for (int i = 0; i < COUNT; i++) {
            falling(s, p, b, t, kt, i);
        }
        if (t < MELT) return;
        double half = kt * 3.7;
        double u = t - MELT;
        double left = quarter(1 - smooth((t - LAST - 0.55) / 0.3));
        double[] foot = {b.x(), b.y() + 0.02 + kt * 0.002, b.z()};
        int turn = (int) Math.floor(t * 6) & 1;
        double up = t - COLUMN;
        int f = u < 0.10 ? 0
                : u < 0.25 ? 1
                        : up < 0 ? 2 + turn : up < 0.10 ? 1 : t < LAST + 0.1 ? 3 + turn : t < LAST + 0.3 ? 5 : t < LAST + 0.5 ? 6 : 7;
        ground(p, foot, half * (up >= 0 && up < 0.3 ? 1 + 0.10 * Math.sin(up / 0.3 * Math.PI) : 1), 0.3, 128 * (f % 2),
                SPLASH_AT + 128 * (f / 2), 128, argb(WHITE, left));
        double flash = u < 0.05 ? u / 0.05 : 1 - (u - 0.05) / 0.3;
        if (flash > 0) p.lightOn(b, 0.3, kt * 1.3, YELLOW, flash * 0.9);
        if (t >= AURA - 0.2 && t < LAST + 0.2) {
            for (int i = 0; i < 20; i++) {
                double c = (t - AURA + 0.2) / 1.1 - hash(s.seed + 1331, i);
                double k = c - Math.floor(c);
                if (c < 0) continue;
                long gen = (long) Math.floor(c) * 32 + i;
                double az = 2 * Math.PI * hash(s.seed + 1332, gen);
                double d = kt * (0.8 + 2.2 * hash(s.seed + 1333, gen));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.1 + 4.2 * k), b.z() + Math.sin(az) * d};
                double size = kt * (0.10 + 0.10 * hash(s.seed + 1334, gen)) * (k > 0.8 ? 0.5 : 1);
                if (i % 2 == 0) {
                    little(p, at, size, t * 4 + i, 1);
                } else {
                    p.spin(SHARD, at, size * 0.8, Math.floor(t * 8 + i) * 0.6, argb(i % 4 == 1 ? YELLOW : i % 8 == 3 ? PINK : CYAN, 1),
                            false);
                }
            }
        }
        if (t >= BASE && t < COLUMN + 0.1) {
            for (int i = 0; i < 2; i++) {
                double c = (t - BASE) / 0.55 - 0.5 * i;
                double k = c - Math.floor(c);
                if (c >= 0) {
                    hoop(p, b, kt * (0.35 + 0.25 * i), kt * lerp(3.1, 1.2, k), kt * 0.10, 0.08 * (i == 0 ? 1 : -1), t * 6,
                            i == 0 ? CYAN : PINK, quarter(1.5 - k));
                }
            }
        }
        if (t >= COLUMN) column(s, p, b, t, kt);
        mist(s, p, b, t, kt);
        shock(s, p, t - LAST, look("maxstarfall", PINK, WHITE).bare(), 3.6);
    }

    private static final double[][] BLUSH = {{0, 0xFF9CA8}, {0.12, 0xFFA8D0}, {0.3, 0xF4CCFF}, {0.5, 0xC8ECFF}, {0.7, 0xFFF4CC},
            {1, 0xF0D0FF}};

    private static void column(Scene s, Painter p, Body b, double t, double kt) {
        double u = t - COLUMN;
        double over = t - LAST;
        double thin = over < 0 ? 1 : 1 - smooth(over / 0.45);
        double flash = u < 0.06 ? u / 0.06 : 1 - (u - 0.06) / 0.4;
        double[] foot = {b.x(), b.y() + 0.03, b.z()};
        if (flash > 0) {
            p.lightOn(b, 0.4, kt * 1.7, WHITE, flash);
            double[] mid = p.onFront(b, 0.4);
            corona(p, mid, p.fit(mid, kt * (0.6 + 2.2 * outCubic(u / 0.4))), t, argb(0xFFD0E8, quarter(flash) * p.nearFade(mid)));
        }
        if (thin <= 0) return;
        double r = kt * keyed(new double[][]{{0, 0.3}, {0.12, 1.15}, {0.35, 0.95}, {0.7, 0.78}, {1.7, 0.72}}, u)
                * (1 + 0.04 * Math.sin(Math.floor(t * 20) * 2.1)) * thin;
        double h = kt * 8.5 * outCubic(u / 0.25);
        int n = (int) Math.max(3, Math.min(24, Math.round(h / Math.max(r * 0.42, h / 24))));
        double[][] way = line(foot, add(foot, new double[]{0, h, 0}), n);
        int rgb = MaxMoveKit.colour(BLUSH, clamp01(u / (LAST - COLUMN)));
        tube(p, way, (i, x, g) -> r * 0.82, SHINE_CORE, t * 170, 0, argb(mixRgb(rgb, WHITE, 0.75), 1), NEAR);
        tube(p, way, (i, x, g) -> r, SHINE, t * 120, -Math.floor(t * 30) * 0.05, argb(rgb, 1), NEAR);
        if (over >= 0) return;
        for (int i = 0; i < 6; i++) {
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 1341, i)) / 6 + u * 0.3;
            double lean = 0.22 + 0.25 * hash(s.seed + 1342, i);
            double tall = kt * (3.5 + 2.5 * hash(s.seed + 1343, i)) * outCubic((u - 0.05 * i) / 0.3);
            if (tall <= 0) continue;
            double[] from = {b.x() + Math.cos(az) * kt * 0.7, b.y() + 0.03, b.z() + Math.sin(az) * kt * 0.7};
            MoveMindstorm.beam(p, from,
                    new double[]{from[0] + Math.cos(az) * tall * lean, from[1] + tall, from[2] + Math.sin(az) * tall * lean}, kt * 0.10,
                    1.4, t * 140 + 40 * i, RAINBOW[i % RAINBOW.length], 1);
        }
        for (int i = 0; i < 5; i++) {
            double k = (u - 0.28 * i) / 0.75;
            if (k < 0 || k >= 1) continue;
            hoop(p, b, kt * (0.5 + 0.9 * (i % 3)), kt * (1.0 + 2.3 * outCubic(k)), kt * 0.15 * (1.15 - 0.6 * k),
                    0.16 * (i % 2 == 0 ? 1 : -1), t * 5 + i, new int[]{YELLOW, CYAN, PINK, MINT, GOLD}[i], quarter(1.8 * (1 - k)));
        }
        for (int i = 0; i < 5; i++) {
            double k = (u - 0.10 - 0.30 * i) / 1.0;
            if (k < 0 || k >= 1) continue;
            double big = kt * (0.7 + 2.0 * outCubic(k));
            double spin = i * 0.7 + t * 0.9 * (i % 2 == 0 ? 1 : -1);
            outline(p, new double[]{b.x(), b.y() + kt * (1.2 + 0.75 * (i % 3) + 1.2 * k), b.z()}, big, spin, 0.60 * (i % 2 == 0 ? 1 : -1),
                    new int[]{GOLD, 0x9C90FF, MINT, PINK, YELLOW}[i], quarter(2 * (1 - k)));
        }
    }

    private static void outline(Painter p, double[] at, double half, double spin, double tilt, int rgb, double shown) {
        int parts = 8;
        int n = 128 / parts;
        double c = Math.cos(spin) * half;
        double s = Math.sin(spin) * half;
        for (int i = 0; i < parts; i++) {
            for (int j = 0; j < parts; j++) {
                double mi = (2.0 * i + 1) / parts - 1;
                double mj = (2.0 * j + 1) / parts - 1;
                double far = Math.hypot(mi, mj);
                if (far < 0.25 || far > 1.12) continue;
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double u = 2.0 * (i + (k == 1 || k == 2 ? 1 : 0)) / parts - 1;
                    double v = 2.0 * (j + (k < 2 ? 1 : 0)) / parts - 1;
                    q[k * 3] = at[0] + u * c - v * s;
                    q[k * 3 + 1] = at[1] + (u * c - v * s) * tilt;
                    q[k * 3 + 2] = at[2] + u * s + v * c;
                }
                p.piece(q, i * n, BIG_OUTLINE + j * n, (i + 1) * n, BIG_OUTLINE + (j + 1) * n, argb(rgb, shown), false);
            }
        }
    }

    private static void hoop(Painter p, Body b, double high, double r, double half, double tilt, double spin, int rgb, double shown) {
        int n = 30;
        double[][] a = new double[n + 1][];
        double[][] c = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double g = 2 * Math.PI * i / n;
            double x = Math.cos(g);
            double z = Math.sin(g);
            double y = b.y() + high + x * r * tilt;
            a[i] = new double[]{b.x() + x * (r + half * 0.5), y + half, b.z() + z * (r + half * 0.5)};
            c[i] = new double[]{b.x() + x * (r - half * 0.5), Math.max(b.y() + 0.04, y - half), b.z() + z * (r - half * 0.5)};
        }
        band(p, a, c, HOOP, 16, 8, spin * 20, argb(rgb, shown), false);
        band(p, a, c, HOOP_LIGHT, 16, 8, spin * 26, argb(WHITE, shown), false);
    }

    private static void mist(Scene s, Painter p, Body b, double t, double kt) {
        double u = (t - LAST) / 1.2;
        if (!s.hit || u < 0 || u >= 1) return;
        for (int i = 0; i < 24; i++) {
            double az = 2 * Math.PI * (i + 0.7 * hash(s.seed + 1351, i)) / 24;
            double d = kt * (0.8 + (2.4 + 1.5 * hash(s.seed + 1352, i)) * outCubic(u));
            double size = kt * (0.38 + 0.24 * hash(s.seed + 1353, i)) * (0.6 + 0.4 * outCubic(u * 2));
            double[] at = {b.x() + Math.cos(az) * d, b.y() + size * 0.7 + kt * 0.2 * u, b.z() + Math.sin(az) * d};
            square(p, at, size, 0, 64 * (i & 3), MIST + (u > 0.6 ? 64 : 0), 64, argb(WHITE, quarter((1 - u) * 3) * quarter(p.nearFade(at))),
                    false);
            if (i % 2 == 0) {
                little(p, add(at, new double[]{0, size * (0.9 + 0.8 * u), 0}), kt * 0.10, t * 4 + i, quarter((1 - u) * 3));
            }
        }
    }
}
