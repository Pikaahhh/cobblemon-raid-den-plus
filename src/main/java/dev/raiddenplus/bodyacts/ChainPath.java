package dev.raiddenplus.bodyacts;

import java.util.ArrayList;
import java.util.List;

/** Where every link of Pecharunt's chains is. */
public final class ChainPath {
    private static final double PITCH = 9;
    private static final double FIRST = 8.5;
    private static final double END = 4.5;
    private static final double HALF = 5;
    private static final double HANGS = 0.54;
    private static final double INSIDE = -4;
    private static final double TILT = 0.42;

    public record Link(double[] at, double[] turn, double size, boolean shackle) {
    }

    private ChainPath() {
    }

    public static List<Link> hanging(float[] row, double all) {
        int n = (row.length - 1) / 3;
        double[][] way = new double[n][];
        for (int i = 0; i < n; i++) {
            way[i] = new double[]{row[3 * i + 1], row[3 * i + 2], row[3 * i + 3]};
        }
        double step = all / (n - 1);
        List<Double> middles = new ArrayList<>();
        for (double s = row[0] - END * HANGS; s > INSIDE; s -= (middles.size() == 1 ? FIRST : PITCH) * HANGS) {
            middles.add(s);
        }
        List<Link> out = new ArrayList<>();
        double[] up = {0, 1, 0};
        for (int k = middles.size() - 1; k >= 0; k--) {
            double s = middles.get(k);
            double[] z = unit(minus(on(way, (s - 2) / step), on(way, (s + 2) / step)));
            up = upright(up, z);
            out.add(new Link(on(way, s / step), turn(up, z, (k % 2 == 0 ? TILT : -TILT) + Math.PI / 2 * ease(s, 0.1 * all, 0.6 * all)),
                    HANGS, k == 0));
        }
        return out;
    }

    private static double[] on(double[][] way, double at) {
        int i = Math.max(0, Math.min(way.length - 2, (int) Math.floor(at)));
        double k = at - i;
        double[] out = new double[3];
        for (int c = 0; c < 3; c++) {
            out[c] = way[i][c] + (way[i + 1][c] - way[i][c]) * k;
        }
        return out;
    }

    private static final int LINKS = 39;
    private static final int MAX_LINKS = 70;
    private static final double TURNS = 1.8;
    private static final double SMALL = 0.35;
    private static final double LARGE = 1.4;
    public static final double HITS = 1.83;
    private static final double SEEN = 0.28;
    private static final double GOES = 0.2;
    private static final double THERE = 0.75;
    private static final double WOUND = 1.25;
    private static final double TIGHTENS = 1.18;
    private static final double TIGHT = 1.63;
    private static final double LOOSENS = 1.72;
    private static final double LOOSE = 1.98;
    private static final double LEAVES = 2.35;
    private static final double GONE = 2.6;
    private static final int STEPS = 160;

