package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.quarter;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

/** Draws the acts of ActsGuard. */
final class GuardFx {
    static final int WHITE = 0xFFFFFF;
    static final double FLOOR = 0.05;
    static final double OVER = 0.012;

    private GuardFx() {
    }

    static double hash(long a, long b) {
        return MaxMoveFx.hash(a, b);
    }

    static double part(double t, double every, double late) {
        double on = t / every + late;
        return on - Math.floor(on);
    }

    static long turn(double t, double every, double late) {
        return (long) Math.floor(t / every + late);
    }

    static double pops(double k) {
        k = clamp01(k);
        return k < 0.6 ? 1.12 * smooth(k / 0.6) : 1.12 - 0.12 * (k - 0.6) / 0.4;
    }

    private static final int AURA = 0x2A8BE2;
    private static final int LIGHT = 0x61D1E5;
    private static final int PALE = 0xD2F4FF;
    private static final int DEEP = 0x1246A0;
    private static final GuardPen.Strip ORB = new GuardPen.Strip("orb/energyorb", 32, 128, 32, 32);
    private static final GuardPen.Strip GLOW = new GuardPen.Strip("orb/largefadeorb", 143, 13, 13, 13);
    private static final GuardPen.Strip MOTE = new GuardPen.Strip("orb/xsfadeorb", 45, 5, 5, 5);
    private static final GuardPen.Strip WISP = new GuardPen.Strip("aura_white", 8, 56, 8, 8);
    private static final GuardPen.Strip HIT = new GuardPen.Strip("hit", 32, 160, 32, 32);
    private static final GuardPen.Strip RAYS = new GuardPen.Strip("dashburst", 320, 64, 64, 64);

    static void taking(GuardPen p, double x, double y, double z, double w, double h, double r, double full, double sinceHit, double t,
            double age) {
        double in = clamp01(age / 0.3);
        double f = y + FLOOR;
        p.ring(x, f, z, 0, r * in, AURA, 0.16, false);
        for (int i = 0; i < 2; i++) {
            double k = 1 - part(t, 1.3, i / 2.0);
            double at = r * in * k;
            if (at > w) p.ring(x, f + OVER, z, at - 0.25, at, LIGHT, k > 0.8 ? 0.25 : 0.4, false);
        }
        rim(p, x, f + 2 * OVER, z, r * in, sinceHit < 0.2 ? WHITE : AURA, 1);
        aura(p, x, y, z, w, h, full, t);
        sphere(p, x, y + h + 0.5 + sphereWide(full) / 2, z, sphereWide(full) * (sinceHit < 0.15 ? 1.2 : 1), t);
        for (int i = 0; i < 14 + 30 * full; i++) {
            double every = 0.7 + 0.4 * hash(i, 1);
            double k = part(t, every, hash(i, 2));
            long n = turn(t, every, hash(i, 2)) * 31 + i;
            double a = 2 * Math.PI * hash(n, 3) + k * 1.5;
            double out = (1.6 + r * 0.45 * hash(n, 4)) * (1 - k);
            double up = (h + 0.5 + sphereWide(full) / 2) * (0.1 + 0.9 * k);
            p.strip(MOTE, x + Math.cos(a) * out, y + up, z + Math.sin(a) * out, 5 * GuardPen.TEXEL, 0, (int) (k * 8),
                    i % 3 == 0 ? PALE : LIGHT, 1, true, false);
        }
    }

    private static double sphereWide(double full) {
        return 0.8 + 2.4 * full;
    }

    private static void sphere(GuardPen p, double x, double y, double z, double wide, double t) {
        for (int i = 0; i < 3; i++) {
            p.round(x, y, z, wide * (0.9 - 0.13 * i), 2 * GuardPen.TEXEL, DEEP, 0.3, true);
        }
        p.strip(ORB, x, y, z, wide * 1.3, 0, (int) (t * 8), LIGHT, 1, false, false);
        p.strip(ORB, x, y, z, wide * 1.3, 1, (int) (t * 8) + 2, AURA, 0.75, true, false);
        p.round(x, y, z, wide * 0.22 * (1 + 0.1 * Math.sin(t * 20)), GuardPen.TEXEL, PALE, 1, true);
    }

    private static void aura(GuardPen p, double x, double y, double z, double w, double h, double full, double t) {
        int n = 10 + (int) Math.round(16 * full);
        double r = Math.max(0.7, w * 0.5) + 0.2;
        for (int i = 0; i < n; i++) {
            double every = 0.6 + 0.3 * hash(i, 9);
            double k = part(t, every, hash(i, 10));
            double a = 2 * Math.PI * hash(turn(t, every, hash(i, 10)) * 17 + i, 11);
            p.strip(WISP, x + Math.cos(a) * r, y + h * (0.05 + 0.85 * hash(i, 12)) + 0.8 * k, z + Math.sin(a) * r, 0.5 + 0.5 * full, 0,
                    (int) (k * 7), i % 3 == 0 ? PALE : LIGHT, 1, i % 2 == 0, false);
        }
    }

    private static void rim(GuardPen p, double x, double y, double z, double r, int rgb, double a) {
        if (r < 0.4) return;
        p.ring(x, y, z, r - 0.5, r - 0.25, DEEP, 0.5 * a, false);
        p.ring(x, y + 0.004, z, r - 0.25, r, rgb, a, false);
    }

    static void set(GuardPen p, double x, double y, double z, double w, double h, double r, double full, double k, double t) {
        double f = y + FLOOR;
        boolean lit = part(t, k > 0.6 ? 0.16 : 0.32, 0) < 0.5;
        p.ring(x, f, z, 0, r, DEEP, 0.25, false);
        p.ring(x, f + OVER, z, 0, r * k, AURA, 0.35, false);
        if (r * k > 0.4) p.ring(x, f + 1.5 * OVER, z, r * k - 0.25, r * k, PALE, 0.9, false);
        rim(p, x, f + 2 * OVER, z, r, lit ? WHITE : AURA, 1);
        aura(p, x, y, z, w, h, Math.max(0.3, full), t * 1.5);
        double down = smooth((k - 0.8) / 0.2);
        double wide = sphereWide(full) * (1 + 0.08 * Math.sin(t * 30)) * (1 - 0.4 * down);
        sphere(p, x, y + (h + 0.5 + sphereWide(full) / 2) * (1 - down) + h * 0.5 * down, z, wide, t);
    }

