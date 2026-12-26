package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.corners;
import static dev.raiddenplus.maxmove.MoveShapes.keyed;

/** Max Darkness's effect, timed like Sword and Shield's. */
final class MoveDarkness extends MaxMoveFx.Move {
    static final double SMOKE = 6 / 60.0;
    static final double WORM = 41 / 60.0;
    static final double COIL = 87 / 60.0;
    static final double DOME = 122 / 60.0;
    static final double SWELL = 151 / 60.0;
    static final double BURST = 186 / 60.0;
    static final double WAVE = 210 / 60.0;
    static final double GONE = 289 / 60.0;
    private static final int BLACK = 0x120814;
    private static final int DARK = 0x2A0E2E;
    private static final int RED = 0xFF2A4A;
    private static final int PINK = 0xFF6AB0;
    private static final int BLUE = 0x3C7CFF;
    private static final int ICEBLUE = 0x9CD8FF;
    private static final int MAGENTA = 0xFF40C0;
    private static final int WHITE = 0xFFFFFF;

    private static final int TOP = SHARED * CELL;
    private static final int DOMES = TOP;
    private static final int DOME_TOPS = TOP + 512;
    private static final int CROWNS = TOP + 768;
    private static final int CROWN_TOPS = TOP + 1024;
    private static final int BANDS = TOP + 1152;
    private static final int WAVES = TOP + 1408;
    private static final int SKIN = TOP + 1664;
    private static final int SHINE = TOP + 1696;
    private static final int HOOPS = TOP + 1728;
    private static final int FLOORS = TOP + 1984;
    private static final int INKS = TOP + 2496;
    private static final int SHADOW = TOP + 2560;
    private static final int DOME_FRAMES = 16;
    private static final int CROWN_FRAMES = 8;
    private static final int BAND_FRAMES = 8;
    private static final int WAVE_FRAMES = 8;
    private static final int INK_FRAMES = 4;
    private static final int LOOP = 240;
    private static final double[] FLOOR_AT = {0, 3, 7, 12, 34, 60, 76, 90};
    private static final double[][] CLOSE = {{0, 0.21}, {0.06, 0.8}, {0.18, 0.94}, {0.28, 1.03}, {1, 1.11}};
    private static final double[][] ROLL = {{0, 0.51}, {0.09, 0.88}, {0.24, 1.42}, {0.47, 1.98}, {1, 2.63}};
    private static final double[][] LIFT = {{0, 0.51}, {0.09, 0.88}, {0.24, 1.13}, {0.47, 1.51}, {1, 2.24}};
    private static final double[][] WALL = {{0.805, 0.588}, {0.884, 0.453}, {0.944, 0.308}, {0.980, 0.156}, {0.995, 0}};
    private static final double[][] SPIKES = {{1.06, 0.6}, {1.02, 0.47}, {0.99, 0.33}, {0.975, 0.17}, {0.97, 0}};
    private static final int NEAR = 1;
    private static final int FAR = 2;
    private static final int BOTH = 3;

    MoveDarkness() {
        super("maxdarkness", "Max Darkness", 772, 4.9);
    }

