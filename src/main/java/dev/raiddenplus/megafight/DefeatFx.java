package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.Motion;
import dev.raiddenplus.megafight.EntranceFx.Batch;

import java.util.Arrays;

import static dev.raiddenplus.megafight.EntranceScene.hash;

/** The light of a Mega boss's defeat, after Z-A's own. */
public final class DefeatFx {
    public static final int SMOKE = 0;
    public static final int GLOW = 1;
    public static final int LIGHT = 2;
    public static final int BATCHES = 3;
    private static final String WHITE_BALL = "cobblemon:textures/particle/white_ball.png";
    public static final String[] TEXTURES = {WHITE_BALL, WHITE_BALL, WHITE_BALL};
    public static final boolean[] ADDED = {false, true, false};
    public static final int CHARGE = 70;
    public static final int BURST = 104;
    public static final int CHANGE = 109;
    public static final int OVER = 170;
    public static final int BALL = 51;
    public static final int FLASH = 81;
    public static final int STONE = 92;
    public static final int FALL = 129;
    public static final int PALM = 186;
    public static final int FIST = 201;
    public static final int GONE = 205;
    public static final double SIZE = 0.55 * 0.9375;
    private static final double PX = 1 / 16.0;
    private static final double TEXEL = 0.5;

    private static final int WHITE = 0xFFFFFF;
    private static final int PALE = 0xFFDDF8;
    private static final int ROSE = 0xFF9AF0;
    private static final int PINK = 0xFF52E2;
    private static final int DEEP = 0xD62CC4;
    private static final int TEAL = 0x3FE0C0;
    private static final int MINT = 0xB6FFE9;
    private static final int SEA = 0x1C9C92;

    public record Boss(double x, double y, double z, double fx, double fz, double ahead, double back, double side, double up,
            double plainUp, double plainSide) {
        double half() {
            return Math.max(0.6, 0.5 * Math.max(up, Math.max(ahead + back, 2 * side)));
        }
    }

    public final Batch[] batches = {new Batch(), new Batch(), new Batch()};

    private float[] quads = new float[12 * 4096];
    private int[] colours = new int[4096];
    private float[] away = new float[4096];
    private int many;
    private long[] order = new long[4096];

    private double[] eye = new double[3];
    private double ox;
    private double oy;
    private double oz;
    private double rx;
    private double rz;
    private double nx;
    private double nz;
    private double unit = 1;
    private double lookX;
    private double lookZ;
    private double lastStone = Double.MAX_VALUE;

    public void arena(double f, Boss b, double[] eye) {
        begin(eye);
        if (f >= CHARGE && f < CHANGE) {
            before(f, b);
        } else if (f >= CHANGE && f < OVER) {
            after(f - CHANGE, b);
        }
        sort();
    }

    private static double pixel(double half) {
        return PX * Math.max(1, Math.round(half * 0.62));
    }

    private void before(double f, Boss b) {
        double half = b.half();
        double px = pixel(half);
        double mid = (b.ahead - b.back) / 2;
        from(b.x + b.fx * mid, b.y + b.up * 0.5, b.z + b.fz * mid, b.fx, b.fz, half);
        double floor = -b.up * 0.5 / half;
        charge(f, px / half, floor);
        double k = (f - BURST) / (CHANGE - BURST);
        if (k <= 0) return;
        double r = 0.3 + 0.75 * Math.pow(k, 0.55);
        halo(0, 0, 0, r * 1.6, PINK, 0.9, f, 0.25);
        ball(0, 0, 0, r, 1, PALE, ROSE);
    }

    private void after(double t, Boss b) {
        double half = Math.max(0.6, Math.max(0.85 * b.plainUp, 0.85 * b.plainSide));
        double p = pixel(half) / half;
        double low = 0.5 * b.plainUp / half;
        from(b.x, b.y, b.z, b.fx, b.fz, half);
        smoke(t);
        opened(t, low);
        ring(t - 0.5, p, 2.7, 17, 3);
        ring(t - 5, p, 1.9, 17, 1);
        lift(t, p);
        for (int i = 0; i < LEAVING.length; i++) {
            leaving(t, i, p);
        }
        thrown(t, p, low);
    }

    private static final double[][] RAYS = {{-9, -0.25, 74, 0, 1.5}, {27, -0.15, 76, 1, 1.5}, {8, -0.05, 80, 2, 1}, {-31, -0.1, 84, 3, 1},
            {-83, -0.05, 82, 0, 1}, {94, -0.15, 85, 1, 1.5}, {-97, -0.2, 88, 1, 1}, {82, -0.05, 90, 0, 1}, {47, -0.3, 91, 2, 1},
            {-62, -0.2, 93, 0, 1.5}, {104, -0.05, 95, 3, 1}};
    private static final int[] RAY = {0xB9D2FF, 0xFFE9B0, 0xC4FFE0, 0xFFC4F6};
    private static final double[] STEPS = {0, 0.22, 0.42, 0.68, 1};
    private static final double[][] STREAMS = {{-24, -0.3, 77, 0.15, 80}, {14, -0.25, 82, 0.12, 56}, {98, 0.1, 86, 0.09, 50},
            {-49, -0.1, 91, 0.11, 44}};