    static void blast(GuardPen p, double x, double y, double z, double r, double full, double age, double t) {
        double f = y + FLOOR;
        double out = r * smooth(age / 0.22);
        double left = 1 - clamp01((age - 0.2) / 0.5);
        if (left > 0) {
            p.ring(x, f, z, 0, out, AURA, 0.5 * quarter(left), false);
            p.ring(x, f + OVER, z, out * 0.82, out, PALE, quarter(left), false);
        }
        if (age < 0.4) {
            double k = age / 0.4;
            p.strip(ORB, x, y + 1.5, z, (3 + r * 0.7) * smooth(k * 1.4), 0, (int) (age * 20), LIGHT, 1 - k, true, false);
            p.strip(RAYS, x, y + 1.5, z, 5 + r * 0.6, 0, (int) (k * 5), PALE, 1, true, false);
        }
        int n = (int) (16 + r * 11);
        for (int i = 0; i < n; i++) {
            double far = r * Math.sqrt((i + 0.5) / n) * 0.96;
            double a = i * 2.39996;
            double since = age - 0.2 * far / r;
            double life = 0.45 + 0.2 * hash(i, 5);
            if (since < 0 || since > life) continue;
            double size = (0.7 + 0.5 * hash(i, 6)) * (1.35 - 0.5 * far / r);
            double px = x + Math.cos(a) * far;
            double pz = z + Math.sin(a) * far;
            if (i % 3 == 0) {
                p.strip(HIT, px, y + 0.5 + since * 1.4, pz, size * 1.3, i, (int) (since / life * 5), PALE, 1, false, false);
            } else if (i % 3 == 1) {
                p.strip(ORB, px, y + 0.4 + since * 1.8, pz, size * (1 + 1.6 * since / life), i, i + (int) (since * 16), LIGHT,
                        quarter(1 - 0.75 * since / life), true, false);
            } else {
                p.strip(GLOW, px, y + 0.3 + since * (2 + 2 * hash(i, 13)), pz, size * 0.9, 0, 3 + (int) (since / life * 6),
                        i % 2 == 0 ? LIGHT : AURA, 1, i % 4 == 0, false);
            }
        }
        for (int i = 0; i < 26 + 30 * full; i++) {
            double a = 2 * Math.PI * hash(i, 7);
            double v = (5 + 9 * hash(i, 8)) * (0.4 + 0.6 * r / CounterAct.LARGE);
            double up = 4 + 5 * hash(i, 9);
            double h = 0.6 + up * age - 10 * age * age;
            if (h > 0 && age < 1) {
                p.strip(MOTE, x + Math.cos(a) * v * age, y + h, z + Math.sin(a) * v * age, 5 * GuardPen.TEXEL, 0, 4 + (int) (age * 4),
                        i % 2 == 0 ? LIGHT : PALE, 1, true, false);
            }
        }
    }

    static final int PHYSICAL = 0xFF7A28;
    static final int PHYSICAL_LIGHT = 0xFFD8A8;
    static final int SPECIAL = 0x4896FF;
    static final int SPECIAL_LIGHT = 0xC4E4FF;
    private static final double[][][] FACETS = cut();

    private static double[][][] cut() {
        double g = (1 + Math.sqrt(5)) / 2;
        double[][] v = {{-1, g, 0}, {1, g, 0}, {-1, -g, 0}, {1, -g, 0}, {0, -1, g}, {0, 1, g}, {0, -1, -g}, {0, 1, -g}, {g, 0, -1},
                {g, 0, 1}, {-g, 0, -1}, {-g, 0, 1}};
        int[][] f = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<double[][]> now = new ArrayList<>();
        for (int[] i : f) {
            now.add(new double[][]{MaxMoveFx.norm(v[i[0]]), MaxMoveFx.norm(v[i[1]]), MaxMoveFx.norm(v[i[2]])});
        }
        for (int round = 0; round < 2; round++) {
            List<double[][]> next = new ArrayList<>();
            for (double[][] q : now) {
                double[] a = half(q[0], q[1]);
                double[] b = half(q[1], q[2]);
                double[] c = half(q[2], q[0]);
                next.add(new double[][]{q[0], a, c});
                next.add(new double[][]{a, q[1], b});
                next.add(new double[][]{c, b, q[2]});
                next.add(new double[][]{a, b, c});
            }
            now = next;
        }
        return now.toArray(new double[0][][]);
    }

    private static double[] half(double[] a, double[] b) {
        return MaxMoveFx.norm(MaxMoveFx.add(a, b));
    }

    static int gem(boolean physical, boolean light) {
        return physical ? light ? PHYSICAL_LIGHT : PHYSICAL : light ? SPECIAL_LIGHT : SPECIAL;
    }

