package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.Motion;
import dev.raiddenplus.megafight.EntranceFx.Batch;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.raiddenplus.megafight.EntranceScene.hash;

/** The light and the shell of a Mega Evolution in a fight, after the quick one Z-A has in its battles. */
public final class MegaEvolveScene {
    public static final int GLOW = 0;
    public static final int LIGHT = 1;
    public static final int BATCHES = 2;
    public static final boolean[] ADDED = {true, false};
    public static final String TEXTURE = DefeatFx.TEXTURES[0];

    public static final int RING = 16;
    public static final int EDGE = 26;
    public static final int WHITEN = 26;
    public static final int HIDE = 27;
    public static final int BURST = 32;
    public static final int WHOLE = 49;
    public static final int END = 81;
    private static final int PULL = 20;
    private static final int LET_GO = 24;
    private static final double PULLED = 1 - 0.7 * Math.pow((LET_GO - PULL) / 7.0, 2);

    private static final double PX = 1 / 16.0;
    private static final double TEXEL = 0.5;
    private static final double NEAR = 1.8;
    private static final double FAINT = 2.6;

    private static final int[] RAMP = {0xFF86C8, 0xC46CF2, 0x7A6CFF, 0x58A8FF, 0x5CE4F4, 0x6CEEA0, 0xB4F068, 0xF4E860};
    private static final int WHITE = 0xFFFFFF;
    private static final int MAGENTA = 0xFF50F0;
    private static final int MINT = 0x9CFFD0;
    private static final int TEAL = 0x48FFC8;
    private static final int[] PIECE = {0xF08CFF, 0xE45CF0, 0x8A2C9C, 0x34083E};
    private static final int[] HOT = {0xFFFFFF, 0xFFD0FF, 0xFF8CF0};
    private static final int[] BITS = {0xF25CD8, 0x54D0F4, 0xF0F460, 0xFFFFFF};

    public record Part(double at, double gone, String name) {
    }

    public static final List<Part> PARTS = List.of(new Part(RING - 1, 29, "sphere1"), new Part(RING - 1, 29, "sphere1"),
            new Part(22, BURST + 1, "sphere2"), new Part(BURST, END + 60, "sparkleburst"), new Part(BURST + 6, END + 60, "icon"));

    public record Mon(double x, double y, double z, double r, double shellY, double shell, int seed) {
    }

    public final Batch[] batches = {new Batch(), new Batch()};

    private float[] quads = new float[12 * 4096];
    private int[] colours = new int[4096];
    private float[] away = new float[4096];
    private long[] order = new long[4096];
    private int many;

    private double ex, ey, ez;
    private double ox, oy, oz, px;
    private double[] right, up, back;

    public void begin(double[] eye) {
        ex = eye[0];
        ey = eye[1];
        ez = eye[2];
        many = 0;
        for (Batch b : batches) {
            b.n = 0;
        }
    }

    public void draw(double f, Mon m) {
        if (f < RING || f >= END) return;
        from(m.x, m.y, m.z, PX * Math.max(1, Math.round(m.r / 1.5)));
        if (f < BURST) {
            charge(f, m);
        } else {
            burst(f - BURST, m);
        }
    }

