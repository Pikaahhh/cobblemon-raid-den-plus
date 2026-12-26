package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.EntranceFx.Batch;

import java.util.Arrays;

import static dev.raiddenplus.megafight.EntranceScene.hash;

/** The Mega Energy round the boss in the knock-out stages. */
final class KnockoutScene {
    static final double BURST = 0.8;
    static final double AGAIN = 2.3;

    private static final double PX = 1 / 16.0;
    private static final double TEXEL = 0.5;
    private static final double NEAR = 1.8;
    private static final double FAINT = 2.6;
    private static final int[] ENERGY = {0xFFE2FA, 0xFF9AE8, 0xF25CD8, 0xB44CE8, 0x6C2CA8};
    private static final double FAR = 11;
    private static final double RING = 11.5;
    private static final double THROWN = 5.5;

    record Boss(double x, double y, double z, double high, double half, int seed) {
    }

    private interface Way {
        double[] at(double s);
    }

    final Batch batch = new Batch();

    private float[] quads = new float[12 * 4096];
    private int[] colours = new int[4096];
    private float[] away = new float[4096];
    private long[] order = new long[4096];
    private int many;
    private double ox, oy, oz;
    private double[] right, up, back;
    private Boss boss;

    void draw(int stage, double t, double leak, double clock, Boss b, double[] eye) {
        many = 0;
        batch.n = 0;
        boss = b;
        ox = b.x - eye[0];
        oy = b.y - eye[1];
        oz = b.z - eye[2];
        back = unit(new double[]{-ox, -oy - b.high / 2, -oz});
        right = unit(new double[]{back[2], 0, -back[0]});
        up = cross(back, right);
        switch (stage) {
            case MegaKnockouts.FIRST -> {
                drawnIn(t, 44, 1.45, 1.0);
            }
            case MegaKnockouts.SECOND -> {
                drawnIn(t, 16, 0.25, 0.55);
                burst(t - BURST, 18, 0);
            }
            case MegaKnockouts.THIRD -> {
                drawnIn(t, 22, 0.25, 0.55);
                drawnIn(t - 1.1, 34, 0.6, 0.6);
                burst(t - BURST, 18, 0);
                burst(t - AGAIN, 26, 1);
                for (int i = 0; i < 6; i++) {
                    winds(t - BURST - 0.16 * i, i);
                }
            }
            case MegaKnockouts.LAST -> {
                drawnIn(t, 44, 0.6, 0.6);
            }
            default -> {
            }
        }
        if (leak > 0) leaks(leak, clock);
        end();
    }

    private void drawnIn(double t, int count, double over, double lasts) {
        if (t < 0 || t > over + lasts) return;
        for (int i = 0; i < count; i++) {
            long id = boss.seed * 977L + count * 31L + i;
            double since = (t - over * hash(id, 1)) / lasts;
            if (since <= 0 || since >= 1) continue;
            double from = 2 * Math.PI * (i + 0.7 * hash(id, 2)) / count;
            double turns = 1.1 + 0.6 * hash(id, 3);
            double out = FAR * (0.65 + 0.35 * hash(id, 4));
            double rise = 0.25 + 3.2 * hash(id, 5);
            Way way = s -> {
                double r = boss.half * 0.3 + (out - boss.half * 0.3) * (1 - s);
                double a = from + turns * s * s;
                return new double[]{Math.cos(a) * r, rise + (boss.high * 0.5 - rise) * s, Math.sin(a) * r};
            };
            double head = Math.pow(since * 1.25, 1.7);
            double tail = Math.max(0, Math.pow(Math.max(0, since - 0.2) * 1.2, 1.9) - 0.05);
            ribbon(way, out * 1.15, 3 + (int) (3 * hash(id, 6)), Math.min(1, tail), Math.min(1, head), i % ENERGY.length,
                    Math.min(1, since * 5), id);
        }
        for (int i = 0; i < count * 4; i++) {
            long id = boss.seed * 977L + 5000 + i;
            double since = (t - over * hash(id, 1)) / (lasts * 0.9);
            if (since <= 0 || since >= 1) continue;
            double a = 2 * Math.PI * hash(id, 2) + since * 0.7;
            double k = since * since;
            double r = (1 - k) * FAR * (0.3 + 0.7 * hash(id, 3));
            double y = 0.1 + 2.6 * hash(id, 4);
            spark(new double[]{Math.cos(a) * r, y + (boss.high * 0.5 - y) * k, Math.sin(a) * r}, 1 + (int) (2 * hash(id, 5)), ENERGY[i % 4],
                    Math.min(1, since * 4));
        }
    }