    private void charge(double f, double p, double floor) {
        double t = f - CHARGE;
        double k = Motion.smooth(t / 30);
        halo(0, 0.05, -0.3, 0.5 + 1.35 * k, DEEP, 0.3 + 0.7 * k, f, 0.32);
        if (k > 0.3) halo(0, 0, -0.1, 0.35 + 1.0 * k, PINK, 0.2 + 0.7 * k, f + 40, 0.25);
        for (int i = 0; i < RAYS.length; i++) {
            double[] r = RAYS[i];
            double since = f - r[2];
            double far = 5.6 * Motion.smooth(since / 11);
            double near = 0.12;
            if (far <= near) continue;
            double a = Math.toRadians(r[0] + (r[0] < 0 ? -1 : 1) * 0.12 * since);
            double lit = Math.min(1, 0.45 + 0.07 * since) * (0.85 + 0.15 * hash(i, (int) (f / 3)));
            for (int s = 0; s < 4; s++) {
                beam(Math.sin(a), Math.cos(a), r[1], near + (far - near) * STEPS[s], near + (far - near) * STEPS[s + 1],
                        r[4] * p * (s < 2 ? 0.8 : 1), RAY[(int) r[3]], step(lit * (0.9 - 0.2 * s)), floor);
            }
        }
        for (int i = 0; i < STREAMS.length; i++) {
            double[] r = STREAMS[i];
            double a = Math.toRadians(r[0]);
            double right = Math.sin(a);
            double up = Math.cos(a);
            double to = r[1];
            for (int j = 0; j < r[4]; j++) {
                long id = 1000L * i + j;
                double run = (f - r[2]) * (0.028 + 0.022 * hash(id, 1)) + hash(id, 2) - 1;
                if (f < r[2] || run < 0) continue;
                double s = run % 1;
                double d = 0.5 + 3.4 * s;
                double off = r[3] * (0.35 + s) * 4;
                double ax = (hash(id, 3) - 0.5) * off;
                double ay = (hash(id, 4) - 0.5) * off;
                double az = (hash(id, 5) - 0.5) * off;
                if (up * d + ay < floor + p) continue;
                double lit = s < 0.1 ? s * 10 : s > 0.75 ? (1 - s) * 4 : 1;
                streak(right * d + ax, up * d + ay, to * d + az, right + ax * 0.3, up + ay * 0.3, to + az * 0.3,
                        (1 + (int) (3 * hash(id, 6))) * p, (hash(id, 7) < 0.25 ? 0.9 : 0.6) * p,
                        id % 4 == 0 ? PALE : id % 4 == 1 ? DEEP : PINK, step(lit));
            }
        }
        for (int j = 0; j < 22; j++) {
            long id = 9000 + j;
            double since = t - 22 * hash(id, 1);
            double x = (hash(id, 2) - 0.5) * 6.4;
            double y = (hash(id, 3) - 0.25) * 3.4 + since * 0.008;
            double z = -1.6 + 1.8 * hash(id, 4);
            if (since < 0 || y < floor + p || blink(id, f)) continue;
            cube(x, y, z, (j % 5 == 0 ? 1.6 : 0.9) * p, j % 3 == 0 ? WHITE : ROSE, step(since / 6));
        }
    }

    private void opened(double t, double low) {
        if (t >= 9) return;
        double k = Motion.smooth((t + 1) / 9);
        double g = 1.85 - 1.35 * k;
        halo(0, low, 0, g * 1.7, PINK, 0.9 * (1 - 0.6 * k), t + CHANGE, 0.3);
        ball(0, low, 0, g, 1 - clamp((t - 4) / 5), PALE, ROSE);
    }

    private void ring(double t, double p, double far, double lasts, int high) {
        if (t < 0 || t >= lasts) return;
        double k = t / lasts;
        double r = 0.5 + (far - 0.5) * (1 - Math.pow(1 - k, 2.2));
        double left = 1 - k;
        double tall = Math.max(1, Math.ceil(high * left)) * p;
        double wide = (1 + Math.ceil(3 * left)) * p;
        int sides = 72;
        for (int i = 0; i < sides; i++) {
            if (hash(i, 61 + high) < (k - 0.45) * 1.7) continue;
            double a = 2 * Math.PI * i / sides;
            double b = 2 * Math.PI * (i + 1) / sides;
            double x0 = Math.cos(a);
            double z0 = Math.sin(a);
            double x1 = Math.cos(b);
            double z1 = Math.sin(b);
            for (int c = 0; c < 2; c++) {
                double in = c == 0 ? r - wide / 2 : r;
                double out = in + wide / 2;
                double y0 = 0.02;
                double y1 = y0 + (c == 0 ? tall : tall * 0.4);
                double alpha = step(left * (c == 0 ? 1.3 : 0.8));
                int top = argb(c == 0 ? k < 0.45 ? WHITE : PALE : PINK, alpha);
                int side = argb(c == 0 ? PALE : DEEP, alpha);
                face(new double[]{x0 * in, y1, z0 * in}, new double[]{x1 * in, y1, z1 * in}, new double[]{x1 * out, y1, z1 * out},
                        new double[]{x0 * out, y1, z0 * out}, Y, top);
                face(new double[]{x0 * out, y0, z0 * out}, new double[]{x1 * out, y0, z1 * out}, new double[]{x1 * out, y1, z1 * out},
                        new double[]{x0 * out, y1, z0 * out}, new double[]{x0 + x1, 0, z0 + z1}, side);
                face(new double[]{x0 * in, y0, z0 * in}, new double[]{x1 * in, y0, z1 * in}, new double[]{x1 * in, y1, z1 * in},
                        new double[]{x0 * in, y1, z0 * in}, new double[]{-x0 - x1, 0, -z0 - z1}, side);
            }
        }
    }

    private void lift(double t, double p) {
        for (int i = 0; i < 11; i++) {
            double k = (t - 2 - 12 * hash(i, 71)) / (28 + 14 * hash(i, 72));
            if (k <= 0 || k >= 1) continue;
            double a = 2 * Math.PI * (i + hash(i, 73)) / 11;
            double out = 0.18 + 0.4 * hash(i, 74);
            double x = Math.cos(a) * out;
            double z = Math.sin(a) * out * 0.7 - 0.3;
            double low = 0.45 + 2.9 * k * k;
            double l = (1.5 - 0.9 * k) * (0.6 + 0.6 * hash(i, 75));
            double spread = 0.16;
            for (int s = 0; s < 3; s++) {
                double y = low + l * (s + 0.5) / 3;
                double w = 1 + spread * y;
                streak(x * w, y, z * w, x * spread, 1, z * spread, l / 3, p * (s == 1 ? 1 : 0.6), s == 1 ? PALE : PINK,
                        step((1 - k) * (s == 1 ? 1.1 : 0.7)));
            }
        }
    }