    public void end() {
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

    public static double light(double f) {
        if (f < WHITEN || f >= WHOLE) return 0;
        if (f < 31) return (f - WHITEN) / 5;
        return Math.pow(1 - (f - 31) / (WHOLE - 31), 1.6);
    }

    public static double edge(double f) {
        return f < RING || f >= 40 ? 0 : f < EDGE ? (f - RING) / (EDGE - RING) : f < 31 ? 1 : 1 - (f - 31) / 9;
    }

    public static double shake(double f) {
        return f < 0 || f >= 71 ? 0 : f < 20 ? 0.005 * (1 + 2 * f / 20) : 0.002 * 10 * (1 - (f - 20) / 51);
    }

    public static double shakes(double f) {
        return f < 20 ? 20 : 10;
    }

    private void charge(double f, Mon m) {
        double t = f - RING;
        double pull = f <= PULL ? 0 : Math.min(1, (f - PULL) / (LET_GO - PULL));
        double r = m.r * (1 - (1 - PULLED) * pull * pull);
        halo(0, 0, 0, r * 1.9, MAGENTA, 0.5 * Math.min(1, t / 5), 0.12 * Math.sin(f * 1.3));
        for (int i = 0; i < 3; i++) {
            wind(t, i, r);
        }
        for (int i = 0; i < 8; i++) {
            ribbon(t - 2 * i, i, m.r, r, m.seed);
        }
    }

    private static final double[][] WINDS = {{18, 20, 250, 0.34, 1.16}, {-38, 140, 210, -0.29, 1.24}, {64, 250, 190, 0.4, 1.32}};

    private void wind(double t, int i, double r) {
        double[] w = WINDS[i];
        double lean = Math.toRadians(w[0]);
        double lies = Math.toRadians(w[1]);
        double go = w[3] * t;
        double arc = Math.toRadians(w[2]) * Math.min(1, 0.25 + t / 6);
        double out = r * w[4];
        double[] axis = {Math.sin(lean) * Math.cos(lies), Math.cos(lean), Math.sin(lean) * Math.sin(lies)};
        double[] a = unit(cross(axis, new double[]{0.3, 0.1, 1}));
        double[] b = cross(axis, a);
        double sign = Math.signum(w[3]);
        strip(s -> {
            double q = sign * (Math.abs(go) + arc * s);
            return add(scale(a, Math.cos(q) * out), scale(b, Math.sin(q) * out));
        }, arc * out, wide(5, r), 0, 1, (s, row) -> {
            double fade = Math.min(1, t / 3) * (0.3 + 0.8 * s);
            return argb(row == 0 && s > 0.45 ? WHITE : ramp(0.35 + 0.65 * s + 0.12 * i),
                    step(fade * (row == 0 ? 1 : row == 1 ? 0.8 : 0.5)));
        }, i * 31);
    }

    private void ribbon(double t, int i, double whole, double r, int seed) {
        double lasts = 13;
        if (t < 0 || t >= lasts) return;
        long id = seed * 40L + i;
        double y = 2 * ((i * 0.618 + hash(id, 1) * 0.2) % 1) - 1;
        double q = i * 2.4 + 2 * hash(id, 2);
        double c = Math.sqrt(1 - y * y);
        double[] axis = {c * Math.cos(q), y, c * Math.sin(q)};
        double[] a = unit(cross(axis, Math.abs(axis[1]) > 0.8 ? new double[]{1, 0, 0} : new double[]{0, 1, 0}));
        double[] b = cross(axis, a);
        double round = Math.toRadians(150 + 80 * hash(id, 3));
        double start = 6.28 * hash(id, 4);
        double k = t / lasts;
        double head = Math.min(1, 0.2 + 1.25 * k);
        double tail = Math.max(0, 1.5 * k - 0.5);
        double lift = 0.35 * whole * (hash(id, 5) - 0.5);
        strip(s -> {
            double out = whole * (1.7 - 0.6 * Math.pow(s, 0.7)) * (0.35 + 0.65 * r / whole + 0.35 * (1 - s) * (1 - r / whole));
            double p = start + round * s;
            return add(add(scale(a, Math.cos(p) * out), scale(b, Math.sin(p) * out)), scale(axis, lift * (1 - s)));
        }, round * whole * 1.4, wide(3, whole), tail, head, (s, row) -> {
            double u = (s - tail) / Math.max(1e-6, head - tail);
            return argb(row == 0 && u > 0.55 ? WHITE : ramp(0.12 * i + 0.9 * u), step(Math.min(1, 2.2 * u) * Math.min(1, (lasts - t) / 4)));
        }, (int) (id * 7));
    }

    private void burst(double g, Mon m) {
        double r = m.r;
        halo(0, 0, 0, r * 2.9, g < 10 ? TEAL : mix(TEAL, 0xE85CFF, Math.min(1, (g - 10) / 22)),
                Math.pow(Math.max(0, 1 - g / 46), 1.5) * 0.7, 0);
        double size = px;
        from(m.x, m.shellY, m.z, PX * Math.max(1, Math.round(m.shell / 1.5)));
        flash(g, m.shell);
        thrown(g, m.shell, m.seed);
        from(m.x, m.y, m.z, size);
        for (int i = 0; i < 9; i++) {
            spike(g, i, r, m.seed);
        }
        for (int i = 0; i < 4; i++) {
            spiral(g, i, r);
        }
        crumbs(g, r, m.seed);
        glitter(g, r, m.seed);
    }

    private void flash(double g, double r) {
        if (g < 4.5) {
            Ball b = Ball.of(r, px);
            double out = r * Motion.curve(g, 0, 1.12, 1, 1.18, 3, 1.28, 4.5, 1.34);
            double a = g < 1 ? 1 : g < 2 ? 0.75 : g < 3.2 ? 0.5 : 0.25;
            for (int i = 0; i < b.n; i++) {
                b.put(this, i, out, g > 1 && swirl(b.at[i * 3], b.at[i * 3 + 1], b.at[i * 3 + 2], 3) < 0.12 * g ? MINT : WHITE, a);
            }
        } else if (g < 8.5) {
            Ball b = Ball.of(r, px);
            double out = r * Motion.curve(g, 4, 1.32, 8.5, 1.42);
            double k = (g - 4) / 4.5;
            for (int i = 0; i < b.n; i++) {
                double s = swirl(b.at[i * 3], b.at[i * 3 + 1], b.at[i * 3 + 2], g * 0.05 + 3);
                if (s > 0.42 + 0.55 * k) {
                    b.put(this, i, out, s < 0.45 + 0.55 * k ? WHITE : mix(MINT, 0x50E8E0, k), s < 0.45 + 0.55 * k ? 0.5 : 0.25);
                }
            }
        }
    }

    private void thrown(double g, double r, int seed) {
        double lasts = 21;
        if (g >= lasts) return;
        Ball b = Ball.of(r, px);
        double out = r * (1 + 1.1 * (1 - Math.exp(-(g + 0.5) / 6.5)));
        double size = Motion.curve(g, 0, 1, 1.5, 0.5, 6, 0.3, 14, 0.16, 21, 0);
        double[][] turn = new double[Ball.PLATES][];
        double[] lit = unit(add(add(scale(right, 0.4), scale(up, 0.6)), scale(back, 0.7)));
        for (int k = 0; k < Ball.PLATES; k++) {
            double[] c = Ball.SEEDS[k];
            double[] axis = unit(cross(c, new double[]{hash(k, 11) - 0.5, hash(k, 12) + 0.2, hash(k, 13) - 0.5}));
            turn[k] = turned(axis, (0.09 + 0.12 * hash(k, 14)) * g * (k % 2 == 0 ? 1 : -1));
        }
        double[] q = new double[12];
        double[] v = new double[3];
        for (int i = 0; i < b.n; i++) {
            int k = b.plate[i];
            if (b.gap[i] < 0.012 + 0.006 * g * b.own[i]) continue;
            double[] c = Ball.SEEDS[k];
            double[] w = turn[k];
            double at = Math.max(0, c[0] * back[0] + c[1] * back[1] + c[2] * back[2]);
            double small = size * (1 - 0.65 * at * Math.min(1, g / 4));
            double far = out * (0.8 + 0.4 * hash(k, 15 + seed % 7)) * (1 - 0.2 * at);
            for (int n = 0; n < 4; n++) {
                for (int a = 0; a < 3; a++) {
                    v[a] = (b.corner[i * 12 + n * 3 + a] - c[a]) * small * r;
                }
                for (int a = 0; a < 3; a++) {
                    q[n * 3 + a] = c[a] * far + w[a * 3] * v[0] + w[a * 3 + 1] * v[1] + w[a * 3 + 2] * v[2];
                }
            }
            double nx = w[0] * b.at[i * 3] + w[1] * b.at[i * 3 + 1] + w[2] * b.at[i * 3 + 2];
            double ny = w[3] * b.at[i * 3] + w[4] * b.at[i * 3 + 1] + w[5] * b.at[i * 3 + 2];
            double nz = w[6] * b.at[i * 3] + w[7] * b.at[i * 3 + 1] + w[8] * b.at[i * 3 + 2];
            boolean inside = nx * (ox + q[0]) + ny * (oy + q[1]) + nz * (oz + q[2]) > 0;
            double l = nx * lit[0] + ny * lit[1] + nz * lit[2];
            int colour = PIECE[inside ? l < -0.5 ? 2 : 3 : l > 0.7 ? 0 : l > 0.3 ? 1 : 2];
            double hot = 0.09 - 0.007 * g;
            if (b.gap[i] < hot) colour = HOT[b.gap[i] < hot * 0.4 ? g < 4 ? 0 : 1 : g < 4 ? 1 : 2];
            put(q, colour, 1);
        }
    }

    private void spike(double g, int i, double r, int seed) {
        double t = g - (i % 3) * 2.2;
        double lasts = 8;
        if (t < 0 || t >= lasts) return;
        double q = 2 * Math.PI * (i + 0.6 * hash(i, 21 + seed % 5)) / 9;
        double z = 0.5 * (hash(i, 22) - 0.5);
        double k = t / lasts;
        double[] go = unit(add(add(scale(right, Math.cos(q)), scale(up, Math.sin(q))), scale(back, z)));
        double from = r * (0.9 + 0.9 * k);
        double l = r * (0.7 + 0.9 * hash(i, 23)) * Math.sin(Math.PI * Math.min(1, 0.3 + 0.8 * k));
        arm(go, from, l * 1.15, 3, 0.4, i % 3 == 0 ? 0xF4F060 : i % 3 == 1 ? 0x70F488 : 0x5C94FF, step(1.1 - k));
    }

    private static final double[][] SPIRALS = {{-1, 0, 1, 0}, {1, 0, 0.86, 2.2}, {-1, 7.5, 0.78, 3.9}, {1, 9, 1.08, 5.1}};

    private void spiral(double g, int i, double r) {
        double[] w = SPIRALS[i];
        double t = g - w[1];
        double lasts = w[0] < 0 ? 37 : 29;
        if (t < 0 || t >= lasts) return;
        double k = t / lasts;
        double grown = Motion.curve(k, 0, 0.1, 0.11, 0.65, 0.19, 0.78, 0.45, 0.9, 1, 1) * w[2] * 0.9;
        double high = 2.7 * r * grown;
        double wide = 0.98 * r * grown;
        double go = w[0] * (0.17 * t) + w[3];
        double turns = 1.35 * 2 * Math.PI * w[0];
        double tail = Math.max(0, (k - 0.45) / 0.55);
        double rise = r * 0.25 * k;
        double shown = Math.min(1, 0.35 + t / 5);
        strip(s -> {
            double q = go + turns * s;
            double out = wide * (0.72 + 0.28 * Math.sin(Math.PI * s));
            return new double[]{Math.cos(q) * out, (s - 0.5) * high + rise, Math.sin(q) * out};
        }, Math.hypot(turns * wide, high), wide(5, r), tail, shown, (s, row) -> {
            double lit = Math.min(1, (lasts - t) / 9) * (row < 2 ? 1 : row < 4 ? 0.85 : 0.6) * (g > 6 && g < 20 ? 0.6 : 1);
            return argb(row == 0 || t < 3 ? WHITE : ramp(1 - s), step(lit));
        }, 400 + i * 17);
    }

    private void crumbs(double g, double r, int seed) {
        for (int i = 0; i < 40; i++) {
            long id = seed * 50L + i;
            double lasts = 14 + 12 * hash(id, 31);
            if (g >= lasts) continue;
            double[] go = way(hash(id, 32), hash(id, 33));
            double far = r * (0.75 + (1.2 + 2.2 * hash(id, 34)) * (1 - Math.exp(-(g + 0.5) / 6)));
            double s = px * (hash(id, 35) < 0.35 ? 2 : 1) * (g > lasts * 0.6 ? 0.6 : 1);
            double q = g * (0.2 + 0.3 * hash(id, 36));
            double[] a = unit(cross(go, new double[]{0.2, 1, 0.3}));
            double[] b = cross(go, a);
            double[] x = add(scale(a, Math.cos(q)), scale(go, Math.sin(q)));
            card(scale(go, far), x, b, s, s * (i % 3 == 0 ? 2 : 1), i % 5 == 0 && g < 9 ? HOT[1] : PIECE[i % 4], 1);
        }
    }

    private void glitter(double g, double r, int seed) {
        for (int i = 0; i < 64; i++) {
            long id = 9000 + seed * 70L + i;
            double t = g - 9 * hash(id, 41);
            double lasts = 16 + 18 * hash(id, 42);
            if (t < 0 || t >= lasts || t > 4 && hash(id, 700 + (int) (g / 3)) < 0.25) continue;
            double[] at = scale(way(hash(id, 43), hash(id, 44)), r * (0.8 + (1 + 1.5 * hash(id, 45)) * (1 - Math.exp(-t / 8))));
            double s = px * (i % 6 == 0 ? 2 : 1);
            card(at, right, up, s, s, BITS[i % BITS.length], step((lasts - t) / 7));
            if (i % 6 == 0) {
                for (int d = 0; d < 4; d++) {
                    card(add(at,
                            add(scale(right, d == 0 ? 1.5 * px : d == 1 ? -1.5 * px : 0),
                                    scale(up, d == 2 ? 1.5 * px : d == 3 ? -1.5 * px : 0))),
                            right, up, px, px, BITS[i / 6 % 3], step((lasts - t) / 9));
                }
            }
        }
    }

    public void ring(double f, double x, double y, double z, double[] to, int seed) {
        double t = f - RING;
        if (t < 0 || t >= 40) return;
        from(x, y, z, PX);
        halo(0, 0, 0, Motion.curve(t, 0, 0.5, 3, 1.5, 20, 1.1, 34, 0.6), t < 6 ? 0xC8E0FF : 0xE070FF,
                0.75 * Math.pow(Math.max(0, 1 - t / 34), 1.3), 0.1 * Math.sin(t * 1.7));
        double[] d = unit(to);
        double[] a = unit(cross(d, new double[]{0, 1, 0.001}));
        double[] b = cross(a, d);
        hoop(t / 9, a, b, 0.3, 0.8, 3, 0, t);
        hoop(t / 12, a, b, 0.25, 1.35, 2, 0.4, t);
        hoop((t - 2) / 14, a, b, 0.2, 1.0, 1, 0.7, t);
        double roll = 0.35 + 0.02 * t;
        double size = Motion.curve(t, 0, 0.45, 3, 0.85, 6, 0.8, 17, 0);
        for (int i = 0; i < 4; i++) {
            double q = roll + Math.PI / 4 + i * Math.PI / 2;
            arm(add(scale(right, Math.cos(q)), scale(up, Math.sin(q))), 0, size * (i % 2 == 0 ? 1.25 : 0.95), 7, 0, ramp(0.05 + 0.22 * i),
                    step(1.3 - t / 17));
        }
        for (int i = 0; i < 4; i++) {
            double q = Math.toRadians(i < 2 ? 21 : 118) + 0.008 * t + i % 2 * Math.PI;
            double l = Motion.curve(t, 0, 0.3, 3, 1.6, 7, 1.4, 18, 0);
            arm(add(scale(right, Math.cos(q)), scale(up, Math.sin(q))), 0, l * (i < 2 ? 1 : 0.7), t < 7 ? 3 : 1, 0,
                    i % 2 == 0 ? 0xFFB0F0 : 0xA8E4FF, step(1.25 - t / 18));
        }
        if (t < 5) card(new double[3], right, up, 5 * PX, 5 * PX, WHITE, 1);
        for (int i = 0; i < 4; i++) {
            double s0 = t - 2.5 * i;
            double lasts = 15;
            if (s0 < 0 || s0 >= lasts) continue;
            long id = seed * 60L + i + 500;
            double[] axis = way(hash(id, 1), hash(id, 2));
            double[] p = unit(cross(axis, new double[]{0.3, 0.2, 1}));
            double[] q = cross(axis, p);
            double k = s0 / lasts;
            double tail = Math.max(0, 1.4 * k - 0.4);
            double head = Math.min(1, 0.35 + 1.1 * k);
            double start = 6.28 * hash(id, 3);
            int n = i;
            strip(s -> {
                double w = start + 3.4 * s;
                double out = 0.25 + 0.55 * s;
                return add(scale(p, Math.cos(w) * out), scale(q, Math.sin(w) * out));
            }, 1.9, 3, tail, head, (s, row) -> argb(row == 0 ? WHITE : ramp(s + 0.25 * n), step((lasts - s0) / 6)), (int) id);
        }
        for (int i = 0; i < 46; i++) {
            long id = seed * 80L + i + 7000;
            double s0 = t - 14 * hash(id, 1);
            double lasts = 9 + 12 * hash(id, 2);
            if (s0 < 0 || s0 >= lasts || s0 > 3 && hash(id, 800 + (int) (t / 2)) < 0.3) continue;
            double[] at = scale(way(hash(id, 3), hash(id, 4)), 0.15 + (0.5 + 1.1 * hash(id, 5)) * (1 - Math.exp(-s0 / 6)));
            card(at, right, up, px, px, i % 4 == 0 ? WHITE : i % 4 == 1 ? 0xCC58FF : i % 4 == 2 ? 0x74F47C : 0xFF6490,
                    step((lasts - s0) / 5));
        }
    }

    private void hoop(double k, double[] a, double[] b, double from, double to, int wide, double shade, double t) {
        if (k < 0 || k >= 1) return;
        double r = from + (to - from) * (1 - Math.pow(1 - k, 2.2));
        double w = Math.max(1, Math.round(wide * (1 - 0.6 * k))) * px;
        int n = Math.max(24, (int) Math.round(2 * Math.PI * r / px / 2));
        double[] q = new double[12];
        for (int i = 0; i < n; i++) {
            if (hash(i / 3, 61 + wide) < (k - 0.35) * 1.5) continue;
            for (int c = 0; c < 4; c++) {
                double p = 2 * Math.PI * (c < 2 ? i : i + 1) / n;
                double out = c == 0 || c == 3 ? r - w / 2 : r + w / 2;
                for (int e = 0; e < 3; e++) {
                    q[c * 3 + e] = (a[e] * Math.cos(p) + b[e] * Math.sin(p)) * out;
                }
            }
            put(q, k < 0.25 && wide > 2 ? WHITE : ramp((double) i / n * 2 + shade + t * 0.02), step(1.2 - k));
        }
    }

    private static final class Ball {
        static final int PLATES = 15;
        static final double[][] SEEDS = new double[PLATES][];
        private static final Map<Integer, Ball> MADE = new HashMap<>();

        static {
            for (int i = 0; i < PLATES; i++) {
                double y = 1 - 2 * (i + 0.5) / PLATES;
                double q = i * 2.39996 + 0.5 * hash(i, 5);
                double c = Math.sqrt(1 - y * y);
                SEEDS[i] = unit(new double[]{c * Math.cos(q) + 0.3 * (hash(i, 6) - 0.5), y + 0.3 * (hash(i, 7) - 0.5),
                        c * Math.sin(q) + 0.3 * (hash(i, 8) - 0.5)});
            }
        }

        final int side, n;
        final float[] at, corner, gap, own;
        final byte[] plate;

        static Ball of(double r, double px) {
            int side = Math.max(12, Math.min(44, 4 * (int) Math.round(Math.PI / 8 * r / px)));
            return MADE.computeIfAbsent(side, Ball::new);
        }

        Ball(int side) {
            this.side = side;
            n = 6 * side * side;
            at = new float[n * 3];
            corner = new float[n * 12];
            gap = new float[n];
            own = new float[n];
            plate = new byte[n];
            int i = 0;
            for (int face = 0; face < 6; face++) {
                for (int v = 0; v < side; v++) {
                    for (int u = 0; u < side; u++, i++) {
                        for (int c = 0; c < 4; c++) {
                            set(corner, i * 12 + c * 3, spot(face, u + (c == 1 || c == 2 ? 1 : 0), v + (c >= 2 ? 1 : 0)));
                        }
                        double[] d = spot(face, u + 0.5, v + 0.5);
                        set(at, i * 3, d);
                        double one = -2;
                        double two = -2;
                        double[] e = unit(new double[]{d[0] + 0.05 * Math.sin(9 * d[1] + 4 * d[2]),
                                d[1] + 0.05 * Math.sin(8 * d[2] + 5 * d[0]), d[2] + 0.05 * Math.sin(10 * d[0] + 3 * d[1])});
                        for (int k = 0; k < PLATES; k++) {
                            double q = e[0] * SEEDS[k][0] + e[1] * SEEDS[k][1] + e[2] * SEEDS[k][2];
                            if (q > one) {
                                two = one;
                                one = q;
                                plate[i] = (byte) k;
                            } else if (q > two) {
                                two = q;
                            }
                        }
                        gap[i] = (float) (Math.acos(Math.max(-1, two)) - Math.acos(Math.min(1, one)));
                        own[i] = (float) hash(i, 71);
                    }
                }
            }
        }

        private double[] spot(int face, double u, double v) {
            double a = Math.tan((u / side - 0.5) * Math.PI / 2);
            double b = Math.tan((v / side - 0.5) * Math.PI / 2);
            double s = face % 2 == 0 ? 1 : -1;
            return unit(face < 2 ? new double[]{s, b, a} : face < 4 ? new double[]{a, s, b} : new double[]{a, b, s});
        }

        private static void set(float[] to, int i, double[] v) {
            for (int k = 0; k < 3; k++) {
                to[i + k] = (float) v[k];
            }
        }

        void put(MegaEvolveScene s, int i, double r, int rgb, double a) {
            double x = at[i * 3];
            double y = at[i * 3 + 1];
            double z = at[i * 3 + 2];
            if (a <= 0 || x * (s.ox + x * r) + y * (s.oy + y * r) + z * (s.oz + z * r) >= 0) return;
            double[] q = s.spare;
            for (int k = 0; k < 12; k++) {
                q[k] = corner[i * 12 + k] * r;
            }
            s.put(q, rgb, a);
        }
    }

    private final double[] spare = new double[12];

    private interface Way {
        double[] at(double s);
    }

    private interface Paint {
        int at(double s, int row);
    }

    private int wide(int most, double r) {
        return Math.max(2, Math.min(most, (int) Math.round(most * r / px / 22)));
    }

    private void strip(Way way, double length, int wide, double tail, double head, Paint paint, int seed) {
        int n = Math.max(4, (int) Math.round(length / px / 2));
        double[] was = null;
        double[] wasSide = null;
        double[] q = new double[12];
        for (int i = (int) Math.floor(tail * n); i <= Math.ceil(head * n); i++) {
            double s = clamp((double) i / n);
            double u = clamp((s - tail) / Math.max(1e-6, head - tail));
            double[] at = way.at(s);
            double[] go = sub(way.at(s + 0.01), way.at(s - 0.01));
            double[] side = unit(cross(go, at));
            if (was != null) {
                int w = (int) Math
                        .round(wide * Math.min(1, Math.min(u * 2.2, (1 - u) * 5) + 0.15) + (hash(i / 2 + seed * 13L, 81) - 0.5) * 1.6);
                for (int c = 0; c < w; c++) {
                    double lo = (c - w / 2.0) * px;
                    double hi = lo + px;
                    int row = (int) Math.abs(c + 0.5 - w / 2.0);
                    int colour = paint.at(s, row);
                    for (int e = 0; e < 3; e++) {
                        q[e] = was[e] + wasSide[e] * lo;
                        q[3 + e] = was[e] + wasSide[e] * hi;
                        q[6 + e] = at[e] + side[e] * hi;
                        q[9 + e] = at[e] + side[e] * lo;
                    }
                    put(q, colour & 0xFFFFFF, (colour >>> 24) / 255.0);
                }
            }
            was = at;
            wasSide = side;
        }
    }

    private void arm(double[] go, double from, double l, int wide, double wideAt, int rgb, double a) {
        if (l < px || a <= 0) return;
        double[] side = unit(cross(go, add(new double[]{ox, oy, oz}, scale(go, from))));
        int n = Math.max(1, (int) Math.round(l / px / 2));
        int last = 0;
        double long2 = l / n;
        for (int i = 0, start = 0; i <= n; i++) {
            double u = (i + 0.5) / n;
            double k = u < wideAt ? u / wideAt : (1 - u) / (1 - wideAt);
            int w = i == n ? 0 : 1 + 2 * (int) Math.round((wide - 1) / 2.0 * Math.pow(k, wideAt > 0 ? 0.9 : 2.2));
            if (w == last) continue;
            if (last > 0) {
                double[] at = scale(go, from + (start + i) / 2.0 * long2);
                double high = (i - start) * long2;
                card(at, side, go, Math.max(px, (last - 2) * px), high, last == 1 ? rgb : WHITE, a);
                if (last > 1) {
                    for (int c = -1; c <= 1; c += 2) {
                        card(add(at, scale(side, c * (last - 1) / 2.0 * px)), side, go, px, high, rgb, a);
                    }
                }
            }
            start = i;
            last = w;
        }
    }

    private void card(double[] at, double[] x, double[] y, double w, double h, int rgb, double a) {
        if (w <= 0 || h <= 0) return;
        double[] q = spare;
        for (int k = 0; k < 4; k++) {
            for (int e = 0; e < 3; e++) {
                q[k * 3 + e] = at[e] + x[e] * w * (k == 0 || k == 3 ? -0.5 : 0.5) + y[e] * h * (k < 2 ? -0.5 : 0.5);
            }
        }
        put(q, rgb, a);
    }

    private static final double[] LEVELS = {1, 0.82, 0.6, 0.38, 0.2, 0.08, 0};
    private static final int ROUND = 48;

    private void halo(double x, double y, double z, double r, int rgb, double light, double breath) {
        double cx = ox + x;
        double cy = oy + y;
        double cz = oz + z;
        double off = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double wide = Math.min(r * (1 + breath), off * 0.55);
        if (light <= 0.02 || off < NEAR) return;
        int n = LEVELS.length - 1;
        for (int b = 0; b < n; b++) {
            for (int k = 0; k < ROUND; k++) {
                for (int c = 0; c < 4; c++) {
                    boolean in = c == 0 || c == 3;
                    double out = wide * (in ? b : b + 1) / n;
                    double a = 2 * Math.PI * (c < 2 ? k : k + 1) / ROUND;
                    double p = Math.cos(a) * out;
                    double q = Math.sin(a) * out;
                    batches[GLOW].corner(cx + right[0] * p + up[0] * q, cy + right[1] * p + up[1] * q, cz + right[2] * p + up[2] * q, TEXEL,
                            TEXEL, argb(rgb, light * LEVELS[in ? b : b + 1]));
                }
            }
        }
    }

    private void from(double x, double y, double z, double pixel) {
        ox = x - ex;
        oy = y - ey;
        oz = z - ez;
        px = pixel;
        back = unit(new double[]{-ox, -oy, -oz});
        right = unit(new double[]{back[2], 0, -back[0]});
        up = cross(back, right);
    }

    private void put(double[] p, int rgb, double a) {
        double far = 0;
        if (many == colours.length) {
            quads = Arrays.copyOf(quads, quads.length * 2);
            colours = Arrays.copyOf(colours, many * 2);
            away = Arrays.copyOf(away, many * 2);
        }
        for (int i = 0; i < 4; i++) {
            double x = ox + p[i * 3];
            double y = oy + p[i * 3 + 1];
            double z = oz + p[i * 3 + 2];
            quads[many * 12 + i * 3] = (float) x;
            quads[many * 12 + i * 3 + 1] = (float) y;
            quads[many * 12 + i * 3 + 2] = (float) z;
            far += Math.sqrt(x * x + y * y + z * z);
        }
        double shown = Math.min(1, (far / 4 - NEAR) / FAINT);
        if (shown < 1) a = step(a * shown);
        if (a <= 0) return;
        away[many] = (float) far;
        colours[many++] = argb(rgb, a);
    }

    private static double swirl(double x, double y, double z, double t) {
        double a = Math.sin(3.1 * x + 1.7 * Math.sin(2.9 * y + 1.3 * t) + 1.9 * z);
        double b = Math.sin(3.7 * z - 2.2 * Math.sin(2.3 * x - t) + 2.6 * y + 0.8 * t);
        return 0.5 + 0.5 * Math.sin(1.9 * a + 1.6 * b + 1.2 * y);
    }

    private static int ramp(double k) {
        k -= Math.floor(k);
        return RAMP[Math.min(RAMP.length - 1, (int) (k * RAMP.length))];
    }

    private static double[] way(double a, double b) {
        double y = 2 * a - 1;
        double c = Math.sqrt(1 - y * y);
        double q = 2 * Math.PI * b;
        return new double[]{c * Math.cos(q), y, c * Math.sin(q)};
    }

    private static double[] turned(double[] a, double q) {
        double c = Math.cos(q);
        double s = Math.sin(q);
        double d = 1 - c;
        return new double[]{c + a[0] * a[0] * d, a[0] * a[1] * d - a[2] * s, a[0] * a[2] * d + a[1] * s, a[1] * a[0] * d + a[2] * s,
                c + a[1] * a[1] * d, a[1] * a[2] * d - a[0] * s, a[2] * a[0] * d - a[1] * s, a[2] * a[1] * d + a[0] * s,
                c + a[2] * a[2] * d};
    }

    private static double step(double a) {
        return Math.round(clamp(a) * 4) / 4.0;
    }

    private static int argb(int rgb, double a) {
        return (int) Math.round(clamp(a) * 255) << 24 | rgb;
    }

    private static int mix(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) {
            out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        }
        return out;
    }

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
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

    private static double[] unit(double[] a) {
        return scale(a, 1 / Math.max(1e-9, Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])));
    }
}