    static void shield(GuardPen p, double x, double y, double z, double floor, double r, double fx, double fz, boolean physical, double up,
            double broken, double changing, double since, double t) {
        boolean other = changing >= 0 && part(changing, changing < 0.5 ? 0.2 : 0.3, 0) > 0.5;
        boolean kind = physical != other;
        int main = gem(kind, false);
        int light = gem(kind, true);
        double deep = floor + FLOOR - y;
        double foot = Math.sqrt(Math.max(0.2, r * r - deep * deep)) + 0.15;
        if (up > 0.5) {
            p.ring(x, floor + FLOOR, z, 0, foot, main, 0.2, false);
            p.ring(x, floor + FLOOR + OVER, z, foot - 0.2, foot, light, 1, false);
        }
        double[] a = new double[3];
        double[] b = new double[3];
        double[] c = new double[3];
        for (int i = 0; i < FACETS.length; i++) {
            double[][] q = FACETS[i];
            double mx = q[0][0] + q[1][0] + q[2][0];
            double my = q[0][1] + q[1][1] + q[2][1];
            double mz = q[0][2] + q[1][2] + q[2][2];
            double n = Math.sqrt(mx * mx + my * my + mz * mz);
            mx /= n;
            my /= n;
            mz /= n;
            if (y + my * r < floor - 0.2) continue;
            double late = Math.acos(Math.max(-1, Math.min(1, (mx * fx + mz * fz) * 0.86 - my * 0.5))) / Math.PI;
            double there = pops((up * 1.35 - late) / 0.35);
            if (there <= 0) continue;
            double h = hash(i, 41);
            double crack = broken * 1.25 - hash(i, 42);
            if (crack > 0.85) continue;
            place(q[0], mx, my, mz, there * 0.98, x, y, z, r, a);
            place(q[1], mx, my, mz, there * 0.98, x, y, z, r, b);
            place(q[2], mx, my, mz, there * 0.98, x, y, z, r, c);
            boolean gleam = since < 0.25 || Math.abs(part(t, 2.6, 0) * 3.2 - 1.6 - (my + 0.4 * mx)) < 0.12;
            int rgb = gleam || h > 0.9 ? light : h < 0.3 ? shade(main, 0.75) : main;
            p.facet(a, b, c, crack > 0.5 ? 2 : crack > 0 ? 1 : 0, rgb, gleam ? 1 : 0.75);
        }
    }

    private static int shade(int rgb, double k) {
        return MaxMoveFx.mixRgb(0, rgb, k);
    }

    private static void place(double[] corner, double mx, double my, double mz, double size, double x, double y, double z, double r,
            double[] into) {
        into[0] = x + (mx + (corner[0] - mx) * size) * r;
        into[1] = y + (my + (corner[1] - my) * size) * r;
        into[2] = z + (mz + (corner[2] - mz) * size) * r;
    }

    static void stormGem(GuardPen p, double x, double y, double z, double k, double t) {
        double grown = clamp01(k / 0.55);
        double up = clamp01((k - 0.72) / 0.28);
        double high = y + 4.4 + 9 * up * up;
        double size = 0.5 + 2 * grown;
        if (up < 1) p.sprite("moves_ground", "gem.pink", x, high, z, size, 0, 0, 0xFFFFFF, 1, false);
        for (int i = 0; i < 26; i++) {
            double a = i * 2.39996;
            double on = (t * 1.6 + hash(i, 611)) % 1;
            double out = (up > 0 ? 0.3 : 3 * (1 - on)) + 0.4 * size;
            double dy = up > 0 ? -3.5 * on : 1.6 * (hash(i, 612) - 0.5) * (1 - on);
            if (up < 1) {
                p.dot(x + Math.cos(a) * out, high + dy, z + Math.sin(a) * out, GuardPen.TEXEL * (2 + i % 3),
                        i % 2 == 0 ? 0xFFB8E0 : 0xFF5AB4, 1, false);
            }
        }
    }

    static void gemDown(GuardPen p, double x, double y, double z, int rgb, double age) {
        if (age < 0 || age > 0.6) return;
        double k = age / 0.6;
        p.ring(x, y + FLOOR, z, Math.max(0, 1.6 * smooth(k) - 0.2), 1.6 * smooth(k) + 0.05, rgb, quarter(1 - k), false);
        for (int i = 0; i < 8; i++) {
            double a = 2 * Math.PI * i / 8;
            p.sprite("moves_shared2", "dust", x + Math.cos(a) * (0.5 + k), y + 0.2 + 0.2 * k, z + Math.sin(a) * (0.5 + k), 0.8, 0,
                    (int) (k * 6), WHITE, 1, false);
        }
        p.sprite("moves", "star", x, y + 1.6, z, 2.4 * Math.sin(Math.PI * clamp01(age / 0.35)), 0, 0, WHITE, 1, true);
    }

    static void shatter(GuardPen p, double x, double y, double z, double floor, double r, boolean physical, boolean broken, double age) {
        double[] a = new double[3];
        double[] b = new double[3];
        double[] c = new double[3];
        double life = broken ? 1.1 : 0.7;
        if (age >= life) return;
        for (int i = 0; i < FACETS.length; i++) {
            double[][] q = FACETS[i];
            double mx = (q[0][0] + q[1][0] + q[2][0]) / 3;
            double my = (q[0][1] + q[1][1] + q[2][1]) / 3;
            double mz = (q[0][2] + q[1][2] + q[2][2]) / 3;
            if (y + my * r < floor - 0.2) continue;
            double v = broken ? 3 + 5 * hash(i, 51) : 0.4;
            double down = (broken ? 7 : 3) * age * age;
            double size = quarter(1 - age / life);
            double cx = x + mx * v * age;
            double cy = y + (broken ? 2 * age : 0) - down;
            double cz = z + mz * v * age;
            if (size <= 0 || cy + my * r < floor) continue;
            place(q[0], mx, my, mz, size, cx, cy, cz, r, a);
            place(q[1], mx, my, mz, size, cx, cy, cz, r, b);
            place(q[2], mx, my, mz, size, cx, cy, cz, r, c);
            p.facet(a, b, c, broken ? 2 : 0, gem(physical, hash(i, 52) > 0.6), 1);
        }
        if (broken) {
            p.sprite("moves", "burst", x, y, z, 7, 0, 0, gem(physical, true), 1 - clamp01(age / 0.25), true);
        }
    }

    static void glint(GuardPen p, double x, double y, double z, int type, double k) {
        p.sprite("moves", "star", x, y, z, 0.8 + 1.8 * k, 0, 0, WHITE, 1, true);
        round(p, x, y, z, 0.2 + 0.35 * k, HandFx.main(type), HandFx.light(type));
    }

