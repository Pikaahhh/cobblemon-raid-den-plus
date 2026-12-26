package dev.raiddenplus.megafight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the entrance draws over the ball of Mega Showdown's Mega Evolution. */
public final class EntranceFx {
    public static final int SPLIT = 0;
    public static final int SHAFT = 1;
    public static final int BATCHES = 2;
    public static final String[] TEXTURES = {"cobblemon:textures/particle/megaevo_lightning.png",
            "cobblemon:textures/particle/generic/lightbeam.png"};
    private static final double ACROSS = 6;
    private static final double ALONG = 128;
    private static final double BEAM = 64;
    private static final double STEP = 7;

    private static final double[][][] SPLITS = {{{0}, {6, 20}, {-12, 36}, {-30, 44}, {-52, 66}}, {{0}, {-12, 36}, {-26, 18}, {-34, -4}},
            {{1}, {6, 20}, {28, 30}, {44, 48}, {66, 58}}, {{1}, {6, 20}, {16, 4}, {12, -14}}, {{1}, {28, 30}, {50, 20}},
            {{2}, {6, 20}, {4, 46}, {14, 72}}, {{2}, {-26, 18}, {-50, 22}, {-76, 10}}, {{2}, {16, 4}, {40, 2}, {70, 14}},
            {{2}, {44, 48}, {22, 60}}};

    public static final class Batch {
        public float[] at = new float[1280];
        public int[] colour = new int[256];
        public int n;

        void corner(double x, double y, double z, double u, double v, int argb) {
            if (n * 5 + 5 > at.length || n >= colour.length) {
                at = Arrays.copyOf(at, at.length * 2);
                colour = Arrays.copyOf(colour, colour.length * 2);
            }
            at[n * 5] = (float) x;
            at[n * 5 + 1] = (float) y;
            at[n * 5 + 2] = (float) z;
            at[n * 5 + 3] = (float) u;
            at[n * 5 + 4] = (float) v;
            colour[n++] = argb;
        }
    }

    private record Split(double[][] at, double[][] across, double[] along, int strain) {
    }

    private static final List<Split> OPENED = new ArrayList<>();

    static {
        for (int i = 0; i < SPLITS.length; i++) {
            double[][] s = SPLITS[i];
            List<double[]> way = new ArrayList<>();
            for (int k = 1; k < s.length; k++) {
                double[] a = s[k];
                way.add(a);
                if (k == s.length - 1) break;
                double dx = s[k + 1][0] - a[0];
                double dy = s[k + 1][1] - a[1];
                double l = Math.hypot(dx, dy);
                int n = Math.max(1, (int) Math.round(l / STEP));
                for (int q = 1; q < n; q++) {
                    double off = (q % 2 == 0 ? 1 : -1) * (1.2 + 3 * EntranceScene.hash(i * 100L + k * 10L + q, 31));
                    double t = (q + 0.5 * (EntranceScene.hash(i * 100L + k * 10L + q, 32) - 0.5)) / n;
                    way.add(new double[]{a[0] + dx * t - dy / l * off, a[1] + dy * t + dx / l * off});
                }
            }
            double[][] at = new double[way.size()][];
            double[][] across = new double[way.size()][];
            double[] along = new double[way.size()];
            for (int k = 0; k < at.length; k++) {
                double x = Math.toRadians(way.get(k)[0]);
                double y = Math.toRadians(way.get(k)[1]);
                at[k] = new double[]{Math.sin(x) * Math.cos(y), Math.sin(y), Math.cos(x) * Math.cos(y)};
                if (k > 0) along[k] = along[k - 1] + length(sub(at[k], at[k - 1]));
            }
            for (int k = 0; k < at.length; k++) {
                across[k] = unit(cross(at[k], sub(at[Math.min(at.length - 1, k + 1)], at[Math.max(0, k - 1)])));
            }
            OPENED.add(new Split(at, across, along, (int) s[0][0]));
        }
    }

    public final Batch[] batches = new Batch[BATCHES];
    private double ex, ey, ez, cx, cy, cz, r;
    private double[] right, out;