    @Override
    public double launch() {
        return WORM;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("black ink bursts at the user's front", SMOKE), new Beat("the two worms run out", WORM),
                new Beat("they coil round the target", COIL), new Beat("hit: the dark dome", DOME), new Beat("it swells", SWELL),
                new Beat("its burst, the ground cracking black", BURST), new Beat("the wave rolls out", WAVE), new Beat("gone", GONE)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("darkness", 10 / 60.0, Cue.ALWAYS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, WORM + 0.1, MaxMoveCam.USER, MaxMoveCam.pose(-10, 1.3, 0.45, 0.6, 60),
                        MaxMoveCam.pose(-6, 1.2, 0.45, 0.6, 60)),
                MaxMoveCam.shot(WORM + 0.1, COIL + 0.1, MaxMoveCam.USER, MaxMoveCam.pose(-50, 2.5, 0.75, 0.25, 62, 0.4),
                        MaxMoveCam.pose(-42, 2.4, 0.8, 0.1, 62, 0.65)),
                MaxMoveCam.shot(COIL + 0.1, BURST, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 3.5, 0.6, 0.55, 62),
                        MaxMoveCam.pose(8, 4.0, 0.75, 0.75, 62)),
                MaxMoveCam.shot(BURST, 4.9, MaxMoveCam.TARGET, MaxMoveCam.pose(8, 4.4, 1.5, 0.55, 64),
                        MaxMoveCam.pose(2, 5.4, 1.75, 0.35, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        muzzle(s, t, p);
        if (t >= WORM && t < BURST) {
            for (int sign = -1; sign <= 1; sign += 2) {
                worm(s, p, t, sign);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            target(s, p, b, t);
        }
    }

    private static double[] hand(Scene s, int sign) {
        return s.atFront(0.55, 0.12, sign * 0.36, 0.25);
    }

    private static void muzzle(Scene s, double t, Painter p) {
        if (t < SMOKE || t > COIL) return;
        double ku = s.ku();
        double since = t - SMOKE;
        double left = quarter(1 - smooth((t - COIL + 0.25) / 0.25));
        for (int sign = -1; sign <= 1; sign += 2) {
            double[] at = hand(s, sign);
            double near = quarter(p.nearFade(at));
            double size = p.fit(at, ku * 0.3);
            for (int k = 0; k < 2; k++) {
                double cyc = since / 0.2 - 0.5 * k;
                if (cyc < 0) continue;
                long gen = (long) Math.floor(cyc) * 4 + k * 2 + (sign > 0 ? 1 : 0);
                double age = cyc - Math.floor(cyc);
                double grow = (cyc < 1 ? 0.5 : 0.8) + (cyc < 1 ? 0.5 : 0.25) * quarter(Math.min(1, age / 0.4));
                double a = Math.PI / 4 * Math.floor(8 * hash(s.seed + 1606, gen));
                int f = Math.min(INK_FRAMES - 1, (int) (age * INK_FRAMES));
                turned(p, at, size * grow * (age > 0.8 ? 0.7 : 1), a, 64 * f, INKS, 64, argb(WHITE, left));
            }
            double open = since / 0.45;
            if (open < 1) {
                p.sprite(RING, at, size * (0.4 + 0.9 * outCubic(open * 1.6)),
                        argb(open < 0.3 ? WHITE : open < 0.6 ? mixRgb(RED, WHITE, 0.4) : RED, quarter(1.2 - open) * near), true);
            }
            if (open < 0.5) {
                p.sprite(RING, at, size * (0.37 + 0.85 * outCubic(open * 1.6)), argb(WHITE, 0.75 * near), true);
            }
            MovePhantasm.crackle(s, p, new Body(at[0], at[1] - size * 1.1, at[2], size * 2.2, size * 2.2), t, 3, size * 0.11,
                    0.95 * left * near, 1608 + 8L * sign, RED, PINK);
            burst(s, p, at, ku * 1.1, 0, 14, since - 2 / 60.0, 0.4, SHARD, size * 0.22, new int[]{BLACK, DARK, BLACK, RED}, false,
                    1607 + sign);
        }
        MovePhantasm.crackle(s, p, s.user, t, 3, ku * 0.035, 0.9 * left, 1602, RED, PINK);
    }

    private static void turned(Painter p, double[] at, double half, double ang, int x, int y, int n, int argb) {
        double c = Math.cos(ang) * half;
        double sn = Math.sin(ang) * half;
        double[] a = add(mul(p.right, c), mul(p.up, sn));
        double[] b = add(mul(p.right, -sn), mul(p.up, c));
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

    private static double[] way(Scene s, Body b, double w0, double w1, double u, int sign, double t) {
        double kt = s.kt(b);
        double under = 1 - 0.6 * smooth((t - DOME) / 0.14);
        double r = (Math.max(b.w() * 0.5, kt * 0.35) + w1 * 1.4) * under;
        double[] from = hand(s, sign);
        double[] in = {b.x() + s.side[0] * sign * r, b.y() + w1 * 0.95, b.z() + s.side[2] * sign * r};
        if (u < REACH) {
            double k = u / REACH;
            double reach = Math.max(len(sub(in, from)), 1) * 0.5;
            double[] mid = {in[0] - s.fwd[0] * reach + s.side[0] * sign * reach * 0.4, Math.min(from[1], b.y()) + w0 * 0.5,
                    in[2] - s.fwd[2] * reach + s.side[2] * sign * reach * 0.4};
            return curve(from, mid, in, k);
        }
        double k = (u - REACH) / (1 - REACH);
        double a = k * 2 * Math.PI * 1.05;
        double c = Math.cos(a) * r * sign;
        double f = Math.sin(a) * r;
        return new double[]{b.x() + s.side[0] * c + s.fwd[0] * f, b.y() + w1 * 0.95 + k * Math.min(kt * 0.45, w1 * 2.2) * under,
                b.z() + s.side[2] * c + s.fwd[2] * f};
    }

    private static final double REACH = 0.6;
    private static final double WORM_MOST = 0.11;

    private static void worm(Scene s, Painter p, double t, int sign) {
        Body b = s.target();
        double ku = s.ku();
        double kt = s.kt(b);
        double w0 = ku * 0.11;
        double w1 = Math.min(Math.max(w0, kt * 0.2), w0 + s.dist * 0.02);
        double head = t < COIL ? REACH * smooth((t - WORM) / (COIL - WORM)) : REACH + (1 - REACH) * smooth((t - COIL) / (DOME - COIL));
        double tail = 0.97 * Math.pow(clamp01((t - DOME) / 0.65), 1.5);
        if (head <= tail + 0.01) return;
        int n = 56;
        double[][] at = new double[n + 1][];
        double[] w = new double[n + 1];
        double[] run = new double[n + 1];
        for (int i = 0; i <= n; i++) {
            double u = tail + (head - tail) * i / n;
            at[i] = way(s, b, w0, w1, u, sign, t);
            double wide = lerp(w0, w1, Math.min(1, u / REACH));
            double sway = Math.sin(u * 22 - t * 9) * wide * 0.5 * Math.min(1, u * 8);
            at[i] = add(at[i], mul(s.side, sway * Math.max(0, 1 - u / REACH)));
            if (i > 0) run[i] = run[i - 1] + len(sub(at[i], at[i - 1])) / (Math.PI * wide) * 32;
            w[i] = wide;
        }
        for (int i = 0; i <= n; i++) {
            double front = (run[n] - run[i]) / 64;
            double back = tail > 0 ? run[i] / 64 : 9;
            w[i] *= Math.sqrt(clamp01(front / 0.5 + 0.02)) * (0.15 + 0.85 * Math.sqrt(clamp01(back / 0.9)));
        }
        for (int i = 0; i <= n; i++) {
            w[i] = Math.min(w[i], WORM_MOST * len(sub(at[i], p.eye)));
        }
        double squeeze = Math.min(1, 15.0 * n / Math.max(1, run[n]));
        tube(p, at, w, run, squeeze, 1, SKIN, t * 18, argb(WHITE, 1));
        tube(p, at, w, run, squeeze, 1.04, SHINE, t * 40, argb(WHITE, 1));
        if (t < DOME) p.light(at[n], w1 * 1.5, MAGENTA, 0.25);
    }

    private static void tube(Painter p, double[][] at, double[] w, double[] run, double squeeze, double fat, int y, double slide,
            int argb) {
        int n = at.length - 1;
        double[][][] rim = new double[n + 1][9][];
        for (int i = 0; i <= n; i++) {
            double[] d = norm(sub(at[Math.min(n, i + 1)], at[Math.max(0, i - 1)]));
            double[] eye = sub(p.eye, at[i]);
            double[] front = norm(sub(eye, mul(d, dot(eye, d))));
            double[] across = cross(d, front);
            for (int k = 0; k <= 8; k++) {
                double a = Math.PI * k / 8;
                rim[i][k] = add(at[i], add(mul(across, -Math.cos(a) * w[i] * fat), mul(front, Math.sin(a) * w[i] * fat)));
            }
        }
        for (int i = 0; i < n; i++) {
            double x0 = Math.floor(run[i] * squeeze - slide);
            double x1 = Math.floor(run[i + 1] * squeeze - slide);
            double x = x0 - Math.floor(x0 / LOOP) * LOOP;
            double near = clamp01((len(sub(at[i], p.eye)) - w[i] - 0.8) / 0.8);
            if (x1 <= x0) x1 = x0 + 1;
            for (int k = 0; k < 8; k++) {
                p.piece(corners(rim[i][k], rim[i + 1][k], rim[i + 1][k + 1], rim[i][k + 1]), x, y + 4 * k, Math.min(SIZE, x + (x1 - x0)),
                        y + 4 * k + 4, MaxMoveFx.fade(argb, near), false);
            }
        }
    }

    private void target(Scene s, Painter p, Body b, double t) {
        if (t < DOME || t >= GONE) return;
        double kt = s.kt(b);
        double full = kt * DOME_SIZE;
        double f = (t - DOME) * 60;
        double since = t - BURST;
        double gone = quarter(1 - smooth((t - GONE + 0.4) / 0.4));
        double[] foot = {b.x(), b.y() + 0.02, b.z()};
        double lift = 0.015 + kt * 0.002;
        double dark = full * (t < BURST ? 2.1 * outCubic(f / 30) : lerp(2.1, 3.4, outCubic(since / 0.4)));
        ground(p, foot, dark, 0, 0, SHADOW, 64, argb(WHITE, gone));
        double close = keyed(CLOSE, Math.min(1, f / 160));
        double swell = smooth((t - SWELL) / (BURST - SWELL));
        if (t < BURST + 0.05) {
            double beat = (t - SWELL) * 60 / 7;
            double push = t < SWELL ? 0 : (1 - quarter(beat - Math.floor(beat))) * 0.07;
            double r = full * close * (1 + 0.32 * swell + push);
            double h = r * (1 + 0.08 * swell + push * 0.6);
            double rim = clamp01((f - 4) / 14);
            if (rim > 0) {
                halo(p, foot, r * (1.03 + 0.07 * rim), h * (1.03 + 0.07 * rim), f < 26 ? mixRgb(MAGENTA, RED, quarter((f - 12) / 14)) : RED,
                        0.85 * rim);
            }
            int frame = (int) Math.min(DOME_FRAMES - 1, f / 5);
            shell(p, foot, r, h, 0, DOMES + 32 * frame, 64 * (frame % 4), DOME_TOPS + 64 * (frame / 4), argb(WHITE, 1), NEAR);
            int bolt = (int) Math.min(BAND_FRAMES - 1, f / 10);
            double spin = -Math.floor(f * 0.7) * 2 * Math.PI / 256;
            double climb = lerp(0.45, 1.25, clamp01(f / 64));
            wall(p, WALL, foot, r * 1.03, h * climb, spin, BANDS + 32 * bolt, argb(WHITE, 1), false, NEAR);
            wall(p, WALL, foot, r * 1.05, h * climb, spin, BANDS + 32 * bolt, argb(WHITE, 0.2), true, NEAR);
            MovePhantasm.crackle(s, p, new Body(b.x(), b.y(), b.z(), h, r * 2.05), t, 3, kt * 0.04, 0.9 * rim, 1611, ICEBLUE,
                    f < 30 ? MAGENTA : BLUE);
        }
        if (since < 0) return;
        for (int i = 0; i < 3; i++) {
            int at = 0;
            while (at + 1 < FLOOR_AT.length && since * 60 - 3 * i >= FLOOR_AT[at + 1]) {
                at++;
            }
            ground(p, new double[]{foot[0], foot[1] + lift * (1 + 0.4 * i), foot[2]},
                    kt * FLOOR_SIZE * (1 - 0.23 * i) * (1 + 0.08 * clamp01(since / 1.3)), 2.1 * i, 128 * (at % 2), FLOORS + 128 * (at / 2),
                    128, argb(WHITE, gone));
        }
        double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
        if (flash > 0) {
            p.lightOn(b, 0.4, kt * 1.1, RED, flash * 0.75);
            double[] rays = p.onFront(b, 0.4);
            p.spin(RAYS, rays, p.fit(rays, kt * 2.2 * p.kept(b.at(0.4), rays)), 0, argb(RED, quarter(flash) * p.nearFade(rays)), true);
        }
        burst(s, p, b.at(0.4), kt * 5.5, 0, 22, since - 2 / 60.0, 0.45, STREAK, kt * 0.2, new int[]{MAGENTA, RED, PINK}, true, 1621);
        burst(s, p, b.at(0.5), kt * 3.4, kt * 2, 22, since, 0.7, SHARD, kt * 0.12, new int[]{BLACK, DARK}, false, 1622);
        double size = full * 1.43;
        tatters(p, foot, size, size * 1.45, since / 0.42, 0, 1);
        tatters(p, foot, size * 0.95, size * 1.75, (since - 0.06) / 0.45, 1, 1);
        tatters(p, foot, full * 1.0, full * 1.45, (since - 0.1) / 0.9, 2, gone);
        for (int i = 0; i < 3; i++) {
            double u = ((t - BURST) * 60 - 2 - 22 * i) / 70;
            if (u < 0 || u >= 1) continue;
            double r = full * (1.6 - 0.22 * i) * lerp(1, 1.38, u);
            double turn = i * 2.4 - Math.floor(u * 70) * 2 * Math.PI / 256;
            wall(p, WALL, foot, r, full * lerp(0.3, 0.75, u), turn, HOOPS + 32 * (int) (u * BAND_FRAMES),
                    argb(WHITE, gone * quarter((1 - u) / 0.3)), false, BOTH);
        }
        for (int i = 0; i < 4; i++) {
            double u = ((t - WAVE) * 60 - 17 * i) / 50;
            if (u < 0 || u >= 1) continue;
            int frame = (int) (u * WAVE_FRAMES);
            double r = full * 1.2 * keyed(ROLL, u);
            double turn = 2 * Math.PI * Math.floor(256 * hash(s.seed + 1630, i)) / 256 - Math.floor(u * 50) * 2 * Math.PI / 512;
            double h = kt * 0.7 * Math.min(1.3, keyed(LIFT, u));
            wall(p, SPIKES, foot, r, h, turn, WAVES + 32 * frame, argb(WHITE, gone), false, BOTH);
        }
        rising(s, p, foot, kt * 2.2, kt * 1.4, 14, 0.6, t, BURST + 0.1, GONE - 0.6, SPARK, kt * 0.06, new int[]{BLUE, ICEBLUE, MAGENTA},
                1623);
    }

    private static final double DOME_SIZE = 1.2;
    private static final double FLOOR_SIZE = 6.2;

    private static void tatters(Painter p, double[] foot, double r0, double r1, double u, int i, double a) {
        if (u < 0 || u >= 1) return;
        int f = (int) (u * CROWN_FRAMES);
        double r = lerp(r0, r1, outCubic(u));
        double h = r * (i == 2 ? 0.95 : 1.05);
        shell(p, foot, r, h, i * 0.7 - Math.floor(u * 30) * 2 * Math.PI / 256, CROWNS + 32 * f, 64 * (f % 4), CROWN_TOPS + 64 * (f / 4),
                argb(WHITE, a), u < 0.5 ? BOTH : FAR);
    }

    private static boolean shown(Painter p, double[] a, double[] c, double[] out, int sides) {
        return sides == BOTH || dot(out, sub(p.eye, mul(add(a, c), 0.5))) > 0 == (sides == NEAR);
    }

    private static void shell(Painter p, double[] foot, double r, double h, double turn, int sides, int topX, int topY, int argb,
            int show) {
        if (r <= 0 || h <= 0) return;
        for (int face = 0; face < 5; face++) {
            for (int i = 0; i < 8; i++) {
                for (int j = 0; j < (face < 4 ? 4 : 8); j++) {
                    double[][] q = {round(face, i, j + 1), round(face, i + 1, j + 1), round(face, i + 1, j), round(face, i, j)};
                    double[] out = round(face, i + 0.5, j + 0.5);
                    double[] c = new double[12];
                    for (int k = 0; k < 4; k++) {
                        System.arraycopy(placed(foot, q[k], r, h, turn), 0, c, k * 3, 3);
                    }
                    if (show != BOTH) {
                        double[] mid = placed(foot, out, r, h, turn);
                        double[] way = sub(placed(foot, new double[]{out[0] / r, out[1] / h, out[2] / r}, 1, 1, turn), foot);
                        if (dot(way, sub(p.eye, mid)) > 0 != (show == NEAR)) continue;
                    }
                    double x = face < 4 ? 64 * face + 8 * i : topX + 8 * i;
                    double y = (face < 4 ? sides : topY) + 8 * j;
                    p.piece(c, x, y, x + 8, y + 8, argb, false);
                }
            }
        }
    }

    private static double[] round(int face, double i, double j) {
        double a = Math.toRadians(i / 8 * 90 - 45);
        if (face == 4) return norm(new double[]{Math.tan(a), 1, Math.tan(Math.toRadians(j / 8 * 90 - 45))});
        double y = Math.tan(Math.toRadians(45 * (1 - j / 4))) * Math.cos(a);
        double lon = face * Math.PI / 2 + a;
        return norm(new double[]{Math.cos(lon), y, Math.sin(lon)});
    }

    private static double[] placed(double[] foot, double[] d, double r, double h, double turn) {
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        return new double[]{foot[0] + (d[0] * c - d[2] * s) * r, foot[1] + d[1] * h, foot[2] + (d[0] * s + d[2] * c) * r};
    }

    private static void wall(Painter p, double[][] curve, double[] foot, double r, double h, double turn, int y, int argb, boolean add,
            int show) {
        for (int i = 0; i < 32; i++) {
            double a0 = turn + 2 * Math.PI * i / 32;
            double a1 = turn + 2 * Math.PI * (i + 1) / 32;
            double am = (a0 + a1) / 2;
            for (int j = 0; j < 4; j++) {
                double r0 = r * curve[j][0];
                double r1 = r * curve[j + 1][0];
                double y0 = foot[1] + h * curve[j][1];
                double y1 = foot[1] + h * curve[j + 1][1];
                double[] a = {foot[0] + Math.cos(a0) * r1, y1, foot[2] + Math.sin(a0) * r1};
                double[] b = {foot[0] + Math.cos(a1) * r1, y1, foot[2] + Math.sin(a1) * r1};
                double[] c = {foot[0] + Math.cos(a1) * r0, y0, foot[2] + Math.sin(a1) * r0};
                double[] d = {foot[0] + Math.cos(a0) * r0, y0, foot[2] + Math.sin(a0) * r0};
                if (!shown(p, a, c, new double[]{Math.cos(am), (r1 - r0) / Math.max(1e-6, y0 - y1), Math.sin(am)}, show)) continue;
                double near = quarter(p.nearFade(mul(add(a, c), 0.5)));
                p.piece(corners(a, b, c, d), 8 * i, y + 8 * j, 8 * i + 8, y + 8 * j + 8, MaxMoveFx.fade(argb, near), add);
            }
        }
    }

    private static void halo(Painter p, double[] foot, double r, double h, int rgb, double a) {
        float[] c = uv(SOLID);
        for (int i = 0; i < 48; i++) {
            for (int j = 0; j < 12; j++) {
                double a0 = 2 * Math.PI * i / 48;
                double a1 = 2 * Math.PI * (i + 1) / 48;
                double b0 = Math.PI / 2 * j / 12;
                double b1 = Math.PI / 2 * (j + 1) / 12;
                double am = (a0 + a1) / 2;
                double bm = (b0 + b1) / 2;
                double[] out = norm(new double[]{Math.cos(am) * Math.cos(bm) / r, Math.sin(bm) / h, Math.sin(am) * Math.cos(bm) / r});
                double[] mid = {foot[0] + Math.cos(am) * Math.cos(bm) * r, foot[1] + Math.sin(bm) * h,
                        foot[2] + Math.sin(am) * Math.cos(bm) * r};
                double facing = dot(out, norm(sub(p.eye, mid)));
                if (facing > 0) continue;
                double[] q = new double[12];
                double[][] at = {{a0, b0}, {a1, b0}, {a1, b1}, {a0, b1}};
                for (int k = 0; k < 4; k++) {
                    q[k * 3] = foot[0] + Math.cos(at[k][0]) * Math.cos(at[k][1]) * r;
                    q[k * 3 + 1] = foot[1] + Math.sin(at[k][1]) * h;
                    q[k * 3 + 2] = foot[2] + Math.sin(at[k][0]) * Math.cos(at[k][1]) * r;
                }
                p.out.quad(q, new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb(rgb, a * quarter(1 + facing)), false);
            }
        }
    }

    private static void ground(Painter p, double[] at, double half, double turn, int x, int y, int n, int argb) {
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double step = n / 8.0;
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) {
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double u = (i + (k == 1 || k == 2 ? 1 : 0)) / 4.0 - 1;
                    double v = (j + (k < 2 ? 1 : 0)) / 4.0 - 1;
                    q[k * 3] = at[0] + (u * c - v * s) * half;
                    q[k * 3 + 1] = at[1];
                    q[k * 3 + 2] = at[2] + (u * s + v * c) * half;
                }
                p.piece(q, x + i * step, y + j * step, x + (i + 1) * step, y + (j + 1) * step, argb, false);
            }
        }
    }
}