    private void burst(double t, int count, int which) {
        if (t < 0) return;
        double k = t / (1.15 + 0.15 * which);
        ring(k, 7 + 3 * which);
        ring(k - 0.16, 3);
        double lasts = 0.75;
        for (int i = 0; i < count; i++) {
            long id = boss.seed * 991L + 100L * which + i;
            double since = (t - 0.12 * hash(id, 1)) / lasts;
            if (since <= 0 || since >= 1) continue;
            double from = 2 * Math.PI * (i + 0.6 * hash(id, 2)) / count;
            double turns = (0.5 + 0.5 * hash(id, 3)) * (which == 0 ? 1 : -1);
            double out = boss.half + THROWN * (0.6 + 0.4 * hash(id, 4));
            double top = 0.8 + 2 * hash(id, 5);
            Way way = s -> {
                double r = boss.half * 0.5 + (out - boss.half * 0.5) * s;
                double a = from + turns * s;
                return new double[]{Math.cos(a) * r, Math.max(0.1, boss.high * 0.5 * (1 - s * s) + top * Math.sin(Math.PI * s * 0.9)),
                        Math.sin(a) * r};
            };
            double head = 1 - Math.pow(1 - since, 2.4);
            double tail = Math.pow(since, 1.5);
            ribbon(way, out * 1.2, 3 + (int) (3 * hash(id, 6)), tail * 0.98, Math.max(tail, head), i % 4, 1.3 - since, id);
        }
        for (int i = 0; i < count * 5; i++) {
            long id = boss.seed * 991L + 7000 + 1000L * which + i;
            double since = t / (0.6 + 0.8 * hash(id, 1));
            if (since >= 1) continue;
            double a = 2 * Math.PI * hash(id, 2);
            double d = (1 - Math.pow(1 - since, 2.2)) * (THROWN + 1) * (0.4 + 0.6 * hash(id, 3)) + boss.half * 0.6;
            double y = boss.high * (0.2 + 0.6 * hash(id, 4)) + 2.4 * hash(id, 5) * since - 2.2 * since * since;
            spark(new double[]{Math.cos(a) * d, Math.max(0.08, y), Math.sin(a) * d}, 1 + (int) (2.4 * hash(id, 6)), ENERGY[i % 4],
                    1.25 - since);
        }
    }

    private void winds(double t, int i) {
        if (t < 0) return;
        double lasts = 1.25;
        double since = t % lasts / lasts;
        long id = boss.seed * 13L + i * 101L + (long) (t / lasts);
        double from = i * Math.PI / 3 + hash(id, 1);
        double turn = i % 2 == 0 ? 1 : -1;
        double wide = boss.half * (1.15 + 0.35 * hash(id, 2)) + 0.3;
        Way way = s -> {
            double a = from + turn * 3.6 * s;
            double r = wide * (1 - 0.35 * s);
            return new double[]{Math.cos(a) * r, 0.1 + boss.high * 1.25 * s, Math.sin(a) * r};
        };
        ribbon(way, 3.6 * wide + boss.high, 4, Math.max(0, since * 1.45 - 0.45), Math.min(1, since * 1.45), i % 3 + 1, 1.1, id);
    }