    public EntranceFx() {
        for (int i = 0; i < BATCHES; i++) {
            batches[i] = new Batch();
        }
    }

    public void scene(double f, EntranceScene.Cast c, double[] eye) {
        for (Batch b : batches) {
            b.n = 0;
        }
        if (f < EntranceScene.CRACK_1 || f >= EntranceScene.BREAK) return;
        ex = eye[0];
        ey = eye[1];
        ez = eye[2];
        cx = c.x();
        cy = c.y() + EntranceScene.MIDDLE;
        cz = c.z();
        r = EntranceScene.radius(f - 1.5, c);
        double a = Math.toRadians(EntranceScene.ROUND_SHELL);
        double s = Math.sin(a);
        double k = Math.cos(a);
        out = new double[]{c.fx() * k + c.fz() * s, 0, c.fz() * k - c.fx() * s};
        right = new double[]{out[2], 0, -out[0]};
        if (EntranceLayers.on(EntranceLayers.SPLITS)) splits(f);
        if (EntranceLayers.on(EntranceLayers.SHAFTS)) shafts(f);
    }

    private static double step(double a) {
        return Math.ceil(Math.max(0, Math.min(1, a)) * 4 - 1e-6) / 4;
    }

    private static int argb(int rgb, double a) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | rgb;
    }

    private double[] turned(double[] d) {
        return new double[]{right[0] * d[0] + out[0] * d[2], d[1], right[2] * d[0] + out[2] * d[2]};
    }

    private static double left(double f) {
        return 1 - EntranceScene.ease(f, EntranceScene.BURST + 2, EntranceScene.BURST + 6);
    }

    private void splits(double f) {
        int now = EntranceScene.strain(f);
        double since = EntranceScene.since(f);
        double left = step(left(f));
        long tick = (long) (f / 2.5);
        for (int i = 0; i < OPENED.size(); i++) {
            Split s = OPENED.get(i);
            if (s.strain > now || left <= 0) continue;
            double run = s.strain < now ? 1 : Math.min(1, (since + 1) / 5);
            double jump = 1 + 0.8 * Math.exp(-since / 3.5);
            double wide = (0.055 + 0.022 * (now - s.strain)) * jump * (0.85 + 0.3 * EntranceScene.hash(tick, 40 + i));
            double pale = since < 4 ? 1 : 0.75 + 0.25 * Math.round(EntranceScene.hash(tick, 60 + i));
            strip(s, run, wide * 2.6, 0xD040FF, 0.5 * pale * left, tick * 13 + i * 37);
            strip(s, run, wide, 0xFFE8FF, pale * left, tick * 29 + i * 37);
        }
    }

    private void strip(Split s, double run, double wide, int rgb, double a, long from) {
        if (a <= 0) return;
        double most = s.along[s.along.length - 1];
        double reach = most * run;
        double texel = 2 * wide / ACROSS;
        double v0 = from % (long) ALONG / ALONG;
        int colour = argb(rgb, a);
        double[][] was = null;
        double wasV = 0;
        for (int k = 0; k < s.at.length; k++) {
            double[] at = s.at[k];
            double along = s.along[k];
            boolean end = along >= reach;
            if (end && k > 0) {
                double t = (reach - s.along[k - 1]) / Math.max(1e-6, along - s.along[k - 1]);
                double[] b = s.at[k - 1];
                at = unit(new double[]{b[0] + (at[0] - b[0]) * t, b[1] + (at[1] - b[1]) * t, b[2] + (at[2] - b[2]) * t});
                along = reach;
            }
            double w = wide * (k == 0 ? 0.8 : Math.max(0.12, 1 - 0.85 * along / most));
            double v = v0 + along / texel / ALONG;
            double[][] now = {place(at, s.across[k], -w), place(at, s.across[k], w)};
            if (was != null && seen(at)) {
                double a0 = wasV - Math.floor(wasV);
                double a1 = a0 + v - wasV;
                if (a1 > 1) {
                    a0 -= a1 - 1;
                    a1 = 1;
                }
                Batch q = batches[SPLIT];
                q.corner(was[0][0], was[0][1], was[0][2], 0, a0, colour);
                q.corner(was[1][0], was[1][1], was[1][2], 1, a0, colour);
                q.corner(now[1][0], now[1][1], now[1][2], 1, a1, colour);
                q.corner(now[0][0], now[0][1], now[0][2], 0, a1, colour);
            }
            if (end) return;
            was = now;
            wasV = v;
        }
    }

    private double[] place(double[] at, double[] across, double w) {
        double[] p = turned(unit(new double[]{at[0] + across[0] * w, at[1] + across[1] * w, at[2] + across[2] * w}));
        return new double[]{cx + p[0] * r - ex, cy + p[1] * r - ey, cz + p[2] * r - ez};
    }

    private boolean seen(double[] at) {
        double[] p = turned(at);
        return p[1] * r > 0.1 - EntranceScene.MIDDLE
                && p[0] * (cx + p[0] * r - ex) + p[1] * (cy + p[1] * r - ey) + p[2] * (cz + p[2] * r - ez) < 0;
    }

    private void shafts(double f) {
        int now = EntranceScene.strain(f);
        double since = EntranceScene.since(f);
        double left = left(f);
        int many = new int[]{2, 4, 7}[now];
        int made = 0;
        List<Split> open = OPENED.stream().filter(s -> s.strain <= now).toList();
        for (int i = 0; i < 40 && made < many; i++) {
            long id = now * 100L + i;
            Split s = open.get(i % open.size());
            double[] at = s.at[1 + (int) (EntranceScene.hash(id, 72) * (s.at.length - 2))];
            if (at[1] < 0.1) continue;
            double[] way = turned(
                    unit(new double[]{at[0] + 0.5 * (EntranceScene.hash(id, 73) - 0.5), at[1] + 0.35 * EntranceScene.hash(id, 74), at[2]}));
            if (way[0] * out[0] + way[2] * out[2] > 0.8) continue;
            made++;
            double wait = 5 * EntranceScene.hash(id, 70) * (now == 2 ? 2 : 1);
            double life = now == 2 ? 40 : 13 + 9 * EntranceScene.hash(id, 71);
            double t = since - wait;
            if (t < 0 || t > life) continue;
            double[] from = turned(at);
            double[] p = {cx + from[0] * r - ex, cy + from[1] * r - ey, cz + from[2] * r - ez};
            double[] side = cross(way, p);
            double n = Math.max(0.2 * length(p), length(side));
            double wide = r * (0.03 + 0.03 * EntranceScene.hash(id, 76));
            double long2 = 2 * wide * BEAM / ACROSS * (0.3 + 0.7 * EntranceScene.ease(t, 0, 5));
            double w = wide / n;
            double a = step((1 - EntranceScene.ease(t, life * 0.4, life)) * left) * 0.65;
            if (a <= 0) continue;
            int colour = argb(i % 3 == 0 ? 0xFFFFFF : i % 3 == 1 ? 0xFFB0FF : 0xE878FF, a);
            Batch q = batches[SHAFT];
            double[] far2 = {p[0] + way[0] * long2, p[1] + way[1] * long2, p[2] + way[2] * long2};
            double[] b = {side[0] * w, side[1] * w, side[2] * w};
            q.corner(far2[0] - b[0] * 1.5, far2[1] - b[1] * 1.5, far2[2] - b[2] * 1.5, 0, 0, colour);
            q.corner(p[0] - b[0], p[1] - b[1], p[2] - b[2], 0, BEAM / ALONG, colour);
            q.corner(p[0] + b[0], p[1] + b[1], p[2] + b[2], 1, BEAM / ALONG, colour);
            q.corner(far2[0] + b[0] * 1.5, far2[1] + b[1] * 1.5, far2[2] + b[2] * 1.5, 1, 0, colour);
        }
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double length(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static double[] unit(double[] v) {
        double l = Math.max(1e-9, length(v));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }
}