    private static final double[][][] LEAVING = {
            {{-1.7, 0.08, 0.5}, {-0.7, 0.1, 1.0}, {0.55, 0.45, 0.8}, {1.35, 1.3, 0.1}, {2.0, 2.3, -0.7}, {3.1, 3.4, -1.4},
                    {4.6, 4.6, -2.0}},
            {{1.5, 0.05, 0.3}, {0.8, 0.25, 0.9}, {-0.35, 0.8, 0.6}, {-1.5, 1.6, -0.2}, {-2.5, 2.6, -0.9}, {-2.6, 3.6, -1.4},
                    {-1.6, 4.0, -1.7}, {-0.8, 3.4, -1.5}},
            {{0.1, 0.1, -0.7}, {1.2, 0.1, -0.8}, {2.5, 0.25, -0.5}, {3.8, 0.8, -0.6}, {4.7, 1.9, -1.2}, {4.8, 3.4, -2.0}},
            {{-0.2, 0.15, -0.8}, {-1.0, 0.55, -1.1}, {-2.0, 1.35, -1.5}, {-3.2, 1.85, -1.6}, {-4.5, 1.8, -1.4}, {-6.2, 2.3, -1.6}},
            {{-0.7, 0.2, -0.75}, {-0.4, 1.15, -1.1}, {0.4, 2.0, -1.3}, {1.2, 2.1, -1.2}, {1.6, 1.45, -0.9}, {1.3, 0.75, -0.6}}};
    private static final double[][] LEAVES = {{-3, 18, 13, 60, 6}, {-1, 24, 15, 57, 6}, {-2, 16, 4, 36, 5}, {0, 20, 7, 42, 5},
            {3, 20, 9, 34, 3}};

    private void leaving(double t, int i, double p) {
        double[] l = LEAVES[i];
        double head = 1 - Math.pow(1 - clamp((t - l[0]) / (l[1] - l[0])), 2.2);
        double tail = Motion.smooth((t - l[2]) / (l[3] - l[2]));
        double thin = Motion.curve(t, 0, 1.0, 9, 1.0, 22, 0.55, 40, 0.3);
        ribbons(i, head, tail, Math.max(1, l[4] * thin), p, i, 0.4 + 0.6 * thin, 0.17);
    }

    private void thrown(double t, double p, double low) {
        for (int j = 0; j < 58; j++) {
            long id = 12000 + j;
            double since = t - 3 * hash(id, 1);
            double lasts = 34 + 27 * hash(id, 2);
            if (since < 0 || since >= lasts || since > 14 && blink(id, t)) continue;
            double a = 2 * Math.PI * hash(id, 3);
            double up = 0.15 + 1.1 * hash(id, 4);
            double n = Math.sqrt(1 + up * up);
            double fast = Math.exp(-since / 8);
            double run = 0.45 + (0.8 + 2.3 * hash(id, 5)) * (1 - fast);
            double x = Math.cos(a) / n * run;
            double z = Math.sin(a) / n * run * (Math.sin(a) > 0 ? 0.35 : 1);
            double y = low + up / n * run + 0.012 * since - 0.00035 * since * since;
            if (y < p) continue;
            double size = (j % 6 == 0 ? 1.6 : 0.9) * p;
            double alpha = step((lasts - since) / 9);
            int colour = j % 3 == 0 ? WHITE : j % 3 == 1 ? ROSE : PINK;
            if (fast > 0.25) {
                streak(x, y, z, Math.cos(a), up, Math.sin(a), size * (1 + 5 * fast), size, colour, alpha);
            } else {
                cube(x, y, z, size, colour, alpha);
            }
        }
    }

    private static final double[][] PUFFS = {{-3.6, 0.35, -2.0, 1.1, 0.62, 4}, {-2.3, 0.2, -2.8, 0.85, 0.7, 7},
            {-0.8, 0.2, -3.4, 0.8, 0.55, 9}, {1.7, 0.3, -2.6, 1.0, 0.75, 8}, {3.5, 0.3, -2.0, 0.95, 0.6, 5}, {5.3, 0.25, -2.9, 0.9, 0.6, 7},
            {6.8, 0.5, -3.4, 1.3, 0.45, 8}, {-5.4, 0.25, -3.0, 0.9, 0.55, 8}, {-4.8, 0.8, -2.6, 1.4, 0.32, 6},
            {4.9, 0.7, -2.8, 1.3, 0.32, 7}, {-2.4, 2.0, -3.8, 2.3, 0.3, 4}, {2.0, 2.4, -4.0, 2.5, 0.3, 3}, {5.0, 3.0, -4.4, 2.0, 0.22, 6},
            {-5.6, 3.1, -4.4, 2.1, 0.22, 7}};

    private void smoke(double t) {
        for (int i = 0; i < PUFFS.length; i++) {
            double[] s = PUFFS[i];
            double since = t - s[5];
            double in = clamp(since / 9);
            double k = since / 60;
            double drift = 1 + 0.12 * k;
            if (since > 0) {
                puff(s[0] * drift, s[1] + 0.12 * k, s[2], s[3] * (0.65 + 0.35 * Math.sqrt(in) + 0.12 * k), i,
                        i % 2 == 0 ? 0xF03CDC : 0xC832E0, 0xA022B4, s[4] * in * (1 - 0.5 * clamp((t - 48) / 26)), since);
            }
        }
    }