    private static void round(GuardPen p, double x, double y, double z, double r, int main, int light) {
        p.round(x, y, z, r * 1.3, GuardPen.TEXEL, main, 0.35, true);
        p.round(x, y, z, r, GuardPen.TEXEL, main, 1, false);
        p.round(x, y, z, r * 0.62, GuardPen.TEXEL, light, 1, false);
    }

    static void sentBack(GuardPen p, double x, double y, double z, double vx, double vy, double vz, double r, int type, double t) {
        double v = Math.max(1e-6, Math.sqrt(vx * vx + vy * vy + vz * vz));
        int main = HandFx.main(type);
        int light = HandFx.light(type);
        for (int i = 6; i > 0; i--) {
            double back = i * 0.32;
            p.round(x - vx / v * back, y - vy / v * back, z - vz / v * back, r * (1 - i * 0.12), GuardPen.TEXEL, i % 2 == 0 ? main : light,
                    0.5 - 0.0625 * i, true);
        }
        round(p, x, y, z, r, main, light);
        for (int i = 0; i < 6; i++) {
            double a = t * 9 + i * Math.PI / 3;
            p.dot(x + (p.right[0] * Math.cos(a) + p.up[0] * Math.sin(a)) * r * 1.35,
                    y + (p.right[1] * Math.cos(a) + p.up[1] * Math.sin(a)) * r * 1.35,
                    z + (p.right[2] * Math.cos(a) + p.up[2] * Math.sin(a)) * r * 1.35, GuardPen.TEXEL * 3, WHITE, 1, false);
        }
    }

    static void wave(GuardPen p, double x, double y, double z, double dx, double dz, double out, double left, int type, double t) {
        int main = HandFx.main(type);
        int light = HandFx.light(type);
        int parts = 24;
        double a0 = Math.atan2(dz, dx);
        double side = Math.toRadians(ProtectAct.WAVE_SIDE);
        double in = quarter(clamp01(left / 0.2));
        for (int i = 0; i < parts; i++) {
            double a = a0 - side + 2 * side * i / parts;
            double b = a0 - side + 2 * side * (i + 1) / parts;
            double m = (a + b) / 2;
            double high = ProtectAct.WAVE_HIGH * (0.75 + 0.25 * hash(i, (long) (t * 12)))
                    * Math.min(1, 1.3 - Math.abs(i + 0.5 - parts / 2.0) / (parts / 2.0));
            high = Math.round(high / GuardPen.TEXEL) * GuardPen.TEXEL;
            p.panel(x + Math.cos(a) * out, z + Math.sin(a) * out, x + Math.cos(b) * out, z + Math.sin(b) * out, y, high, main, 0.75 * in,
                    false);
            p.panel(x + Math.cos(a) * out, z + Math.sin(a) * out, x + Math.cos(b) * out, z + Math.sin(b) * out, y + high - 0.1875, 0.1875,
                    light, in, false);
            double w = out - 0.45;
            p.panel(x + Math.cos(a) * w, z + Math.sin(a) * w, x + Math.cos(b) * w, z + Math.sin(b) * w, y, high * 0.5, main, 0.5 * in,
                    false);
            if (i % 3 == 0) {
                p.sprite("moves_shared2", "dust", x + Math.cos(m) * w, y + 0.2, z + Math.sin(m) * w, 0.7, 0,
                        (int) (part(t, 0.4, hash(i, 3)) * 6), WHITE, 0.75 * in, false);
            }
        }
    }

    private static final int AMBER = 0xFF9D33;
    private static final int AMBER_LIGHT = 0xFFD49A;
    private static final int EARTH = 0x663500;

    static void half(GuardPen p, double x, double y, double z, double nx, double nz, double r, double k, double t) {
        double f = y + FLOOR;
        double in = clamp01(k * 12);
        p.area(x, f, z, 0, r, nx, nz, 0, 1e9, EARTH, 0.35 * quarter(in), false);
        p.area(x, f + OVER, z, 0, r, nx, nz, r * (1 - k), 1e9, AMBER, 0.3, false);
        for (int i = 0; i < 6; i++) {
            double at = r * (1 - part(t, 2.4, i / 6.0));
            p.area(x, f + 2 * OVER, z, 0, r, nx, nz, Math.max(0, at - 0.6), at, AMBER, 0.35, false);
        }
        boolean lit = part(t, k > 0.75 ? 0.2 : 0.5, 0) < 0.5;
        p.area(x, f + 3 * OVER, z, 0, r, nx, nz, 0, 0.375, lit ? WHITE : AMBER, 1, false);
        p.area(x, f + 3 * OVER, z, r - 0.375, r, nx, nz, 0, 1e9, lit ? WHITE : AMBER, 1, false);
        for (int i = 0; i < 40; i++) {
            double[] s = spot(i, r, nx, nz);
            double open = clamp01(k * 1.3 - 0.5 * hash(i, 21));
            if (i < 22 && open > 0) {
                p.flat("moves_ground", "cracks.fissure", x + s[0], f + 4 * OVER + 0.002 * i, z + s[1], 3.4 + 2 * hash(i, 22), i,
                        (int) Math.min(3, open * 4), WHITE, 1, false);
            }
            double hop = part(t, 0.45, hash(i, 23));
            p.sprite("moves_shared2", "rock.bit", x + s[0] + hash(i, 24), y + 0.12 + (0.2 + 0.9 * k) * 4 * hop * (1 - hop),
                    z + s[1] + hash(i, 25), 0.35, i, i, WHITE, k > 0.15 ? 1 : 0, false);
        }
    }

    private static double[] spot(int i, double r, double nx, double nz) {
        double far = r * 0.95 * Math.sqrt(hash(i, 31));
        double a = Math.PI * (hash(i, 32) - 0.5) * 0.96;
        double c = Math.cos(a) * far;
        double s = Math.sin(a) * far;
        return new double[]{nx * c - nz * s, nz * c + nx * s};
    }