    private void leaks(double much, double clock) {
        int wisps = (int) Math.round(much <= 1 ? 14 * much : 14 + 20 * (much - 1));
        int bits = (int) Math.round(much <= 1 ? 16 * much : 16 + 24 * (much - 1));
        for (int i = 0; i < wisps; i++) {
            double lasts = 1 + 0.5 * hash(i, 21);
            double at = clock / lasts + hash(i, 22);
            double since = at % 1;
            long id = i * 7919L + (long) at;
            double a = 2 * Math.PI * hash(id, 1);
            double y = boss.high * (0.1 + 0.7 * hash(id, 2));
            double r = boss.half * (0.7 + 0.35 * hash(id, 3));
            double tall = 0.6 + 0.4 * hash(id, 4) + (0.12 + 0.06 * much) * boss.high;
            double sway = 0.1 + 0.08 * hash(id, 5);
            double cx = Math.cos(a);
            double cz = Math.sin(a);
            Way way = s -> {
                double d = r + 0.4 * s + sway * Math.sin(7 * s + clock * 5 + id % 7) * s;
                return new double[]{cx * d, y + tall * s, cz * d};
            };
            strip(way, tall, 3 + (int) (much + 2 * hash(id, 6)), Math.max(0, since * 1.7 - 0.7), Math.min(1, since * 1.7), i % 3 + 1, 1, id,
                    new double[]{cx, 0, cz});
        }
        for (int i = 0; i < bits; i++) {
            double lasts = 0.9 + 0.8 * hash(i, 31);
            double at = clock / lasts + hash(i, 32);
            double since = at % 1;
            long id = i * 6007L + (long) at;
            double a = 2 * Math.PI * hash(id, 1) + 0.4 * since;
            double r = boss.half * (0.8 + 0.3 * hash(id, 2)) + 0.6 * since;
            spark(new double[]{Math.cos(a) * r, boss.high * (0.05 + 0.75 * hash(id, 3)) + 1.1 * since, Math.sin(a) * r},
                    1 + (int) (1.5 * hash(id, 4)), ENERGY[i % 4], since < 0.15 ? since * 6 : 1.2 - since);
        }
    }

    private void ribbon(Way way, double length, int wide, double tail, double head, int shade, double a, long seed) {
        strip(way, length, wide, tail, head, shade, a, seed, null);
    }

    private void strip(Way way, double length, int wide, double tail, double head, int shade, double a, long seed, double[] across) {
        if (head <= tail || a <= 0.1) return;
        int n = Math.max(4, (int) Math.round(length / PX));
        double[] was = null;
        double[] wasSide = null;
        double[] q = new double[12];
        for (int i = (int) Math.floor(tail * n); i <= Math.ceil(head * n); i++) {
            double s = clamp((double) i / n);
            double u = clamp((s - tail) / Math.max(1e-6, head - tail));
            double[] at = way.at(s);
            double[] go = unit(sub(way.at(Math.min(1, s + 0.01)), way.at(Math.max(0, s - 0.01))));
            double[] lies = across == null ? new double[]{0, 1, 0} : across;
            double along = go[0] * lies[0] + go[1] * lies[1] + go[2] * lies[2];
            double[] side = unit(new double[]{lies[0] - go[0] * along, lies[1] - go[1] * along, lies[2] - go[2] * along});
            if (was != null) {
                int w = (int) Math
                        .round(wide * Math.min(1, Math.min(u * 2, (1 - u) * 6) + 0.2) + (hash(i / 3 + seed * 13L, 81) - 0.5) * 1.6);
                for (int c = 0; c < w; c++) {
                    double lo = (c - w / 2.0) * PX;
                    double hi = lo + PX;
                    int row = (int) Math.abs(c + 0.5 - w / 2.0);
                    int dark = Math.min(ENERGY.length - 1, (u > 0.82 ? 0 : shade) + row);
                    for (int e = 0; e < 3; e++) {
                        q[e] = was[e] + wasSide[e] * lo;
                        q[3 + e] = was[e] + wasSide[e] * hi;
                        q[6 + e] = at[e] + side[e] * hi;
                        q[9 + e] = at[e] + side[e] * lo;
                    }
                    put(q, ENERGY[dark], a * (u < 0.25 ? 0.5 : u < 0.5 ? 0.75 : 1));
                }
            }
            was = at;
            wasSide = side;
        }
    }