    private static final double[][][] COMING = {
            {{-3.5, 0.7, 0.3}, {-2.7, 1.1, 0.1}, {-1.95, 1.12, -0.2}, {-1.35, 0.55, -0.4}, {-1.3, -0.2, -0.3}, {-1.7, -0.75, 0.1},
                    {-2.05, -0.62, 0.35}, {-1.75, -0.12, 0.4}, {-0.95, 0.2, 0.2}, {0, 0, 0}},
            {{-3.4, -0.85, 0.2}, {-1.8, -1.22, 0.35}, {0, -1.3, 0.2}, {1.55, -1.0, -0.2}, {2.5, -0.25, -0.7}, {2.35, 0.6, -0.9},
                    {1.5, 0.85, -0.7}, {0.6, 0.45, -0.3}, {0, 0, 0}},
            {{1.95, 2.3, -0.5}, {1.8, 1.1, -0.4}, {1.65, -0.1, -0.2}, {1.35, -0.95, 0.1}, {0.8, -1.1, 0.35}, {0.3, -0.75, 0.3},
                    {0.08, -0.3, 0.1}, {0, 0, 0}},
            {{-2.9, 1.5, -1.0}, {-1.7, 1.72, -1.3}, {-0.5, 1.3, -1.3}, {0.3, 0.55, -1.0}, {0.55, -0.15, -0.6}, {0.3, -0.42, -0.3},
                    {0, 0, 0}},
            {{0.75, 0.35, -1.5}, {1.1, 1.0, -1.6}, {1.75, 1.05, -1.6}, {2.3, 0.3, -1.5}, {2.05, -0.75, -1.3}, {1.2, -1.2, -1.0},
                    {0.4, -0.95, -0.6}, {0.1, -0.35, -0.2}, {0, 0, 0}}};
    private static final double[][] COMES = {{-14, 34, 20, 50, 2, 1}, {-2, 35, 23, 48, 2, 1}, {3, 32, 23, 45, 2, 1},
            {-8, 29, 16, 42, 1.5, 0.9}, {-12, 33, 17, 47, 1, 0.45}};

    public double height = 2.4;

    public void stone(double g, double[] point, double[] palm, double fx, double fz, double[] eye) {
        begin(eye);
        if (g >= 0 && g < GONE + 12) {
            if (g < lastStone) {
                double x = eye[0] - point[0];
                double z = eye[2] - point[2];
                double n = Math.hypot(x, z);
                lookX = n < 0.05 ? fx : x / n;
                lookZ = n < 0.05 ? fz : z / n;
            }
            lastStone = g;
            if (g < FALL) {
                from(point[0], point[1], point[2], lookX, lookZ, 1);
                gather(g);
                flash(g);
            }
            if (g >= STONE) {
                double[] at = stoneAt(g, point, palm, height);
                from(at[0], at[1], at[2], g < FALL ? lookX : fx, g < FALL ? lookZ : fz, 1);
                glow(g);
            }
        }
        sort();
    }

    public static double[] stoneAt(double g, double[] point, double[] palm, double fall) {
        double there = clamp((g - STONE) / 5);
        if (g < FALL) return new double[]{point[0], point[1] + 0.02 * Math.sin((g - STONE) * 0.13), point[2],
                SIZE * (0.5 + 0.5 * Motion.smooth(there)), there};
        double k = clamp((g - FALL) / (PALM - FALL));
        return new double[]{palm[0], palm[1] + fall * Math.pow(1 - k, 1.7), palm[2], SIZE, 1};
    }

    private void gather(double g) {
        for (int i = 0; i < 9; i++) {
            double k = clamp((g - 16 * hash(i, 83)) / 42);
            double x = (i % 3 - 1) * 2.0 + 1.1 * (hash(i, 81) - 0.5);
            double y = (i / 3 - 1) * 1.05 + 0.6 * (hash(i, 82) - 0.5);
            if (i != 4 && k < 1) {
                puff(x * (1 - 0.18 * k), y * (1 - 0.18 * k), -1.1 - 0.9 * hash(i, 84), 0.95 + 0.4 * hash(i, 85), 20 + i, 0xF45AE6, 0xC23ACC,
                        0.58 * (1 - k), g);
            }
        }
        for (int i = 0; i < COMING.length; i++) {
            double[] l = COMES[i];
            double head = clamp((g - l[0]) / (l[1] - l[0]));
            ribbons(LEAVING.length + i, 0.65 * head + 0.35 * head * head, Motion.smooth((g - l[2]) / (l[3] - l[2])), l[4], PX, 10 + i, l[5],
                    0.2);
        }
        double r = Motion.curve(g, 27, 0, 40, 0.22, BALL, 0.3, 74, 0.17, FLASH, 0.06);
        if (g > 27 && g < FLASH) {
            shine(r * 3, PINK, 0.85, g, 0.2);
            disc(null, r, ROSE);
        }
        for (int j = 0; j < 40; j++) {
            long id = 21000 + j;
            double k = (g - 14 - 50 * hash(id, 1)) / (12 + 9 * hash(id, 2));
            if (k <= 0 || k >= 1) continue;
            double a = 2 * Math.PI * hash(id, 3) + 1.4 * k;
            double b = Math.PI * (hash(id, 4) - 0.5);
            double d = (0.55 + 0.9 * hash(id, 5)) * (1 - k * k);
            cube(Math.cos(a) * Math.cos(b) * d, Math.sin(b) * d, Math.sin(a) * Math.cos(b) * d, PX * (j % 4 == 0 ? 0.9 : 0.55),
                    j % 3 == 0 ? WHITE : j % 3 == 1 ? ROSE : PINK, step(k * 5));
        }
    }

    private static final String[] SYMBOL = {"        ######      ", "      #######       ", "     ######         ", "    ###  ##         ",
            "   #####  ##        ", "   ##  ######       ", "  ####   ######     ", "  #####     ####    ", "  ## ####     ###   ",
            "  ##   ####    ###  ", "  ###    ####   ##  ", "   ###     #### ##  ", "    ####     #####  ", "     ######   ####  ",
            "       ######  ##   ", "        ##  #####   ", "         ##  ###    ", "         ######     ", "       #######      ",
            "      ######        "};
    private static final int[] DOWN = {0x4A5BFF, 0x3C86FF, 0x36C4F4, 0x3DE8C8, 0x54EE86, 0x7CF050};
    private static final int[] BITS = {0xFFFFFF, 0xB6FFE9, 0xFFC4F6, 0xFFF0A8, 0xA8D8FF};

