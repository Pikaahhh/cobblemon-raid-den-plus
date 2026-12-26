package dev.raiddenplus.megafight;

/** Finds room for the end of a Mega den's fight outside, beside the den. */
public final class DefeatPlace {
    public interface Around {
        boolean free(double x0, double y0, double z0, double x1, double y1, double z1);

        double way(double[] from, double[] to);
    }

    private static final double[] BACK = {3.5, 3, 2.5, 2.1};
    private static final double[] OVER = {4.5, 3.8, 3.2, 2.6, 2.1};
    private static final double[] SIDES = {35, 28, 42, 20, 50, 10};
    private static final double[] CLOSE = {2.4, 2.1, 1.8, 1.5};
    private static final int WAYS = 24;
    private static final double OFF = -50;
    private static final double LENS = 0.22;

    private DefeatPlace() {
    }

    public static DefeatScene.Stage stage(Around w, double[] feet, double[] den, boolean right) {
        int hand = right ? -1 : 1;
        double ex = den == null ? 0 : den[0] - feet[0];
        double ez = den == null ? 1 : den[2] - feet[2];
        double from = Math.hypot(ex, ez) < 0.3 ? 0 : Math.toDegrees(Math.atan2(ex, ez));
        double[] head = {feet[0], feet[1] + 1.4, feet[2]};
        double[] crown = {feet[0], feet[1] + 1.75, feet[2]};
        double dx = 0;
        double dz = 1;
        double side = 0;
        double close = 0;
        double drop = 0;
        double fall = 0;
        double most = -1e9;
        for (int i = 0; i < WAYS; i++) {
            double off = 360.0 * i / WAYS;
            double way = Math.toRadians(from + hand * (OFF + off));
            double x = Math.sin(way);
            double z = Math.cos(way);
            search: for (int c = 0; c < CLOSE.length; c++) {
                for (int a = 0; a < SIDES.length; a++) {
                    double s = Math.toRadians(hand * SIDES[a]);
                    double far = CLOSE[c];
                    double qx = x * Math.cos(s) - z * Math.sin(s);
                    double qz = z * Math.cos(s) + x * Math.sin(s);
                    double[] eye = {feet[0] + qx * far, feet[1] + 1.36, feet[2] + qz * far};
                    if (!open(w, den, eye) || w.way(eye, head) < 0.999 || w.way(eye, crown) < 0.999) continue;
                    double up = Math.max(0, Math.min(DefeatScene.DROP,
                            DefeatScene.DROP * w.way(eye, new double[]{eye[0], eye[1] + DefeatScene.DROP + LENS, eye[2]}) - LENS));
                    double over = 3.4 * w.way(new double[]{feet[0] + x * 0.5, feet[1] + 1.5, feet[2] + z * 0.5},
                            new double[]{feet[0] + x * 0.5, feet[1] + 4.9, feet[2] + z * 0.5});
                    double good = -1.2 * c - 0.12 * a + 0.5 * up
                            + 0.8 * w.way(head, new double[]{feet[0] - qx * 9, feet[1] + 1.6, feet[2] - qz * 9})
                            - (den == null ? 0 : Math.min(1.8, Math.abs(Math.IEEEremainder(off, 360)) / 60));
                    if (good > most) {
                        most = good;
                        dx = x;
                        dz = z;
                        side = hand * SIDES[a];
                        close = far;
                        drop = up;
                        fall = Math.max(0.3, Math.min(up + 0.95, over - 0.1));
                    }
                    break search;
                }
            }
        }
        double[][] air = air(w, feet, den, dx, dz);
        return new DefeatScene.Stage(feet, dx, dz, air == null ? null : air[0], air == null ? null : air[1], side, close, drop, fall);
    }

    public static int home(Around w, DefeatScene.Stage s, double[] own) {
        if (s.close() <= 0) return 0;
        double[] eyes = {s.feet()[0], s.feet()[1] + DefeatScene.HEAD, s.feet()[2]};
        for (int i = 0; i < 2; i++) {
            int way = (s.side() < 0 ? -1 : 1) * (1 - 2 * i);
            boolean clear = true;
            for (double k = 0.04; clear && k < 1; k += 0.04) {
                double[] v = DefeatScene.home(k, s, own, way);
                double[] at = {v[0], v[1], v[2]};
                clear = w.way(eyes, at) > 0.999 && (Math.hypot(at[0] - own[0], at[2] - own[2]) < 0.3
                        || w.free(at[0] - 0.12, at[1] - 0.12, at[2] - 0.12, at[0] + 0.12, at[1] + 0.12, at[2] + 0.12));
            }
            if (clear) return way;
        }
        return 0;
    }

    private static boolean open(Around w, double[] den, double[] at) {
        if (den != null && Math.hypot(at[0] - den[0], at[2] - den[2]) < 1.25 && at[1] > den[1] - 0.3 && at[1] < den[1] + 1.9) return false;
        return w.free(at[0] - LENS, at[1] - LENS, at[2] - LENS, at[0] + LENS, at[1] + LENS, at[2] + LENS);
    }

    private static double[][] air(Around w, double[] feet, double[] den, double dx, double dz) {
        double[][] best = null;
        double most = -1e9;
        for (int over = den != null && Math.hypot(den[0] - feet[0], den[2] - feet[2]) < 20 && Math.abs(den[1] - feet[1]) < 12 ? 0
                : 1; over < 2 && best == null; over++) {
            double[] base = over == 0 ? den : new double[]{feet[0] + 2.5 * dx, feet[1], feet[2] + 2.5 * dz};
            for (double up : OVER) {
                double[] p = {base[0], base[1] + up - (over == 0 ? 0 : 0.6), base[2]};
                double room = up > 3 ? 0.6 : 0.35;
                if (!w.free(p[0] - room, p[1] - room, p[2] - room, p[0] + room, p[1] + room, p[2] + room)) continue;
                for (int j = 0; j < BACK.length; j++) {
                    for (int i = 0; i < 16; i++) {
                        double a = Math.PI * 2 * i / 16;
                        double x = Math.sin(a);
                        double z = Math.cos(a);
                        double far = BACK[j];
                        double[] eye = {p[0] + x * far, p[1] + 0.12, p[2] + z * far};
                        if (!open(w, den, eye) || w.way(eye, p) < 0.999 || w.way(eye, new double[]{p[0], p[1] + 0.4, p[2]}) < 0.999
                                || w.way(eye, new double[]{p[0], p[1] - 0.4, p[2]}) < 0.999)
                            continue;
                        double open = w.way(p, new double[]{p[0] - x * 24, p[1], p[2] - z * 24});
                        double tx = feet[0] - p[0];
                        double tz = feet[2] - p[2];
                        double n = Math.hypot(tx, tz);
                        double good = 1.4 * open + (n < 0.5 ? 0 : 0.7 * (tx * x + tz * z) / n) - 0.6 * j + 0.15 * up;
                        if (good <= most) continue;
                        most = good;
                        best = new double[][]{p, eye};
                    }
                }
            }
        }
        return best;
    }
}