    static void quake(GuardPen p, double x, double y, double z, double nx, double nz, double r, double age, double t) {
        double f = y + FLOOR;
        double life = 0.9;
        double left = 1 - clamp01((age - 0.45) / 0.45);
        if (age > life) return;
        p.area(x, f, z, 0, r, nx, nz, 0, 1e9, AMBER, (age < 0.12 ? 0.75 : 0.35) * quarter(left), false);
        double on = r * smooth(age / 0.3);
        p.area(x, f + OVER, z, 0, r, nx, nz, Math.max(0, on - 1.2), on, AMBER_LIGHT, quarter(left), false);
        for (int i = 0; i < 16; i++) {
            double[] s = spot(i + 200, r, nx, nz);
            double half = 0.5 + 0.35 * hash(i, 36);
            double high = 1 + 0.7 * hash(i, 37);
            double out = Math.min(1, clamp01((age - 0.12 * hash(i, 38)) / 0.1) * 1.1) * (1 - clamp01((age - 0.55) / 0.35));
            if (out > 0) {
                rock(p, "moves_shared2", x + s[0], y - high * (1.1 - out), z + s[1], half, high, 2 * Math.PI * hash(i, 39),
                        0.25 * (hash(i, 40) - 0.5), 300 + i);
            }
        }
        for (int i = 0; i < 150; i++) {
            double[] s = spot(i, r, nx, nz);
            double sx = x + s[0];
            double sz = z + s[1];
            double late = 0.15 * hash(i, 33);
            double since = age - late;
            if (i < 22) {
                p.flat("moves_ground", "cracks.fissure", sx, f + 2 * OVER + 0.002 * i, sz, 3.4 + 2 * hash(i, 22), i, 3, WHITE,
                        quarter(left), false);
            }
            if (since < 0) continue;
            double up = 4 + 5 * hash(i, 34);
            double h = up * since - 11 * since * since;
            double size = 0.4 + 0.7 * hash(i, 35);
            if (h > -0.2) {
                p.sprite("moves_ground", "stone.tomb", sx, y + h + size / 2, sz, size, (int) (since * 20) * (i % 2 == 0 ? 1 : -1), i, WHITE,
                        1, false);
            }
            if (i < 70) {
                p.sprite("moves_shared2", "dust", sx + 0.4, y + 0.5 + since, sz, 1.5, i % 4 * 4, (int) (since / 0.75 * 6), WHITE,
                        since < 0.75 ? 1 : 0, false);
            }
            if (i < 36) {
                p.upright("moves", "crown", sx, y, sz, 2.4 * Math.sin(Math.PI * clamp01(since / 0.35)), 0, i % 2 == 0 ? AMBER : AMBER_LIGHT,
                        since < 0.35 ? 0.75 : 0);
            }
        }
    }

    private static final int CLAY = 0xB2843E;
    private static final int CLAY_DARK = 0x5A3C1C;
    private static final int CLAY_LIGHT = 0xFFD9A0;

    static void tomb(GuardPen p, double x, double y, double z, double k, double t) {
        double in = TombAct.OUT - TombAct.HALF;
        double out = TombAct.OUT + TombAct.HALF;
        double f = y + FLOOR;
        double open = clamp01(k * 8);
        boolean lit = part(t, k > 0.6 ? 0.2 : 0.4, 0) < 0.5;
        p.ring(x, f, z, in, out * open, CLAY, 0.4, false);
        p.ring(x, f + OVER, z, in, in + (out - in) * k, CLAY_DARK, 0.6, false);
        p.ring(x, f + 2 * OVER, z, out * open - 0.19, out * open, lit ? WHITE : CLAY_LIGHT, 1, false);
        p.ring(x, f + 2 * OVER, z, in, in + 0.19, lit ? WHITE : CLAY_LIGHT, 1, false);
        for (int i = 0; i < 26; i++) {
            double every = 0.5 + 0.3 * hash(i, 61);
            double q = part(t, every, hash(i, 62));
            double a = 2 * Math.PI * hash(turn(t, every, hash(i, 62)) * 31 + i, 63);
            double m = (in + out) / 2;
            p.sprite("moves_shared2", "rock.bit", x + Math.cos(a) * m, y + 5 * (1 - q * q), z + Math.sin(a) * m, 0.25 + 0.2 * hash(i, 64),
                    i, i, WHITE, 1, false);
        }
    }

    static void tombRocks(GuardPen p, double x, double y, double z, double down) {
        for (int i = 0; i < TombAct.ROCKS; i++) {
            double fall = clamp01(down * 1.25 - 0.25 * hash(i, 66));
            double a = GuardShape.rockTurn(i);
            if (fall > 0) {
                rock(p, "moves_ground", x + Math.cos(a) * TombAct.OUT, y + 9 * (1 - fall * fall), z + Math.sin(a) * TombAct.OUT,
                        TombAct.HALF, GuardShape.rockHigh(i), a, 2.5 * (1 - fall), i);
            }
        }
    }

    static void tombGone(GuardPen p, double x, double y, double z, double age) {
        for (int i = 0; i < TombAct.ROCKS; i++) {
            double a = GuardShape.rockTurn(i);
            crumbles(p, x + Math.cos(a) * TombAct.OUT, y, z + Math.sin(a) * TombAct.OUT, TombAct.HALF, GuardShape.rockHigh(i), age, i);
        }
    }