    private void flash(double g) {
        double t = g - FLASH;
        if (t < 0) return;
        double r = Motion.curve(t, 0, 0.06, 2, 0.16, 5, 0.52, 8, 0.4, 13, 0.15, 17, 0.1);
        if (t < 26) {
            shine(Motion.curve(t, 0, 0.2, 5, 1.4, 12, 1.1, 26, 0.55), TEAL, 0.62 * (1 - Math.max(0, t - 8) / 18), g, 0.22);
        }
        if (t < 17) disc(batches[LIGHT], r, MINT);
        if (t > 1.5 && t < 11) {
            for (int i = 0; i < 8; i++) {
                double k = (t - 1.5) / 9.5;
                double a = Math.toRadians(12 + 45 * i);
                double l = (i % 2 == 0 ? 1.05 : 0.7) * Math.sin(Math.PI * Math.min(1, 0.25 + k));
                for (int s = 0; s < 3; s++) {
                    beam(Math.cos(a), Math.sin(a), 0.12 * (i % 3 - 1), r * 0.8 + l * s / 3, r * 0.8 + l * (s + 1) / 3, PX * (1 - 0.3 * s),
                            s == 0 ? WHITE : MINT, step(1 - k * 0.7 - 0.2 * s), -99);
                }
            }
        }
        if (t > 1 && t < 10) {
            for (int i = 0; i < 28; i++) {
                double k = (t - 1) / 9;
                double h = 0.1 + 0.7 * Math.sqrt(k);
                double a = 2 * Math.PI * i / 28;
                if (hash(i, 91) >= (k - 0.4) * 1.7) {
                    streak(Math.cos(a) * h, Math.sin(a) * h, 0, -Math.sin(a), Math.cos(a), 0, 2 * Math.PI * h / 28,
                            PX * (k < 0.5 ? 1.5 : 1), i % 4 == 0 ? 0xFFF0A8 : MINT, step(1 - k * 0.6));
                }
            }
        }
        symbol(t);
        for (int j = 0; j < 34; j++) {
            long id = 22000 + j;
            double since = t - 4 - 2 * hash(id, 1);
            double lasts = 13 + 18 * hash(id, 2);
            if (since < 0 || since >= lasts || since > 7 && blink(id, g)) continue;
            double a = 2 * Math.PI * hash(id, 3);
            double b = 0.6 * Math.PI * (hash(id, 4) - 0.5);
            double d = 0.3 + (0.35 + 0.75 * hash(id, 5)) * (1 - Math.exp(-since / 5));
            cube(Math.cos(a) * Math.cos(b) * d, Math.sin(a) * d - 0.0006 * since * since, Math.sin(b) * d * 0.6,
                    PX * (j % 5 == 0 ? 1.2 : 0.7), BITS[j % BITS.length], step((lasts - since) / 6));
        }
    }