    private void ring(double k, int wide) {
        if (k <= 0 || k >= 1) return;
        double r = boss.half * 0.6 + (RING - boss.half * 0.6) * (1 - Math.pow(1 - k, 2.1));
        int w = Math.max(1, (int) Math.round(wide * (1 - 0.6 * k)));
        double gx = Math.floor(boss.x / PX) * PX - boss.x;
        double gz = Math.floor(boss.z / PX) * PX - boss.z;
        int outer = (int) Math.round(r / PX);
        for (int band = 0; band < Math.min(3, w); band++) {
            int hi = outer - band * w / 3;
            int lo = band == 2 || w < 3 ? outer - w : outer - (band + 1) * w / 3;
            if (hi <= lo || lo < 0) continue;
            int rgb = ENERGY[band == 0 ? 1 : band == 1 ? 0 : 3];
            for (int row = -hi; row < hi; row++) {
                double z = row + 0.5;
                int to = (int) Math.round(Math.sqrt(Math.max(0, (double) hi * hi - z * z)));
                int from = Math.abs(z) >= lo ? 0 : (int) Math.round(Math.sqrt((double) lo * lo - z * z));
                for (int side = -1; side <= 1; side += 2) {
                    for (int x = from; x < to; x += 6) {
                        int end = Math.min(to, x + 6);
                        if (hash(x / 6 * 131L + side * 17L + Math.floorDiv(row, 3) * 4099L, 55) < (k - 0.35) * 1.6) continue;
                        double x0 = gx + (side < 0 ? -end : x) * PX;
                        double x1 = gx + (side < 0 ? -x : end) * PX;
                        double z0 = gz + row * PX;
                        put(new double[]{x0, 0.04, z0, x0, 0.04, z0 + PX, x1, 0.04, z0 + PX, x1, 0.04, z0}, rgb, 1.25 - k);
                    }
                }
            }
        }
    }

    private void spark(double[] at, int wide, int rgb, double a) {
        double w = wide * PX / 2;
        double[] q = new double[12];
        for (int k = 0; k < 4; k++) {
            for (int e = 0; e < 3; e++) {
                q[k * 3 + e] = at[e] + right[e] * w * (k == 0 || k == 3 ? -1 : 1) + up[e] * w * (k < 2 ? -1 : 1);
            }
        }
        put(q, rgb, a);
    }

    private void end() {
        if (order.length < many) order = new long[colours.length];
        for (int i = 0; i < many; i++) {
            order[i] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(away[i])) << 32 | i;
        }
        Arrays.sort(order, 0, many);
        for (int i = 0; i < many; i++) {
            int q = (int) order[i];
            for (int k = 0; k < 4; k++) {
                batch.corner(quads[q * 12 + k * 3], quads[q * 12 + k * 3 + 1], quads[q * 12 + k * 3 + 2], TEXEL, TEXEL, colours[q]);
            }
        }
    }

    private void put(double[] p, int rgb, double a) {
        if (many == colours.length) {
            quads = Arrays.copyOf(quads, quads.length * 2);
            colours = Arrays.copyOf(colours, many * 2);
            away = Arrays.copyOf(away, many * 2);
        }
        double far = 0;
        for (int i = 0; i < 4; i++) {
            double x = ox + p[i * 3];
            double y = oy + p[i * 3 + 1];
            double z = oz + p[i * 3 + 2];
            quads[many * 12 + i * 3] = (float) x;
            quads[many * 12 + i * 3 + 1] = (float) y;
            quads[many * 12 + i * 3 + 2] = (float) z;
            far += Math.sqrt(x * x + y * y + z * z);
        }
        a = step(a * Math.min(1, (far / 4 - NEAR) / FAINT));
        if (a <= 0) return;
        away[many] = (float) far;
        colours[many++] = argb(rgb, a);
    }

    private static double step(double a) {
        return Math.round(clamp(a) * 4) / 4.0;
    }

    private static int argb(int rgb, double a) {
        return (int) Math.round(clamp(a) * 255) << 24 | rgb;
    }

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unit(double[] a) {
        double l = 1 / Math.max(1e-9, Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
        return new double[]{a[0] * l, a[1] * l, a[2] * l};
    }
}