    static void rock(GuardPen p, String sheet, double x, double y, double z, double half, double high, double yaw, double turn, long salt) {
        double low = high * 0.56;
        double top = half > 1 ? 0.74 : 0.88;
        double a = yaw + 0.3 * (hash(salt, 1) - 0.5) + turn;
        double b = yaw + 0.7 * (hash(salt, 2) - 0.5) - turn;
        p.box(sheet, "rock", x, y + low / 2, z, half, low / 2 + 0.06, half, a, 0.12 * (hash(salt, 3) - 0.5) + turn, salt * 4, WHITE);
        p.box(sheet, "rock", x, y + (low + high) / 2, z, half * top, (high - low) / 2 + 0.03, half * (top + 0.04), b,
                0.16 * (hash(salt, 4) - 0.5) - turn, salt * 4 + 1, 0xF0E4D8);
        double c = 2 * Math.PI * hash(salt, 5);
        if (half > 1) {
            double d = c + 2.4;
            p.box(sheet, "rock", x + Math.cos(d) * half * 0.6, y + high * 0.34, z + Math.sin(d) * half * 0.6, half * 0.48, high * 0.36,
                    half * 0.44, d, -0.15, salt * 4 + 3, 0xE8DACA);
            p.box(sheet, "rock", x + Math.cos(c + 1) * half * 0.2, y + high + 0.1, z + Math.sin(c + 1) * half * 0.2, half * 0.45, 0.35,
                    half * 0.5, c + 0.4, 0.2, salt * 4 + 5, WHITE);
        }
        p.box(sheet, "rock", x + Math.cos(c) * half * 0.62, y + high * 0.2, z + Math.sin(c) * half * 0.62, half * 0.5, high * 0.22,
                half * 0.5, c + 0.6, 0.2, salt * 4 + 2, 0xDCCBB8);
    }

    static void crumbles(GuardPen p, double x, double y, double z, double half, double high, double age, long salt) {
        if (age > 0.9) return;
        for (int k = 0; k < 7; k++) {
            double a = 2 * Math.PI * hash(salt, 11 + k);
            double out = half * (0.4 + 0.6 * hash(salt, 21 + k)) + age * (0.6 + hash(salt, 31 + k));
            double h = high * hash(salt, 41 + k) + 1.5 * age - 11 * age * age;
            if (h > -0.3) {
                p.sprite("moves_ground", "stone.tomb", x + Math.cos(a) * out, y + Math.max(0.2, h), z + Math.sin(a) * out,
                        half * (0.9 + 0.6 * hash(salt, 51 + k)), (int) (age * 14) + k, k, WHITE, 1, false);
            }
        }
        for (int k = 0; k < 3; k++) {
            double life = 0.5 + 0.3 * hash(salt, 61 + k);
            if (age < life) {
                p.sprite("moves_shared2", "dust", x + 2 * half * (hash(salt, 71 + k) - 0.5), y + high * (k + 0.5) / 3,
                        z + 2 * half * (hash(salt, 81 + k) - 0.5), 2 * half * (0.8 + age), k * 4, (int) (age / life * 6), WHITE, 1, false);
            }
        }
    }

    static void tombDown(GuardPen p, double x, double y, double z, double m, double age) {
        if (age > 0.8) return;
        for (int i = 0; i < 28; i++) {
            double a = 2 * Math.PI * i / 28;
            double k = age / (0.55 + 0.25 * hash(i, 65));
            double out = m + 0.7 + 1.2 * smooth(k);
            if (k < 1) {
                p.sprite("moves_shared2", "dust", x + Math.cos(a) * out, y + 0.4 + 0.4 * k, z + Math.sin(a) * out, 1.2, i % 4 * 4,
                        (int) (k * 6), WHITE, 1, false);
            }
        }
    }

    private static final int MOSS = 0x1E8424;
    private static final int MOSS_DARK = 0x125018;
    private static final int SPROUT = 0x68E050;
    private static final int SAP = 0xE8FFC0;

    static void seed(GuardPen p, double x, double y, double z, double tx, double ty, double tz, double r, double k, double t) {
        double high = 5;
        double sx = x + (tx - x) * k;
        double sy = y + (ty - y) * k + 4 * high * k * (1 - k);
        double sz = z + (tz - z) * k;
        p.ring(tx, ty + FLOOR, tz, r - 0.19, r, SPROUT, 0.75, false);
        p.ring(tx, ty + FLOOR, tz, 0, r * k, MOSS, 0.3, false);
        double up = (ty - y) + 4 * high * (1 - 2 * k);
        for (int i = 1; i < 5; i++) {
            double q = Math.max(0, k - i * 0.035);
            p.dot(x + (tx - x) * q, y + (ty - y) * q + 4 * high * q * (1 - q), z + (tz - z) * q, GuardPen.TEXEL * (5 - i),
                    i % 2 == 0 ? SPROUT : SAP, 1, true);
        }
        p.sprite("moves_shots", "seed.leech", sx, sy, sz, 0.95, p.points(tx - x, up, tz - z), 0, WHITE, 1, false);
    }

    static void vines(GuardPen p, double x, double y, double z, double r, double there, double dry, boolean feeding, long salt, double t) {
        double f = y + FLOOR;
        double wide = r * Math.min(1, pops(there)) * (1 - 0.35 * dry);
        double edge = dry > 0 ? wide : r;
        int tint = dry > 0 ? 0xC8A060 : WHITE;
        p.ring(x, f, z, 0, wide, dry > 0.3 ? 0x5A4420 : MOSS_DARK, 0.5, false);
        p.ring(x, f + OVER, z, edge - 0.25, edge, dry > 0.3 ? 0x8A7038 : feeding ? SAP : SPROUT, 1, false);
        for (int i = 0; i < 3; i++) {
            double at = wide * part(t, 3, i / 3.0) * (dry > 0 ? 0 : 1);
            if (at > 0.3) p.ring(x, f + 0.5 * OVER, z, at - 0.19, at, MOSS, 0.75, false);
        }
        int many = (int) Math.round(r * r * 2.2);
        for (int i = 0; i < many; i++) {
            double a = i * 2.39996 + salt;
            double far = wide * 0.92 * Math.sqrt((i + 0.5) / many);
            double own = clamp01(there * 1.8 - 0.8 * i / many);
            double high = (0.8 + 0.6 * hash(i + salt * 31, 71)) * (1 - 0.6 * dry);
            if (own <= 0) continue;
            p.upright("moves_shots", "vine.leech", x + Math.cos(a) * far, y, z + Math.sin(a) * far, high,
                    (int) Math.min(own * 4, part(t, 1.6, hash(i, 72)) < 0.15 ? 2 : 3), tint, 1 - 0.5 * dry);
        }
        p.upright("moves_shots", "seed.leech", x, y - 0.1, z, 0.9, 0, tint, 1);
    }