    private void symbol(double t) {
        if (t < 4 || t >= 28) return;
        double turn = Math.toRadians(Motion.curve(t, 4, -66, 12, -18, 28, 24));
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double in = (t - 4) / 5;
        double out = (t - 17) / 11;
        double[] across = {c, 0, s};
        double[] ahead = {-s, 0, c};
        int n = SYMBOL.length;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (!shows(x, y, in, out)) continue;
                double a = (x + 0.5 - n / 2.0) * PX;
                int colour = DOWN[Math.min(DOWN.length - 1, y * DOWN.length / n)];
                box(new double[]{a * c, (n / 2.0 - y - 0.5) * PX, a * s}, across, Y, ahead, PX, PX, PX * 1.5, argb(colour, 1),
                        argb(shade(colour, 0.72), 1), argb(shade(colour, 0.85), 1),
                        (shows(x + 1, y, in, out) ? 0 : 1) | (shows(x - 1, y, in, out) ? 0 : 2) | (shows(x, y - 1, in, out) ? 0 : 4)
                                | (shows(x, y + 1, in, out) ? 0 : 8) | 48);
            }
        }
    }

    private static boolean shows(int x, int y, double in, double out) {
        int n = SYMBOL.length;
        return x >= 0 && y >= 0 && x < n && y < n && SYMBOL[y].charAt(x) == '#' && Math.hypot(x - n / 2.0, y - n / 2.0) / n < 0.75 * in
                && hash(y * 40L + x, 95) >= out;
    }

    private void glow(double g) {
        double shut = clamp((g - FIST + 1) / 5);
        double breath = 0.85 + 0.15 * Math.sin(g * 0.16);
        double lit = clamp((g - STONE) / 6) * (1 - shut) * breath;
        if (lit > 0.02) {
            double[] at = world(0, 0, 0);
            double[] b = unit(new double[]{at[0] * rx + at[2] * rz, at[1], at[0] * nx + at[2] * nz});
            halo(0.26 * b[0], 0.26 * b[1], 0.26 * b[2], 0.8 * (0.8 + 0.2 * breath), SEA, 0.5 * lit, g * 0.5, 0.12);
            halo(0.24 * b[0], 0.24 * b[1], 0.24 * b[2], 0.42, TEAL, 0.45 * lit, g * 0.5, 0.1);
        }
        if (g > STONE + 8 && g < PALM + 6) {
            for (int i = 0; i < 4; i++) {
                double u = g / 22 + i / 4.0;
                double k = (u - Math.floor(u)) / 0.45;
                long id = 23000 + i * 100L + (long) Math.floor(u);
                double a = 2 * Math.PI * hash(id, 1);
                double d = 0.36 + 0.2 * hash(id, 2);
                if (k < 1) glint(Math.cos(a) * d, Math.sin(a) * d + 0.05, 0.05, Math.sin(Math.PI * k));
            }
        }
        double t = g - FIST;
        if (t > 0) {
            for (int j = 0; j < 10; j++) {
                long id = 24000 + j;
                double a = 2 * Math.PI * (j + hash(id, 1)) / 10;
                double d = 0.14 + 0.24 * (1 - Math.exp(-t / 4)) * (0.6 + 0.6 * hash(id, 2));
                double lasts = 6 + 7 * hash(id, 3);
                if (t < lasts) {
                    cube(Math.cos(a) * d, Math.sin(a) * d, 0.12 * Math.sin(a * 2), PX * 0.5, j % 2 == 0 ? MINT : TEAL,
                            step((lasts - t) / 4));
                }
            }
        }
    }

    private void glint(double x, double y, double z, double k) {
        double s = PX * 0.42;
        int l = (int) Math.round(3 * k);
        cube(x, y, z, s, WHITE, 1);
        for (int i = 1; i <= l; i++) {
            for (int d = 0; d < 4; d++) {
                cube(x + (d == 0 ? i : d == 1 ? -i : 0) * s, y + (d == 2 ? i : d == 3 ? -i : 0) * s, z, s, i == l ? TEAL : MINT,
                        step(1.05 - 0.25 * i));
            }
        }
    }

    private static final double[] X = {1, 0, 0};
    private static final double[] Y = {0, 1, 0};
    private static final double[] Z = {0, 0, 1};
    private static final int[][] AT = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int POINTS = 240;
    private static final double[][][] WAYS = new double[LEAVING.length + COMING.length][][];
    private static final double[] LONG = new double[WAYS.length];

    static {
        for (int i = 0; i < WAYS.length; i++) {
            double[][] p = i < LEAVING.length ? LEAVING[i] : COMING[i - LEAVING.length];
            int fine = 1200;
            double[][] all = new double[fine + 1][3];
            double[] far = new double[fine + 1];
            for (int k = 0; k <= fine; k++) {
                double x = (double) k / fine * (p.length - 1);
                int a = Math.min(p.length - 2, (int) x);
                double t = x - a;
                double[] o = p[Math.max(0, a - 1)];
                double[] q = p[a];
                double[] r = p[a + 1];
                double[] s = p[Math.min(p.length - 1, a + 2)];
                for (int c = 0; c < 3; c++) {
                    all[k][c] = 0.5 * (2 * q[c] + (r[c] - o[c]) * t + (2 * o[c] - 5 * q[c] + 4 * r[c] - s[c]) * t * t
                            + (3 * q[c] - o[c] - 3 * r[c] + s[c]) * t * t * t);
                }
                if (k > 0) far[k] = far[k - 1] + length(sub(all[k], all[k - 1]));
            }
            WAYS[i] = new double[POINTS + 1][];
            LONG[i] = far[fine];
            for (int k = 0, a = 0; k <= POINTS; k++) {
                double d = far[fine] * k / POINTS;
                while (a < fine - 1 && far[a + 1] < d) {
                    a++;
                }
                WAYS[i][k] = mix(all[a], all[a + 1], clamp((d - far[a]) / Math.max(1e-9, far[a + 1] - far[a])));
            }
        }
    }

    private void ribbons(int way, double head, double tail, double wide, double p, int seed, double bright, double apart) {
        aside = 0;
        ribbon(way, head, tail, wide, p, seed, bright);
        if (wide > 1) {
            for (int i = 0; i < 2; i++) {
                aside = i == 0 ? apart : -apart * 0.8;
                double less = 0.05 + 0.05 * i;
                ribbon(way, head - less, tail + less * 0.4, 1, p, seed + 40 + 20 * i, bright * 0.75);
            }
        }
        aside = 0;
    }

    private double aside;

    private double[] on(int way, double s) {
        double x = clamp(s) * POINTS;
        int i = Math.min(POINTS - 1, (int) x);
        double[] at = mix(WAYS[way][i], WAYS[way][i + 1], x - i);
        double off = aside * Math.sin(Math.PI * clamp(s)) * (1 + 0.5 * Math.sin(s * 9));
        return off == 0 ? at : new double[]{at[0] + off * 0.6, at[1] + off, at[2] - off * 0.5};
    }

    private void ribbon(int way, double head, double tail, double wide, double p, int seed, double bright) {
        if (head <= tail) return;
        double piece = 2 * p / LONG[way];
        double[] was = null;
        double[] side = null;
        double[] out = null;
        double[] wasEye = null;
        double[] sideEye = null;
        for (int k = (int) Math.ceil(tail / piece); k <= head / piece; k++) {
            double s = k * piece;
            double u = (s - tail) / (head - tail);
            double[] at = on(way, s);
            double[] go = unit(sub(on(way, s + piece), on(way, s - piece)));
            double[] bend = sub(add(on(way, s + 0.06), on(way, s - 0.06)), scale(at, 2));
            double[] x = unit(cross(go, add(new double[]{0, 0.33, 0.94}, scale(bend, -4))));
            double[] y = cross(x, go);
            double shape = Math.min(1, Math.pow(Math.max(0, u), 0.8) * 1.5) * Math.min(1, (1 - u) * 3.2 + 0.1);
            int w = (int) Math.round(wide * shape);
            double lit = bright * (0.45 + 0.65 * u);
            double[] seen = world(at[0], at[1], at[2]);
            double[] going = {rx * go[0] + nx * go[2], go[1], rz * go[0] + nz * go[2]};
            double[] eyeSide = unit(cross(going, seen));
            if (wasEye != null) {
                for (int c = 0; c < 2; c++) {
                    double reach = (Math.max(1, w) / 2.0 + (c == 0 ? 1.1 : 2.6) * Math.min(1, 0.3 + wide / 7)) * p * unit;
                    strip(wasEye, seen, sideEye, eyeSide, reach, argb(c == 0 ? PINK : DEEP, step(lit * (c == 0 ? 0.8 : 0.5)) * 0.8));
                }
            }
            if (was != null) {
                for (int c = 0; c < Math.max(1, w); c++) {
                    double from = (c - Math.max(1, w) / 2.0) * p;
                    double edge = w <= 2 ? 0 : Math.abs(c + 0.5 - w / 2.0) / (w / 2.0);
                    if (edge > 0.3 && hash(seed * 97L + c + 13L * (k / (3 + c % 3)), 41) > 0.1 + 0.95 * u) continue;
                    double here = lit + (hash(seed * 31L + k / 4, 43) - 0.5) * 0.4;
                    int colour = here > (edge > 0.6 ? 0.75 : 0.5) ? WHITE : here > 0.3 ? PALE : ROSE;
                    band(was, at, side, x, out, y, from, from + p, p, argb(colour, step(0.35 + here)),
                            argb(colour == WHITE ? PALE : colour == PALE ? ROSE : PINK, step(0.35 + here)), c == 0, c == w - 1);
                }
            }
            was = at;
            side = x;
            out = y;
            wasEye = seen;
            sideEye = eyeSide;
        }
    }

    private void strip(double[] a, double[] b, double[] sideA, double[] sideB, double reach, int colour) {
        double[][] p = {add(a, scale(sideA, -reach)), add(a, scale(sideA, reach)), add(b, scale(sideB, reach)),
                add(b, scale(sideB, -reach))};
        for (double[] q : p) {
            batches[GLOW].corner(q[0], q[1], q[2], TEXEL, TEXEL, colour);
        }
    }

    private void band(double[] a, double[] b, double[] ax, double[] bx, double[] ay, double[] by, double from, double to, double thick,
            int colour, int edge, boolean left, boolean right) {
        double[][] p = new double[8][];
        for (int i = 0; i < 8; i++) {
            double[] at = i < 4 ? a : b;
            double[] x = i < 4 ? ax : bx;
            double[] y = i < 4 ? ay : by;
            p[i] = add(at, add(scale(x, i % 2 == 0 ? from : to), scale(y, (i % 4 < 2 ? -0.5 : 0.5) * thick)));
        }
        face(p[2], p[3], p[7], p[6], ay, colour);
        face(p[1], p[0], p[4], p[5], scale(ay, -1), colour);
        if (left) face(p[0], p[2], p[6], p[4], scale(ax, -1), edge);
        if (right) face(p[3], p[1], p[5], p[7], ax, edge);
    }

    private static final double[] BANDS = {0, 0.4, 0.8, 0.91, 1};
    private static final int ROUND = 56;

    private void ball(double x, double y, double z, double r, double left, int edge, int rim) {
        if (left <= 0) return;
        double[] at = world(x, y, z);
        double[] e = {-(at[0] * rx + at[2] * rz), -at[1], -(at[0] * nx + at[2] * nz)};
        double far = length(e) / unit / r;
        if (far < 1.02) return;
        double[] to = unit(e);
        double[] side = unit(Math.abs(to[1]) > 0.95 ? cross(to, X) : cross(to, Y));
        double[] up = cross(side, to);
        double lip = Math.sqrt(1 - 1 / (far * far));
        for (int b = 0; b + 1 < BANDS.length; b++) {
            int colour = argb(b < 2 ? WHITE : b == 2 ? edge : rim, left);
            for (int k = 0; k < ROUND; k++) {
                double[][] q = new double[4][];
                for (int c = 0; c < 4; c++) {
                    double out = lip * BANDS[c == 0 || c == 3 ? b : b + 1];
                    double a = 2 * Math.PI * (c < 2 ? k : k + 1) / ROUND;
                    double near = Math.sqrt(1 - out * out);
                    double[] o = add(scale(to, near), add(scale(side, Math.cos(a) * out), scale(up, Math.sin(a) * out)));
                    q[c] = world(x + o[0] * r, y + o[1] * r, z + o[2] * r);
                }
                put(q, colour);
            }
        }
    }

    private static final double[] LEVELS = {1, 0.82, 0.6, 0.38, 0.2, 0.08, 0};

    private void halo(double x, double y, double z, double r, int rgb, double light, double f, double breath) {
        double[] at = world(x, y, z);
        double[] look = unit(at);
        double[] right = unit(new double[]{-look[2], 0, look[0]});
        double[] up = cross(right, look);
        double wide = r * unit * (1 + 0.25 * breath * Math.sin(f * 0.55));
        int n = LEVELS.length - 1;
        for (int b = 0; b < n; b++) {
            for (int k = 0; k < ROUND; k++) {
                for (int c = 0; c < 4; c++) {
                    boolean in = c == 0 || c == 3;
                    double out = wide * (in ? b : b + 1) / n;
                    double a = 2 * Math.PI * (c < 2 ? k : k + 1) / ROUND;
                    double[] o = add(at, add(scale(right, Math.cos(a) * out), scale(up, Math.sin(a) * out)));
                    batches[GLOW].corner(o[0], o[1], o[2], TEXEL, TEXEL, argb(rgb, light * LEVELS[in ? b : b + 1]));
                }
            }
        }
    }

    private void disc(Batch to, double r, int edge) {
        double out = Math.max(1, Math.round(r / PX)) + 0.2;
        int n = (int) out;
        sheet(to, 0, 0, 0, PX, n, n, (i, j) -> {
            double d = Math.hypot(i, j);
            return d > out ? 0 : argb(n > 1 && d > out - 1 ? edge : WHITE, 1);
        });
    }

    private void shine(double r, int rgb, double light, double f, double breath) {
        double out = Math.max(1, Math.round(r / PX * (1 + 0.25 * breath * Math.sin(f * 0.55)))) + 0.2;
        int n = (int) out;
        sheet(batches[GLOW], 0, 0, 0, PX, n, n, (i, j) -> {
            double d = Math.hypot(i, j) / out;
            return d > 1 ? 0 : argb(rgb, light * LEVELS[Math.min(LEVELS.length - 2, (int) (d * (LEVELS.length - 1)))]);
        });
    }

    private void puff(double x, double y, double z, double r, int seed, int rgb, int dark, double thick, double t) {
        if (thick <= 0.02) return;
        int n = 11;
        int m = 6;
        double[] cx = new double[m];
        double[] cy = new double[m];
        double[] w = new double[m];
        for (int c = 0; c < m; c++) {
            double a = c * 1.05 + 0.6 * hash(seed, 100 + c);
            double d = c == 0 ? 0 : 0.42 + 0.2 * hash(seed, 110 + c);
            double turn = 0.05 * Math.sin(t * 0.05 + c * 2.1 + seed);
            cx[c] = (Math.cos(a) * d * 1.35 + turn) * n;
            cy[c] = (Math.sin(a) * d * 0.72 + turn) * n;
            w[c] = (c == 0 ? 0.62 : 0.3 + 0.2 * hash(seed, 120 + c)) * n;
        }
        sheet(batches[SMOKE], x, y, z, r / n, n + 4, n, (i, j) -> {
            double best = 0;
            for (int c = 0; c < m; c++) {
                best = Math.max(best, 1 - Math.hypot(i - cx[c], j - cy[c]) / w[c]);
            }
            return best <= 0 ? 0
                    : argb(j + 3 * hash(seed + Math.floorDiv(i, 3), 130) > 0.2 * n ? rgb : dark,
                            thick * (best < 0.28 ? 0.35 : best < 0.55 ? 0.7 : 1));
        });
    }

    private interface Picture {
        int at(int i, int j);
    }

    private void sheet(Batch to, double x, double y, double z, double s, int across, int high, Picture picture) {
        double[] at = world(x, y, z);
        double[] look = unit(at);
        double[] right = unit(new double[]{-look[2], 0, look[0]});
        double[] up = cross(right, look);
        double q = s * unit;
        for (int j = -high; j <= high; j++) {
            for (int i = -across, start = i, last = 0; i <= across + 1; i++) {
                int c = i > across ? 0 : picture.at(i, j);
                if (c == last) continue;
                if (last != 0) {
                    double[][] p = new double[4][];
                    for (int k = 0; k < 4; k++) {
                        p[k] = add(at,
                                add(scale(right, ((k == 0 || k == 3 ? start : i) - 0.5) * q), scale(up, (j + (k < 2 ? -0.5 : 0.5)) * q)));
                    }
                    if (to == null) {
                        put(p, last);
                    } else {
                        for (double[] v : p) {
                            to.corner(v[0], v[1], v[2], TEXEL, TEXEL, last);
                        }
                    }
                }
                start = i;
                last = c;
            }
        }
    }

    private void beam(double x, double y, double z, double from, double to, double thick, int rgb, double alpha, double floor) {
        double[] go = unit(new double[]{x, y, z});
        if (go[1] * to < floor) to = floor / go[1];
        if (to > from) bar(scale(go, (from + to) / 2), go, to - from, thick, rgb, alpha);
    }

    private void streak(double x, double y, double z, double gx, double gy, double gz, double l, double thick, int rgb, double alpha) {
        bar(new double[]{x, y, z}, unit(new double[]{gx, gy, gz}), l, thick, rgb, alpha);
    }

    private void bar(double[] at, double[] go, double l, double thick, int rgb, double alpha) {
        double[] side = unit(cross(go, Math.abs(go[1]) > 0.9 ? Z : Y));
        double[] up = cross(side, go);
        box(at, side, go, up, thick, l, thick, argb(rgb, alpha), argb(shade(rgb, 0.88), alpha), argb(rgb, alpha), 63);
    }

    private void cube(double x, double y, double z, double s, int rgb, double alpha) {
        box(new double[]{x, y, z}, X, Y, Z, s, s, s, argb(rgb, alpha), argb(shade(rgb, 0.85), alpha), argb(rgb, alpha), 63);
    }

    private void box(double[] at, double[] a, double[] b, double[] c, double w, double h, double d, int front, int side, int end,
            int faces) {
        double[] e = scale(a, w / 2);
        double[] g = scale(b, h / 2);
        double[] i = scale(c, d / 2);
        for (int k = 0; k < 6; k++) {
            if ((faces >> k & 1) == 0) continue;
            double[] o = k < 2 ? e : k < 4 ? g : i;
            double[] p = k < 2 ? g : k < 4 ? i : e;
            double[] q = k < 2 ? i : k < 4 ? e : g;
            double[] out = k % 2 == 0 ? o : scale(o, -1);
            double[] m = add(at, out);
            face(sub(sub(m, p), q), sub(add(m, p), q), add(add(m, p), q), add(sub(m, p), q), out, k < 2 ? side : k < 4 ? end : front);
        }
    }

    private void begin(double[] eye) {
        this.eye = eye;
        many = 0;
        for (Batch b : batches) {
            b.n = 0;
        }
    }

    private void from(double x, double y, double z, double fx, double fz, double unit) {
        ox = x;
        oy = y;
        oz = z;
        nx = fx;
        nz = fz;
        rx = fz;
        rz = -fx;
        this.unit = unit;
    }

    private double[] world(double x, double y, double z) {
        return new double[]{ox + (rx * x + nx * z) * unit - eye[0], oy + y * unit - eye[1], oz + (rz * x + nz * z) * unit - eye[2]};
    }

    private void face(double[] a, double[] b, double[] c, double[] d, double[] out, int colour) {
        if (colour >>> 24 == 0) return;
        double[][] p = {world(a[0], a[1], a[2]), world(b[0], b[1], b[2]), world(c[0], c[1], c[2]), world(d[0], d[1], d[2])};
        if ((rx * out[0] + nx * out[2]) * p[0][0] + out[1] * p[0][1] + (rz * out[0] + nz * out[2]) * p[0][2] < 0) put(p, colour);
    }

    private void put(double[][] p, int colour) {
        if (many == colours.length) {
            quads = Arrays.copyOf(quads, quads.length * 2);
            colours = Arrays.copyOf(colours, many * 2);
            away = Arrays.copyOf(away, many * 2);
        }
        double far = 0;
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 3; k++) {
                quads[many * 12 + i * 3 + k] = (float) p[i][k];
            }
            far += length(p[i]);
        }
        away[many] = (float) far;
        colours[many++] = colour;
    }

    private void sort() {
        if (order.length < many) order = new long[colours.length];
        for (int i = 0; i < many; i++) {
            order[i] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(away[i])) << 32 | i;
        }
        Arrays.sort(order, 0, many);
        for (int i = 0; i < many; i++) {
            int q = (int) order[i];
            for (int k = 0; k < 4; k++) {
                batches[LIGHT].corner(quads[q * 12 + k * 3], quads[q * 12 + k * 3 + 1], quads[q * 12 + k * 3 + 2], TEXEL, TEXEL,
                        colours[q]);
            }
        }
    }

    private static double step(double a) {
        return Math.round(clamp(a) * 4) / 4.0;
    }

    private static boolean blink(long id, double f) {
        return hash(id, 700 + (int) (f / 4)) < 0.22;
    }

    private static int argb(int rgb, double a) {
        return (int) Math.round(clamp(a) * 255) << 24 | rgb;
    }

    private static int shade(int rgb, double k) {
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
    }

    private static double[] mix(double[] a, double[] b, double t) {
        return add(a, scale(sub(b, a), t));
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double length(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    private static double[] unit(double[] a) {
        return scale(a, 1 / Math.max(1e-9, length(a)));
    }
}