    public static List<Link> thrown(double t, double hit, double[] from, double[] target, boolean lands) {
        t *= HITS / hit;
        if (t < SEEN || t > (lands ? GONE : WOUND)) return List.of();
        double round = target[4] * 0.72 + 0.1;
        double tight = 1 - 0.14 * ease(t, TIGHTENS, TIGHT) + 0.12 * ease(t, LOOSENS, LOOSE);
        double r = round * tight * (1.25 - 0.25 * ease(t, THERE, WOUND));
        double under = target[5] * 0.9;
        double most = under * 16 / (2 * HALF) / (TURNS + 1);
        double all = 2 * Math.PI * TURNS * round;
        double size = Math.min(most, Math.max(SMALL, Math.min(LARGE, all / (LINKS - 1) * 16 / PITCH)));
        double link = 2 * HALF / 16 * size;
        int links = Math.max(24, Math.min(MAX_LINKS, (int) Math.round(all * 16 / PITCH / size) + 1));
        double least = Math.min(0.3, 2 / all);
        double grows = least + (1 - least) * ease(t, SEEN + 0.1, WOUND - 0.2);
        double pitch = size * PITCH / 16 * grows;
        double half = pitch * (links - 1) / 2;
        double wound = lands ? ease(t, THERE - 0.12, WOUND) * (half * 1.3) : 0;
        double edge = half * 0.3;
        double tall = Math.min(under - link, Math.max(target[3] * 0.62, TURNS * size) * (1 + 1.4 * (1 - tight)));
        double rise = tall / (2 * half);

        double dx = target[0] - from[0];
        double dz = target[2] - from[2];
        double far = Math.max(1e-3, Math.hypot(dx, dz));
        dx /= far;
        dz /= far;
        double go = ease(t, GOES, THERE);
        double aside = lands ? 0 : target[4] / 2 + 0.9;
        double on = lands ? go : go + Math.max(0, t - THERE) * 1.6;
        double[] end = {target[0] - dz * aside, target[1] + Math.min(target[3] / 2, under - (link + tall) / 2), target[2] + dx * aside};
        double near = lands ? r : 0;
        double x = from[0] + (end[0] - dx * near - from[0]) * on;
        double y = from[1] + (end[1] - from[1]) * Math.min(1, on);
        double z = from[2] + (end[2] - dz * near - from[2]) * on;
        double left = 1 - Math.min(1, (t - SEEN) / (WOUND + 0.2 - SEEN));
        double a = Math.atan2(-dz, -dx) + 2 * Math.PI * 2.1 * (1 - left * left);
        double held = lands ? ease(t, THERE - 0.15, THERE + 0.12) : 0;
        double[] middle = {x + (end[0] + Math.cos(a) * r - x) * held, y, z + (end[2] + Math.sin(a) * r - z) * held};

        double[][] line = new double[2 * STEPS + 1][];
        line[STEPS] = middle;
        double step = half * 1.05 / STEPS;
        for (int side = -1; side <= 1; side += 2) {
            double turn = a + Math.PI / 2;
            for (int i = 1; i <= STEPS; i++) {
                double s = side * (i - 0.5) * step;
                double w = ease(wound - Math.abs(s), 0, edge);
                double free = 5.2 / (2 * half) * Math.sin(Math.PI * s / half);
                double bent = (free + (1 / r - free) * w) * side * step / 2;
                turn += bent;
                double[] p = line[STEPS + side * (i - 1)];
                line[STEPS + side * i] = new double[]{p[0] + Math.cos(turn) * side * step,
                        p[1] + (rise * w + 0.18 * (1 - w) * Math.cos(Math.PI * s / half * 1.5)) * side * step,
                        p[2] + Math.sin(turn) * side * step};
                turn += bent;
            }
        }
        List<Link> out = new ArrayList<>();
        double leaves = lands ? LEAVES : THERE;
        double over = (lands ? GONE : WOUND) - leaves;
        for (int i = 0; i < links; i++) {
            double s = -half + i * pitch;
            double at = STEPS + s / step;
            double d = 0.4 * pitch / step;
            double[] along = unit(minus(on(line, at + d), on(line, at - d)));
            boolean first = i == 0;
            boolean last = i == links - 1;
            double[] facing = last ? new double[]{-along[0], -along[1], -along[2]} : along;
            double goes = leaves + over * 0.6 * (1 - Math.abs(s) / half);
            double shrinks = 1 - ease(t, goes, goes + over * 0.4);
            double[] outward = unit(new double[]{along[2], 0, -along[0]});
            if (shrinks > 0.02) {
                out.add(new Link(on(line, at), turn(outward, facing, (i % 2 == 0 ? TILT : -TILT) * 0.7), size * grows * shrinks,
                        first || last));
            }
        }
        return out;
    }

    private static double[] upright(double[] up, double[] z) {
        double d = up[0] * z[0] + up[1] * z[1] + up[2] * z[2];
        double[] out = {up[0] - z[0] * d, up[1] - z[1] * d, up[2] - z[2] * d};
        return Math.abs(out[0]) + Math.abs(out[1]) + Math.abs(out[2]) < 1e-3
                ? unit(new double[]{1 - z[0] * z[0], -z[0] * z[1], -z[0] * z[2]})
                : unit(out);
    }

    private static double[] turn(double[] up, double[] z, double by) {
        double[] side = cross(up, z);
        double c = Math.cos(by);
        double s = Math.sin(by);
        double[] y = {up[0] * c + side[0] * s, up[1] * c + side[1] * s, up[2] * c + side[2] * s};
        double[] x = cross(y, z);
        return new double[]{x[0], x[1], x[2], y[0], y[1], y[2], z[0], z[1], z[2]};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] unit(double[] v) {
        double n = Math.max(1e-9, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
        return new double[]{v[0] / n, v[1] / n, v[2] / n};
    }

    private static double ease(double x, double a, double b) {
        double k = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return k * k * (3 - 2 * k);
    }
}