    static void feeds(GuardPen p, double x, double y, double z, double tx, double ty, double tz, double left, double t) {
        for (int i = 0; i < 15; i++) {
            double k = part(t, 1.1, i / 15.0);
            double up = 4 * 1.7 * k * (1 - k);
            double side = 0.25 * Math.sin(k * 14 + i);
            double px = x + (tx - x) * k + side * p.right[0];
            double py = y + (ty - y) * k + up;
            double pz = z + (tz - z) * k + side * p.right[2];
            if (i % 3 == 0) {
                p.sprite("moves_shots", "leaf.leech", px, py, pz, 0.6, (int) (t * 12) + i, 0, WHITE, left, false);
            } else {
                p.round(px, py, pz, 0.17, GuardPen.TEXEL, SPROUT, 0.5 * left, true);
                p.dot(px, py, pz, GuardPen.TEXEL * 3, i % 2 == 0 ? SAP : SPROUT, left, false);
            }
        }
        double pulse = part(t, 0.55, 0);
        p.sprite("moves_shots", "ring.leech", tx, ty, tz, 2.4 * (1 - pulse) + 0.6, 0, (int) (t * 10), WHITE, 0.75 * left, false);
    }

    private static final int FIRE = 0xFF3A12;
    private static final int FIRE_LIGHT = 0xFFC04A;
    private static final int FIRE_DARK = 0x8A1408;

    static void fire(GuardPen p, double x, double y, double z, double r, double warns, double t) {
        double f = y + FLOOR;
        boolean lit = warns >= 0 && part(t, warns > 0.6 ? 0.16 : 0.32, 0) < 0.5;
        p.ring(x, f, z, 0, r, FIRE_DARK, 0.5, false);
        for (int i = 0; i < 4; i++) {
            double at = r * part(t, 3.2, i / 4.0);
            if (at > 0.8) p.ring(x, f + OVER, z, at - 0.6, at, FIRE, 0.35, false);
        }
        if (warns >= 0) p.ring(x, f + 1.5 * OVER, z, 0, r * warns, FIRE_LIGHT, 0.4, false);
        p.ring(x, f + 2 * OVER, z, r - 0.25, r, lit ? WHITE : FIRE_LIGHT, 1, false);
        flames(p, x, y, z, r, 1 + Math.max(0, warns) * 0.6, 1, t);
        int n = (int) Math.ceil(2 * Math.PI * r / 0.65);
        for (int i = 0; i < n; i++) {
            double a = GOLDEN * i;
            p.upright("moves", "fire7.heat", x + Math.cos(a) * (r - 0.2), y, z + Math.sin(a) * (r - 0.2), 0.8 + 0.4 * hash(i, 81),
                    (int) (t * 12) + i * 5, WHITE, 1);
        }
        for (int i = 0; i < 10 + r * 3; i++) {
            double every = 1.2 + hash(i, 82);
            double k = part(t, every, hash(i, 83));
            long own = turn(t, every, hash(i, 83)) * 31 + i;
            double a = 2 * Math.PI * hash(own, 84);
            double far = r * Math.sqrt(hash(own, 85));
            p.dot(x + Math.cos(a) * far + 0.3 * Math.sin(t * 3 + i), y + 0.3 + 2.6 * k, z + Math.sin(a) * far,
                    GuardPen.TEXEL * (k > 0.7 ? 1.5 : 2.5), i % 2 == 0 ? FIRE_LIGHT : FIRE, 1, true);
        }
    }

    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));

    private static void flames(GuardPen p, double x, double y, double z, double r, double high, double a, double t) {
        double step = 1.35;
        int n = (int) Math.ceil(r / step);
        double gx = Math.round(x / step);
        double gz = Math.round(z / step);
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                long own = (long) (gx + i) * 7919 + (long) (gz + j) * 104729;
                double px = (gx + i + 0.7 * (hash(own, 91) - 0.5)) * step;
                double pz = (gz + j + 0.7 * (hash(own, 92) - 0.5)) * step;
                double in = r - Math.hypot(px - x, pz - z);
                if (in < 0.3) continue;
                double tall = (in < 1.8 ? 1.15 : 0.7 + 0.4 * hash(own, 93)) * Math.min(1, in / 0.8) * high;
                p.upright(hash(own, 94) < 0.3 ? "moves_beams" : "moves", hash(own, 94) < 0.3 ? "fire.over" : "fire7.heat", px, y, pz, tall,
                        (int) (t * 11) + (int) (hash(own, 95) * 8), WHITE, a);
            }
        }
    }

    static void flare(GuardPen p, double x, double y, double z, double r, double age, double t) {
        double k = clamp01(age / 1.2);
        double up = Math.sin(Math.PI * clamp01(age / 0.55));
        double f = y + FLOOR;
        p.ring(x, f, z, 0, r, age < 0.25 ? FIRE_LIGHT : FIRE_DARK, 0.6 * quarter(1 - k), false);
        if (age < 0.3) p.ring(x, f + OVER, z, r - 0.6, r, WHITE, 1, false);
        if (age < 0.55) flames(p, x, y, z, r, 1 + 2.4 * up, 1, t * 1.4);
        for (int i = 0; i < 60; i++) {
            double a = i * 2.39996;
            double far = r * Math.sqrt((i + 0.5) / 60);
            double since = age - 0.35 - 0.2 * hash(i, 86);
            if (since > 0 && since < 0.6) {
                p.sprite("moves_beams", "smoke.burn", x + Math.cos(a) * far, y + 0.6 + since * 1.5, z + Math.sin(a) * far, 1.5, i % 4 * 4,
                        (int) (since / 0.6 * 6), WHITE, 1, false);
            }
        }
    }

    private static final int ICE = 0xB4F2FF;
    private static final int SNOW = 0xFFFFFF;
    private static final int COLD = 0x63D0FF;

    static void breath(GuardPen p, double x, double y, double z, double k, double t) {
        for (int i = 0; i < 26; i++) {
            double q = part(t, 0.5 + 0.2 * hash(i, 101), hash(i, 102));
            double a = 2 * Math.PI * hash(i, 103);
            double b = Math.PI * (hash(i, 104) - 0.5);
            double out = 3.2 * (1 - q);
            p.dot(x + Math.cos(a) * Math.cos(b) * out, y + Math.sin(b) * out, z + Math.sin(a) * Math.cos(b) * out,
                    GuardPen.TEXEL * (i % 3 == 0 ? 3 : 2), i % 2 == 0 ? ICE : SNOW, 1, false);
        }
        p.sprite("moves_ice", "mist.ice", x, y, z, 0.6 + 1.2 * k, (int) (t * 6) * 4, 1, WHITE, 0.75, false);
    }

    static void wind(GuardPen p, double x, double y, double z, double r, double fx, double fz, double reach, double wx, double wz,
            double left, double t) {
        double sx = -wz;
        double sz = wx;
        int n = (int) (520 * left);
        for (int i = 0; i < n; i++) {
            boolean streak = i % 5 < 2;
            double pace = streak ? 15 + 6 * hash(i, 111) : 9 + 5 * hash(i, 111);
            double every = 2 * r / pace;
            double k = part(t, every, hash(i, 112));
            long own = turn(t, every, hash(i, 112)) * 31 + i;
            double aside = (2 * hash(own, 113) - 1) * r * 0.98;
            double half = Math.sqrt(r * r - aside * aside);
            double along = -r + 2 * r * k;
            if (Math.abs(along) > half) continue;
            double px = x + wx * along + sx * aside;
            double pz = z + wz * along + sz * aside;
            if (Math.hypot(px - fx, pz - fz) > reach) continue;
            double up = streak ? i % 5 == 0 ? 0.12 + 0.3 * hash(own, 114) : 0.6 + 4.2 * hash(own, 114) * hash(own, 115)
                    : 0.15 + 4.5 * hash(own, 114);
            double wave = 0.35 * Math.sin(t * 2.2 + own);
            if (streak && p.close(px, y + up, pz, 5)) continue;
            if (streak) {
                p.streak(px, y + up + wave * 0.4, pz, wx, 0, wz, 1 + hash(own, 116), GuardPen.TEXEL * (2 + i % 2), i % 3 == 0 ? SNOW : ICE,
                        1, false);
            } else if (i % 7 == 0) {
                p.sprite("moves_ice", "chip.ice", px + sx * wave, y + up, pz + sz * wave, 0.4, (int) (t * 8 + i) * 4, i, WHITE, 1, false);
            } else {
                p.sprite("moves", "grain", px + sx * wave, y + up, pz + sz * wave, GuardPen.TEXEL * (3 + i % 3), i % 4 * 4, i,
                        i % 3 == 0 ? ICE : SNOW, 1, false);
            }
        }
        for (int i = 0; i < 46 * left; i++) {
            double every = 2.4 + hash(i, 121);
            double k = part(t, every, hash(i, 122));
            long own = turn(t, every, hash(i, 122)) * 31 + i;
            double a = 2 * Math.PI * hash(own, 123);
            double far = r * 0.92 * Math.sqrt(hash(own, 124));
            double px = x + Math.cos(a) * far + wx * 4 * (k - 0.5);
            double pz = z + Math.sin(a) * far + wz * 4 * (k - 0.5);
            if (Math.hypot(px - fx, pz - fz) > reach || Math.hypot(px - x, pz - z) > r) continue;
            p.sprite("moves_ice", "mist.ice", px, y + 0.35, pz, 1.5, i % 4 * 4, k < 0.2 ? 3 : k < 0.75 ? 1 : 3 + (int) ((k - 0.75) * 12),
                    WHITE, 0.5, false);
        }
        if (reach < 2 * r) {
            for (int i = 0; i < 48; i++) {
                double a = 2 * Math.PI * i / 48;
                double px = fx + Math.cos(a) * reach;
                double pz = fz + Math.sin(a) * reach;
                if (Math.hypot(px - x, pz - z) < r) {
                    p.sprite("moves_ice", "mist.ice", px, y + 0.5 + 0.3 * hash(i, 125), pz, 1.7, i % 4 * 4, (int) (t * 8 + i) % 3, WHITE, 1,
                            false);
                }
            }
        }
    }

    static void frost(GuardPen p, double x, double y, double z, double there, double going, long salt, double t) {
        double r = 0.95 * pops(there) * (0.4 + 0.6 * going);
        p.quarters("moves_ice", "frost", x, y + FLOOR + 4 * OVER, z, 1.25 * r, 0, WHITE, 1, false);
        for (int i = 0; i < 7; i++) {
            double a = 2 * Math.PI * (i + 0.5 * hash(i, 131)) / 7;
            double out = 0.42 + 0.16 * hash(i, 132);
            p.upright("moves_ice", "spire.ice", x + Math.cos(a) * out, y, z + Math.sin(a) * out, (0.3 + 0.28 * hash(i, 133)) * r, i, WHITE,
                    1);
        }
        for (int i = 0; i < 6; i++) {
            double k = part(t, 1.3, i / 6.0);
            double a = 2 * Math.PI * hash(turn(t, 1.3, i / 6.0) * 31 + i + salt, 134);
            p.dot(x + Math.cos(a) * 0.6, y + 0.1 + 0.9 * k, z + Math.sin(a) * 0.6, GuardPen.TEXEL * (k > 0.6 ? 1 : 2),
                    i % 2 == 0 ? COLD : SNOW, going, false);
        }
    }
}
