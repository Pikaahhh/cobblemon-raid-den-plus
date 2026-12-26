package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.quarter;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

/** Draws the acts of ActsMind. */
final class MindFx {
    private static final int WHITE = 0xFFFFFF;
    private static final double FLOOR = 0.05;
    private static final double OVER = 0.012;
    private static final double TEXEL = GuardPen.TEXEL;

    private MindFx() {
    }

    private static double hash(long a, long b) {
        return MaxMoveFx.hash(a, b);
    }

    private static double part(double t, double every, double late) {
        double on = t / every + late;
        return on - Math.floor(on);
    }

    private static long turn(double t, double every, double late) {
        return (long) Math.floor(t / every + late);
    }

    private static void hoop(GuardPen p, double x, double y, double z, double r, double high, int rgb, double a) {
        if (r < 0.1 || a < 0.02) return;
        int n = Math.max(12, (int) Math.round(2 * Math.PI * r / 0.35));
        for (int i = 0; i < n; i++) {
            double b = 2 * Math.PI * i / n;
            double c = 2 * Math.PI * (i + 1) / n;
            p.panel(x + Math.cos(b) * r, z + Math.sin(b) * r, x + Math.cos(c) * r, z + Math.sin(c) * r, y, high, rgb, a, false);
        }
    }

    private static void rising(GuardPen p, double x, double y, double z, double r, double high, int n, double every, double t, double a,
            int... rgb) {
        for (int i = 0; i < n; i++) {
            double own = every * (0.8 + 0.4 * hash(i, 1));
            double k = part(t, own, hash(i, 2));
            double b = 2 * Math.PI * hash(turn(t, own, hash(i, 2)) * 31 + i, 3);
            double out = r * (0.85 + 0.35 * hash(i, 4));
            p.dot(x + Math.cos(b) * out, y + high * k, z + Math.sin(b) * out, TEXEL * (k > 0.7 ? 2 : 3), rgb[i % rgb.length],
                    k > 0.85 ? 0.5 * a : a, false);
        }
    }

    private static final int BRAWN = 0xFF4545;
    private static final int BRAWN_LIGHT = 0xFF8C54;
    private static final int BRAWN_DEEP = 0x9E1A1A;
    private static final int CALM = 0xC8A4FF;
    private static final int CALM_LIGHT = 0xDCC4FF;
    private static final int CALM_DEEP = 0x5A3AA8;

    static void bulk(GuardPen p, double x, double y, double z, double w, double h, double age, double left, double t) {
        double r = Math.max(0.9, w * 0.62) + 0.3;
        double a = quarter(left);
        if (a <= 0) return;
        for (int burst = 0; burst < 2; burst++) {
            double k = (age - 0.05 - 0.28 * burst) / 0.42;
            if (k < 0 || k > 1) continue;
            double out = r * (1 + 1.3 * smooth(k));
            p.ring(x, y + FLOOR + OVER, z, out - 0.25, out, BRAWN_LIGHT, quarter(1 - k), false);
            hoop(p, x, y + h * 0.45, z, out * 0.8, 0.1875, BRAWN, quarter(1 - k));
            for (int side = -1; side <= 1; side += 2) {
                double off = side * (w * 0.55 + 0.5 + 0.5 * k);
                double up = h * (0.72 + 0.1 * burst);
                p.sprite("moves_auras", "flex.bulk", x + p.right[0] * off, y + up, z + p.right[2] * off, 1.3 + 0.35 * burst,
                        side > 0 ? 3 : 13, 0, WHITE, k > 0.75 ? 0.5 : 1, false);
            }
            for (int i = 0; i < 8; i++) {
                double b = 2 * Math.PI * i / 8;
                p.sprite("moves_auras", "puff.bulk", x + Math.cos(b) * out, y + 0.35, z + Math.sin(b) * out, 0.8, 0, (int) (k * 6), WHITE,
                        1, false);
            }
        }
        p.ring(x, y + FLOOR, z, r - 0.19, r, BRAWN_DEEP, 0.75 * a, false);
        for (int i = 0; i < 2; i++) {
            double k = part(t, 2.2, i / 2.0);
            hoop(p, x, y + h * 0.95 * k, z, r * (1 - 0.15 * k), 0.125, i == 0 ? BRAWN : BRAWN_LIGHT,
                    a * (k < 0.15 || k > 0.8 ? 0.25 : 0.5));
        }
        rising(p, x, y, z, r, h * 0.8, 12, 1.1, t, a, BRAWN, BRAWN_LIGHT, 0xFF2A2A);
    }

    static void calm(GuardPen p, double x, double y, double z, double w, double h, double age, double left, double t) {
        double r = Math.max(0.9, w * 0.62) + 0.45;
        double a = quarter(left);
        if (a <= 0) return;
        if (age < 1.1) {
            for (int i = 0; i < 3; i++) {
                double k = (age - 0.18 * i) / 0.7;
                if (k > 0 && k < 1) {
                    p.ring(x, y + FLOOR + OVER, z, r + 2.6 * (1 - smooth(k)) - 0.19, r + 2.6 * (1 - smooth(k)),
                            i % 2 == 0 ? CALM_LIGHT : WHITE, 0.25 + quarter(k) * 0.75, false);
                }
            }
        }
        p.ring(x, y + FLOOR, z, r - 0.19, r, CALM_DEEP, 0.75 * a, false);
        for (int i = 0; i < 2; i++) {
            double k = part(t, 3, i / 2.0);
            hoop(p, x, y + h * (0.95 - 0.9 * k), z, r * (0.85 + 0.15 * k), 0.125, i == 0 ? CALM : CALM_LIGHT,
                    a * (k < 0.15 || k > 0.85 ? 0.25 : 0.5));
        }
        for (int i = 0; i < 6; i++) {
            double b = 2 * Math.PI * i / 6 + t * 0.9;
            double up = h * (0.5 + 0.12 * Math.sin(t * 1.4 + i * 2));
            p.sprite("moves_auras", "bead.calm", x + Math.cos(b) * r, y + up, z + Math.sin(b) * r, 0.32, 0, 0, WHITE, a, false);
        }
    }

    private static final int SEES = 0x3C6CFF;
    private static final int SEES_LIGHT = 0x8CCBFF;

    static void watches(GuardPen p, double x, double y, double z, double w, double h, int left, double age, double t) {
        double r = Math.max(0.9, w * 0.62) + 0.3;
        double in = clamp01(age / 0.25);
        p.ring(x, y + FLOOR, z, r * in - 0.19, r * in, SEES, 0.75, false);
        for (int i = 0; i < 8; i++) {
            if ((i + (int) (t * 5)) % 4 != 0) {
                double b = 2 * Math.PI * i / 8;
                double c = b + 0.5;
                p.panel(x + Math.cos(b) * r, z + Math.sin(b) * r, x + Math.cos(c) * r, z + Math.sin(c) * r, y + 0.08, 0.1875, SEES_LIGHT,
                        0.5, false);
            }
        }
        for (int i = 0; i < left; i++) {
            double b = 2 * Math.PI * i / Math.max(1, left) + t * 1.6;
            double out = Math.max(0.7, w * 0.45) + 0.2;
            p.sprite("moves_auras", "glint.detect", x + Math.cos(b) * out, y + h + 0.35, z + Math.sin(b) * out, 0.9, 0, (int) (t * 8) + i,
                    WHITE, 1, false);
        }
        if (age < 0.5) {
            p.sprite("moves_auras", "glint.detect", x, y + h * 0.85, z, 2 * Math.sin(Math.PI * age / 0.5), 0, 1, WHITE, 1, false);
        }
    }

    static void slips(GuardPen p, double x, double y, double z, double w, double h, double sx, double sz, double far, double age) {
        double k = age / 0.45;
        if (k >= 1) return;
        for (int i = 0; i < 9; i++) {
            double up = h * (0.1 + 0.85 * hash(i, 11));
            double out = far * smooth(k * 1.6) * (0.7 + 0.5 * hash(i, 12));
            double side = w * (hash(i, 13) - 0.5);
            p.streak(x + sx * out - sz * side, y + up, z + sz * out + sx * side, sx, 0, sz, far * (0.9 - 0.6 * k), TEXEL * (2 + i % 2),
                    i % 3 == 0 ? WHITE : i % 3 == 1 ? SEES_LIGHT : SEES, 1 - k, false);
        }
        p.sprite("moves", "star", x, y + h * 0.55, z, 2.4 * (1 - k), 0, 0, SEES_LIGHT, 1, true);
        p.ring(x, y + FLOOR + OVER, z, w * 0.5 + 1.2 * k - 0.125, w * 0.5 + 1.2 * k, SEES_LIGHT, quarter(1 - k), false);
    }

    private static final int[] GONE = {0x968CFF, 0xCD4BFF, 0x7D28FF};

    static void ready(GuardPen p, double x, double y, double z, double w, double h, double age, double t) {
        double r = Math.max(0.9, w * 0.62) + 0.3;
        double in = quarter(clamp01(age / 0.3));
        p.ring(x, y + FLOOR, z, r - 0.25, r, GONE[2], in, false);
        for (int i = 0; i < 4; i++) {
            double k = part(t, 1.3, i / 4.0);
            hoop(p, x, y + h * k, z, r, 0.125, GONE[i % 3], in * (k > 0.8 ? 0.5 : 1));
        }
        for (int i = 0; i < 10; i++) {
            double k = part(t, 1, i / 10.0);
            double b = i * 2.4 + t;
            p.sprite("moves_auras2", "bit.tele", x + Math.cos(b) * (r + 0.15), y + h * k, z + Math.sin(b) * (r + 0.15), 0.3, 0, 0, WHITE,
                    in, false);
        }
    }

    static void rests(GuardPen p, double x, double y, double z, double w, double k) {
        double r = Math.max(0.9, w * 0.62) + 0.3;
        p.ring(x, y + FLOOR, z, 0, r * k, GONE[2], 0.5, false);
        p.ring(x, y + FLOOR + OVER, z, r - 0.125, r, GONE[0], 0.5, false);
    }

    static void slit(GuardPen p, double x, double y, double z, double h, boolean comes, double age) {
        double k = age / 0.45;
        if (k >= 1) return;
        double open = comes ? smooth(clamp01(k * 2)) : 1 - smooth(clamp01(k * 1.6));
        if (k < 0.65) p.upright("moves_auras2", "slit.tele", x, y, z, h * (0.4 + 0.8 * open), 0, WHITE, 1);
        for (int i = 0; i < 30; i++) {
            double b = 2 * Math.PI * hash(i, 21);
            double out = (comes ? 1.8 * (1 - smooth(k)) : 0.3 + 1.6 * smooth(k)) * (0.5 + 0.8 * hash(i, 22));
            p.sprite("moves_auras2", "bit.tele", x + Math.cos(b) * out, y + h * hash(i, 23) + 0.6 * k, z + Math.sin(b) * out, 0.32, 0, 0,
                    WHITE, k > 0.75 ? 0.5 : 1, false);
        }
        for (int i = 0; i < 2; i++) {
            double out = 0.6 + (2.6 - 0.8 * i) * (comes ? 1 - k : k);
            p.ring(x, y + FLOOR + OVER * i, z, out - 0.19, out, GONE[i], quarter(1 - k), false);
        }
    }

    private static final int[] PASTEL = {0xFF6A84, 0xFFB3A8, 0xFFF0A0, 0x70F090, 0x58D0FF, 0xB484FF};

    static void star(GuardPen p, double x, double y, double z, double wide, double t) {
        p.sprite("moves", "corona", x, y, z, wide * 2.2, 0, 0, 0xE0A020, 0.5, true);
        p.sprite("moves_auras2", "star.wish", x, y, z, wide * (part(t, 1.6, 0) < 0.15 ? 1.1 : 1), 0, 0, WHITE, 1, false);
        for (int i = 0; i < 3; i++) {
            double k = part(t, 1.2, i / 3.0);
            double b = 2 * Math.PI * hash(turn(t, 1.2, i / 3.0) * 31 + i, 31);
            double out = wide * (0.7 + 0.4 * hash(i, 32));
            p.sprite("moves", "star", x + p.right[0] * Math.cos(b) * out, y + Math.sin(b) * out, z + p.right[2] * Math.cos(b) * out,
                    0.6 * Math.sin(Math.PI * k), 0, 0, PASTEL[(i + 2) % 6], 1, true);
        }
        for (int i = 0; i < 6; i++) {
            double k = part(t, 1.8, i / 6.0);
            double b = 2 * Math.PI * hash(turn(t, 1.8, i / 6.0) * 31 + i, 33);
            p.dot(x + Math.cos(b) * wide * 0.35, y - wide * 0.4 - 0.9 * k, z + Math.sin(b) * wide * 0.35, TEXEL * (k > 0.6 ? 2 : 3),
                    PASTEL[i], k > 0.8 ? 0.5 : 1, false);
        }
    }

    static void starTrail(GuardPen p, double x, double y, double z, double up, double t) {
        for (int i = 0; i < 12; i++) {
            double k = (i + part(t, 0.1, 0)) / 12;
            p.dot(x + 0.25 * (hash(i, 34) - 0.5), y + 0.4 + up * k, z + 0.25 * (hash(i, 35) - 0.5), TEXEL * (k > 0.5 ? 2 : 4),
                    PASTEL[i % 6], 1 - 0.75 * k, false);
        }
    }

    static void healed(GuardPen p, double x, double y, double z, double w, double h, double age, double lasts, double t) {
        double r = Math.max(0.9, w * 0.62) + 0.4;
        double left = clamp01((lasts - age) / 0.4);
        if (left <= 0) return;
        if (age < 0.6) {
            for (int i = 0; i < 2; i++) {
                double k = clamp01((age - 0.12 * i) / 0.48);
                double out = r * (0.5 + 1.6 * smooth(k));
                p.ring(x, y + FLOOR + OVER * i, z, out - 0.25, out, i == 0 ? 0xFFE4A0 : PASTEL[3], quarter(1 - k), false);
            }
        }
        if (age < 0.3) p.sprite("moves", "burst", x, y + h * 0.7, z, 5, 0, 0, 0xFFE4A0, 1 - age / 0.3, true);
        p.ring(x, y + FLOOR, z, 0, r, PASTEL[3], 0.25 * quarter(left), false);
        rising(p, x, y, z, r * 0.8, h, 26, 0.9, t, quarter(left), PASTEL[3], WHITE, PASTEL[2], PASTEL[4]);
        for (int i = 0; i < 7; i++) {
            double k = part(t, 0.8, i / 7.0);
            double b = 2 * Math.PI * hash(turn(t, 0.8, i / 7.0) * 31 + i, 36);
            p.sprite("moves", "star", x + Math.cos(b) * r * 0.7, y + h * (0.2 + 0.8 * hash(turn(t, 0.8, i / 7.0) + i, 37)),
                    z + Math.sin(b) * r * 0.7, 0.9 * Math.sin(Math.PI * k), 0, 0, PASTEL[3], left, true);
        }
    }

    private static final int ROSE = 0xFF5C9E;
    private static final int ROSE_LIGHT = 0xFFC8DC;
    private static final int ROSE_DEEP = 0xB81E62;

    private static void under(GuardPen p, double x, double y, double z, double r, int rgb, int light, double a) {
        p.ring(x, y + FLOOR, z, 0, r, rgb, 0.35 * a, false);
        p.ring(x, y + FLOOR + OVER, z, r - 0.125, r, light, 0.75 * a, false);
    }

    static void kiss(GuardPen p, double x, double y, double z, double k, double t) {
        for (int i = 0; i < 6; i++) {
            double q = part(t, 0.5, i / 6.0);
            double b = 2 * Math.PI * i / 6 + t * 3;
            double out = 1.4 * (1 - q);
            p.sprite("moves_marks", "heart.charm", x + p.right[0] * Math.cos(b) * out, y + Math.sin(b) * out,
                    z + p.right[2] * Math.cos(b) * out, 0.35 + 0.2 * q, 0, 0, WHITE, q < 0.2 ? 0.5 : 1, false);
        }
        p.sprite("moves_marks", "heart.charm", x, y, z, 0.5 + 0.9 * k, 0, 0, WHITE, 1, false);
    }

    static void heart(GuardPen p, double x, double y, double z, double dx, double dz, double floor, double r, double going, double t) {
        double beat = part(t, 0.7, 0);
        double size = 2 * r * (beat < 0.12 ? 1.12 : 1) * (0.5 + 0.5 * going);
        double a = quarter(going);
        under(p, x, floor, z, r, ROSE_DEEP, ROSE_LIGHT, a);
        p.sprite("moves", "corona", x, y, z, size * 1.9, 0, 0, ROSE_DEEP, 0.5 * a, true);
        p.sprite("moves_marks", "heart.charm", x, y + 0.08 * Math.sin(t * 4), z, size, 0, 0, WHITE, a, false);
        for (int i = 0; i < 6; i++) {
            double k = part(t, 0.9, i / 6.0);
            long own = turn(t, 0.9, i / 6.0) * 31 + i;
            p.sprite("moves_marks", "heart.charm", x - dx * 0.9 * k + 0.5 * (hash(own, 41) - 0.5),
                    y + 0.5 * (hash(own, 42) - 0.5) + 0.3 * k, z - dz * 0.9 * k + 0.5 * (hash(own, 43) - 0.5), 0.45 * (1 - 0.6 * k), 0, 0,
                    WHITE, a * (k > 0.7 ? 0.5 : 1), false);
        }
    }

    static void heartGone(GuardPen p, double x, double y, double z, boolean met, double age) {
        double k = age / 0.6;
        if (k >= 1) return;
        if (met) {
            p.sprite("moves_auras", "ring", x, y, z, 0.8 + 2.4 * smooth(k), 0, 0, ROSE, quarter(1 - k), false);
            p.sprite("moves", "star", x, y, z, 2.6 * (1 - k), 0, 0, ROSE_LIGHT, 1, true);
        }
        int n = met ? 12 : 6;
        for (int i = 0; i < n; i++) {
            double b = 2 * Math.PI * i / n;
            double out = (met ? 1.7 : 0.7) * smooth(k);
            p.sprite("moves_marks", "heart.charm", x + p.right[0] * Math.cos(b) * out, y + Math.sin(b) * out + 0.3 * k,
                    z + p.right[2] * Math.cos(b) * out, 0.5 * (1 - 0.5 * k), 0, 0, WHITE, k > 0.7 ? 0.5 : 1, false);
        }
    }

    static void charmed(GuardPen p, double x, double y, double z, double h, double left, double t) {
        for (int i = 0; i < 3; i++) {
            double k = part(t, 2.1, i / 3.0);
            double b = 2 * Math.PI * hash(turn(t, 2.1, i / 3.0) * 31 + i, 44);
            p.sprite("moves_marks", "heart.charm", x + Math.cos(b) * 0.45, y + h * 0.6 + 0.9 * k, z + Math.sin(b) * 0.45, 0.3, 0, 0, WHITE,
                    (k > 0.8 || k < 0.1 ? 0.5 : 1) * quarter(left), false);
        }
    }

    private static final int[] GHOST = {0x6A44FF, 0xFF7A54, 0xFF1C58};
    private static final int[] GHOST_LIGHT = {0xB8A4FF, 0xFFC8CA, 0xFF9C98};

    private static void lights(GuardPen p, double x, double y, double z, double round, double size, double a, double t) {
        for (int i = 0; i < 3; i++) {
            double b = 2 * Math.PI * i / 3 + t * 4.2;
            double c = Math.cos(b) * round;
            double s = Math.sin(b) * round;
            for (int j = 4; j > 0; j--) {
                double e = b - j * 0.22;
                p.sprite("moves_balls", "orb.wisp", x + p.right[0] * Math.cos(e) * round, y + Math.sin(e) * round,
                        z + p.right[2] * Math.cos(e) * round, size * (1 - j * 0.15), 0, (int) (t * 10) + i, GHOST[i], a * (1 - 0.2 * j),
                        false);
            }
            p.sprite("moves", "corona", x + p.right[0] * c, y + s, z + p.right[2] * c, size * 2.6, 0, 0, GHOST[i], 0.75 * a, true);
            p.sprite("moves_balls", "orb.wisp", x + p.right[0] * c, y + s, z + p.right[2] * c, size, 0, (int) (t * 10) + i, GHOST_LIGHT[i],
                    a, false);
        }
    }

    static void gathers(GuardPen p, double x, double y, double z, double k, double t) {
        lights(p, x, y, z, 1.6 - 1.2 * smooth(k), 0.3 + 0.3 * k, 1, t);
    }

    static void light(GuardPen p, double x, double y, double z, double dx, double dz, double floor, double r, double going, double t) {
        double a = quarter(going);
        under(p, x, floor, z, r, GHOST[0], GHOST_LIGHT[0], a);
        lights(p, x, y, z, r * 0.52, 0.62, a, t);
        for (int i = 0; i < 9; i++) {
            double k = part(t, 1, i / 9.0);
            long own = turn(t, 1, i / 9.0) * 31 + i;
            p.dot(x - dx * k + 0.7 * (hash(own, 51) - 0.5), y + 0.7 * (hash(own, 52) - 0.5), z - dz * k + 0.7 * (hash(own, 53) - 0.5),
                    TEXEL * (k > 0.6 ? 2 : 3), GHOST_LIGHT[i % 3], a * (k > 0.7 ? 0.5 : 1), false);
        }
    }

    static void lightGone(GuardPen p, double x, double y, double z, boolean met, double age) {
        double k = age / 0.5;
        if (k >= 1) return;
        for (int i = 0; i < 3; i++) {
            if (met) {
                p.sprite("moves_auras", "ring", x, y, z, 0.6 + (1.4 + 0.7 * i) * smooth(k), 0, 0, GHOST[i], quarter(1 - k), false);
            }
        }
        for (int i = 0; i < 18; i++) {
            double b = i * 2.4;
            double out = (met ? 1.6 : 0.6) * smooth(k) * (0.5 + 0.5 * hash(i, 54));
            p.dot(x + p.right[0] * Math.cos(b) * out, y + Math.sin(b) * out, z + p.right[2] * Math.cos(b) * out, TEXEL * 3,
                    GHOST_LIGHT[i % 3], k > 0.7 ? 0.5 : 1, false);
        }
    }

    static void muddled(GuardPen p, double x, double y, double z, double w, double h, double left, double t) {
        double r = Math.max(0.42, w * 0.4);
        for (int i = 0; i < 3; i++) {
            double b = 2 * Math.PI * i / 3 + t * 3;
            for (int j = 3; j > 0; j--) {
                p.dot(x + Math.cos(b - j * 0.25) * r, y + h + 0.22, z + Math.sin(b - j * 0.25) * r, TEXEL * 2, GHOST[i],
                        quarter(left) * (1 - 0.25 * j), false);
            }
            p.sprite("moves_balls", "orb.wisp", x + Math.cos(b) * r, y + h + 0.22, z + Math.sin(b) * r, 0.28, 0, (int) (t * 10) + i,
                    GHOST_LIGHT[i], quarter(left), false);
        }
    }

    private static final int SOUL = 0x12A4D0;
    private static final int SOUL_LIGHT = 0x62E8F4;

    static void wispForms(GuardPen p, double x, double y, double z, double k, double t) {
        p.sprite("moves", "corona", x, y, z, 1.5 + 2 * k, 0, 0, SOUL, 0.5, true);
        p.sprite("moves_balls", "wisp.soul", x, y, z, 0.5 + 1.3 * smooth(k), 0, (int) (t * 12), WHITE, 1, false);
        for (int i = 0; i < 10; i++) {
            double q = part(t, 0.55, i / 10.0);
            double b = i * 2.4;
            double out = 1.5 * (1 - q);
            p.dot(x + p.right[0] * Math.cos(b) * out, y + Math.sin(b) * out, z + p.right[2] * Math.cos(b) * out, TEXEL * 3,
                    i % 2 == 0 ? SOUL : SOUL_LIGHT, 1, false);
        }
    }

    static void wisp(GuardPen p, double x, double y, double z, double dx, double dz, double floor, double r, double t) {
        under(p, x, floor, z, r, SOUL, SOUL_LIGHT, 1);
        for (int i = 6; i > 0; i--) {
            double back = i * 0.035;
            p.sprite("moves_balls", "wisp.soul", x - dx * back, y + 0.04 * i, z - dz * back, 1.5 - 0.17 * i, 0, (int) (t * 12) + i, WHITE,
                    i > 4 ? 0.5 : i > 2 ? 0.75 : 1, false);
        }
        p.sprite("moves", "corona", x, y, z, 3, 0, 0, SOUL, 0.75, true);
        p.sprite("moves_balls", "wisp.soul", x, y, z, 1.9, 0, (int) (t * 12), WHITE, 1, false);
    }

    static void wispGone(GuardPen p, double x, double y, double z, boolean met, double age) {
        double k = age / 0.5;
        if (k >= 1) return;
        if (met) p.sprite("moves", "burst", x, y, z, 4, 0, 0, SOUL, 1 - k, true);
        for (int i = 0; i < 9; i++) {
            double b = 2 * Math.PI * i / 9;
            double out = (met ? 1.3 : 0.5) * smooth(k);
            p.sprite("moves_balls", "wisp.soul", x + Math.cos(b) * out, y - 0.4 + 0.5 * k, z + Math.sin(b) * out, 0.8 * (1 - 0.6 * k), 0,
                    (int) (k * 8) + i, WHITE, k > 0.7 ? 0.5 : 1, false);
        }
    }

    static void burns(GuardPen p, double x, double y, double z, double h, double left, double t) {
        for (int i = 0; i < 7; i++) {
            double b = 2 * Math.PI * i / 7 + 0.4 * hash(i, 61);
            double out = 0.42;
            p.upright("moves_balls", "wisp.soul", x + Math.cos(b) * out, y, z + Math.sin(b) * out,
                    (0.55 + 0.3 * hash(i, 62)) * (0.4 + 0.6 * quarter(left)), (int) (t * 12) + i * 3, WHITE, 1);
        }
        for (int i = 0; i < 4; i++) {
            double k = part(t, 0.9, i / 4.0);
            double b = 2 * Math.PI * hash(turn(t, 0.9, i / 4.0) * 31 + i, 63);
            p.sprite("moves_balls", "wisp.soul", x + Math.cos(b) * 0.35, y + h * (0.3 + 0.8 * k), z + Math.sin(b) * 0.35,
                    0.4 * (1 - 0.5 * k), 0, (int) (t * 12) + i, WHITE, left > 0.1 ? 1 : 0.5, false);
        }
    }

    private static final int TRANCE = 0xC21EEB;
    private static final int TRANCE_LIGHT = 0xFFC0FF;
    private static final int TRANCE_DEEP = 0x4A0C78;

    static void gaze(GuardPen p, double x, double y, double z, double wx, double wz, double h, boolean set, double k, double t) {
        double far = GazeAct.FAR;
        double side = Math.toRadians(GazeAct.SIDE);
        double f = y + FLOOR;
        boolean lit = set && part(t, k > 0.6 ? 0.16 : 0.32, 0) < 0.5;
        p.wedge(x, f, z, 0, far, wx, wz, side, TRANCE_DEEP, 0.5, false);
        if (set) p.wedge(x, f + OVER, z, 0, far * k, wx, wz, side, TRANCE, 0.35, false);
        for (int i = 0; i < 5; i++) {
            double at = far * part(t, 1.8, i / 5.0);
            p.wedge(x, f + 2 * OVER, z, Math.max(0, at - 0.5), at, wx, wz, side, i % 2 == 0 ? TRANCE : TRANCE_LIGHT, 0.5, false);
        }
        p.wedge(x, f + 3 * OVER, z, far - 0.375, far, wx, wz, side, lit ? WHITE : TRANCE_LIGHT, 1, false);
        for (int edge = -1; edge <= 1; edge += 2) {
            double c = Math.cos(edge * side);
            double s = Math.sin(edge * side);
            double ex = wx * c - wz * s;
            double ez = wx * s + wz * c;
            for (double at = 1.2; at < far; at += 0.5) {
                p.plate(x + ex * at, f + 3 * OVER, z + ez * at, 0.125, lit ? WHITE : TRANCE_LIGHT, 1, false);
            }
        }
        eyes(p, x + wx * 0.6, y + h * 0.8, z + wz * 0.6, wx, wz, t);
    }

    private static void eyes(GuardPen p, double x, double y, double z, double wx, double wz, double t) {
        for (int i = 0; i < 4; i++) {
            double k = part(t, 1.2, i / 4.0);
            p.sprite("moves_auras", "ring", x + wx * 5 * k, y - 0.6 * k, z + wz * 5 * k, 0.5 + 2.2 * k, 0, 0,
                    i % 2 == 0 ? TRANCE : TRANCE_LIGHT, k > 0.75 ? 0.5 : 1, false);
        }
        p.sprite("moves", "star", x, y, z, 1.5 + 0.4 * Math.sin(t * 9), 0, 0, TRANCE_LIGHT, 1, true);
    }

    static void commands(GuardPen p, double x, double y, double z, double wx, double wz, double h, double t) {
        eyes(p, x + wx * 0.6, y + h * 0.8, z + wz * 0.6, wx, wz, t * 0.7);
    }

    static void gazed(GuardPen p, double x, double y, double z, double wx, double wz, double age) {
        double k = age / 0.4;
        if (k < 1) {
            p.wedge(x, y + FLOOR, z, 0, GazeAct.FAR, wx, wz, Math.toRadians(GazeAct.SIDE), k < 0.3 ? TRANCE_LIGHT : TRANCE,
                    0.75 * quarter(1 - k), false);
        }
    }

    static void held(GuardPen p, double x, double y, double z, double w, double h, double left, double t) {
        double r = Math.max(0.5, w * 0.6);
        for (int i = 0; i < 3; i++) {
            double k = part(t, 1.1, i / 3.0);
            hoop(p, x, y + (h + 0.35) * (1 - k), z, r + 0.12, 0.125, i % 2 == 0 ? TRANCE : TRANCE_LIGHT,
                    quarter(left) * (k > 0.8 ? 0.5 : 0.75));
        }
        for (int i = 0; i < 2; i++) {
            double k = part(t, 0.9, i / 2.0);
            p.sprite("moves_auras", "ring", x, y + h + 0.55, z, 0.9 * (1 - k) + 0.15, 0, 0, i == 0 ? TRANCE : TRANCE_LIGHT, quarter(left),
                    false);
        }
    }

    static void balks(GuardPen p, double x, double y, double z, double w, double age) {
        double k = age / 0.6;
        if (k >= 1) return;
        for (int i = 0; i < 10; i++) {
            double b = 2 * Math.PI * i / 10;
            double out = (w * 0.5 + 0.2) + 0.9 * smooth(k);
            p.dot(x + Math.cos(b) * out, y + 0.4 - 0.7 * k * k, z + Math.sin(b) * out, TEXEL * 3, i % 2 == 0 ? TRANCE : TRANCE_LIGHT,
                    k > 0.6 ? 0.5 : 1, false);
        }
        p.sprite("moves_auras", "ring", x, y + 0.3, z, w + 0.4 + 0.8 * k, 0, 0, TRANCE_LIGHT, quarter(1 - k), false);
    }

    private static final int GLEAM = 0xFF90D0;
    private static final int GLEAM_LIGHT = 0xFFE4F4;
    private static final int[] SHEEN = {0xFF5CDC, 0x7A6CFF, 0xFFFFFF, 0x8AF0FF};

    static void gleams(GuardPen p, double x, double y, double z, double cx, double cz, double floor, double r, double k, double t) {
        double wide = 0.5 + 2.1 * smooth(k);
        double quick = 1 + 2 * k;
        p.sprite("moves", "corona", x, y, z, wide * 2.6, 0, 0, GLEAM, 0.5 + 0.25 * quarter(k), true);
        for (int i = 0; i < 12; i++) {
            double b = 2 * Math.PI * i / 12 + Math.floor(t * 6) * 0.13;
            double c = Math.cos(b);
            double s = Math.sin(b);
            double out = wide * (0.7 + 0.25 * (i % 2));
            if (i < 3 + 9 * k) {
                p.sprite("moves", "ray", x + (p.right[0] * c + p.up[0] * s) * out, y + (p.right[1] * c + p.up[1] * s) * out,
                        z + (p.right[2] * c + p.up[2] * s) * out, wide * 1.1,
                        p.points(p.right[0] * c + p.up[0] * s, p.right[1] * c + p.up[1] * s, p.right[2] * c + p.up[2] * s), 0, SHEEN[i % 4],
                        0.75, true);
            }
        }
        p.sprite("moves", "orb.gleam", x, y, z, wide, 0, (int) (t * 10), WHITE, 1, false);
        for (int i = 0; i < 40; i++) {
            double every = 0.9 / quick + 0.3 * hash(i, 71);
            double q = part(t, every, hash(i, 72));
            double b = 2 * Math.PI * hash(turn(t, every, hash(i, 72)) * 31 + i, 73);
            double e = Math.PI * (hash(i, 74) - 0.4);
            double out = 5 * (1 - q * q);
            if (i > 14 + 26 * k) break;
            p.dot(x + Math.cos(b) * Math.cos(e) * out, Math.max(floor + 0.1, y + Math.sin(e) * out), z + Math.sin(b) * Math.cos(e) * out,
                    TEXEL * (i % 3 == 0 ? 4 : 3), SHEEN[i % 4], 1, true);
        }
        if (k > 0.35) p.ring(cx, floor + FLOOR, cz, 0, r, GLEAM, k > 0.7 ? 0.5 : 0.25, false);
    }

    static void flash(GuardPen p, double x, double y, double z, double cx, double cz, double floor, double r, double age, double t) {
        double k = age / 1.1;
        if (k >= 1) return;
        if (age < 0.35) p.sprite("moves", "burst", x, y, z, 12, 0, 0, GLEAM_LIGHT, 1 - age / 0.35, true);
        p.ring(cx, floor + FLOOR, cz, 0, r, GLEAM_LIGHT, 0.75 * quarter(1 - k), false);
        for (int i = 0; i < 28; i++) {
            double b = 2 * Math.PI * i / 28;
            double at = 1.6 + 2.2 * smooth(k);
            p.upright("moves", "aurora", x + Math.cos(b) * at, floor, z + Math.sin(b) * at, 2.6 * (1 - 0.5 * k), (int) (t * 12) + i, WHITE,
                    quarter(1 - k));
        }
        for (int i = 0; i < 46; i++) {
            double b = i * 2.4;
            double at = r * 0.9 * Math.sqrt((i + 0.5) / 46);
            double since = age - 0.35 * at / r;
            if (since > 0 && since < 0.6) {
                p.sprite("moves", "star", cx + Math.cos(b) * at, floor + 0.5 + 2.5 * hash(i, 75), cz + Math.sin(b) * at,
                        1.4 * Math.sin(Math.PI * since / 0.6), 0, 0, SHEEN[i % 4], 1, true);
            }
        }
    }

    private static final int MIND = 0xB04CFF;
    private static final int MIND_LIGHT = 0xFFD8FF;
    private static final int MIND_DEEP = 0x3A10A0;
    private static final int MIND_HOT = 0xFF12D0;

    static void mindRing(GuardPen p, double x, double y, double z, double r, double k, double t) {
        double f = y + FLOOR;
        p.ring(x, f, z, 0, r, MIND_DEEP, 0.4, false);
        p.ring(x, f + OVER, z, 0, r * k, MIND, 0.3, false);
        for (int i = 0; i < 3; i++) {
            double at = r * (1 - part(t, 1.7, i / 3.0));
            if (at > 0.6) {
                p.quarters("moves_bosses", "ring.mind", x, f + 2 * OVER, z, at, (int) (t * 8), WHITE, at > r * 0.85 ? 0.5 : 0.75, false);
            }
        }
        int n = 26;
        for (int i = 0; i < n; i++) {
            double b = 2 * Math.PI * i / n;
            p.upright("moves_bosses", "fire7.mind", x + Math.cos(b) * r, y, z + Math.sin(b) * r, 0.7 + 0.7 * k * (0.6 + 0.4 * hash(i, 81)),
                    (int) (t * 12) + i * 3, WHITE, 1);
        }
        rising(p, x, y, z, r * 0.6, 2.4, 24, 1.3, t, 1, MIND_HOT, MIND, 0x6C6CFF, MIND_LIGHT);
    }

    static void mindShut(GuardPen p, double x, double y, double z, double r, double age) {
        double k = age / 0.5;
        if (k >= 1) return;
        for (int i = 0; i < 3; i++) {
            p.quarters("moves_bosses", "hoop.mind", x, y + FLOOR + OVER * i, z, r * (1 - 0.8 * smooth(k)) * (1 - 0.18 * i), 0, WHITE,
                    quarter(1 - k), false);
        }
        for (int i = 0; i < 30; i++) {
            double b = i * 2.4;
            double out = r * Math.sqrt((i + 0.5) / 30);
            p.upright("moves_bosses", "fire7.mind", x + Math.cos(b) * out, y, z + Math.sin(b) * out, 1.7 * (1 - k), (int) (k * 8) + i,
                    WHITE, 1);
        }
    }

    static void grip(GuardPen p, double x, double y, double z, double w, double h, double floor, double t) {
        double r = Math.max(0.6, w * 0.8);
        for (int i = 0; i < 4; i++) {
            double k = part(t, 0.8, i / 4.0);
            hoop(p, x, y + h * k, z, r + 0.15 * Math.sin(Math.PI * k), 0.125, i % 2 == 0 ? MIND : MIND_LIGHT, k > 0.8 ? 0.5 : 0.75);
        }
        p.sprite("moves", "corona", x, y + h / 2, z, 3.2, 0, 0, MIND, 0.5, true);
        p.ring(x, floor + FLOOR, z, 0, 0.9, MIND_HOT, 0.35, false);
        p.ring(x, floor + FLOOR + OVER, z, 0.77, 0.9, MIND_LIGHT, 1, false);
        for (int i = 0; i < 14; i++) {
            double k = part(t, 0.7, i / 14.0);
            double b = i * 2.4 + t * 2;
            p.dot(x + Math.cos(b) * r, floor + (y + h - floor) * k, z + Math.sin(b) * r, TEXEL * 3,
                    i % 3 == 0 ? MIND_HOT : i % 3 == 1 ? MIND : MIND_LIGHT, 1, false);
        }
    }

    static void slam(GuardPen p, double x, double y, double z, double age) {
        double k = age / 0.8;
        if (k >= 1) return;
        p.flat("moves_ground", "cracks.fissure", x, y + FLOOR, z, 4, 0, 3, WHITE, quarter(1 - k), false);
        for (int i = 0; i < 2; i++) {
            double out = (3.6 - i) * smooth(clamp01(k * 1.6));
            if (k < 0.65) {
                p.quarters("moves_bosses", "hoop.mind", x, y + FLOOR + OVER * (i + 1), z, Math.max(0.3, out), 0, WHITE,
                        quarter(1 - k * 1.4), false);
            }
        }
        if (age < 0.25) p.sprite("moves", "burst", x, y + 0.6, z, 4.5, 0, 0, MIND_HOT, 1 - age / 0.25, true);
        for (int i = 0; i < 16; i++) {
            double b = 2 * Math.PI * i / 16;
            double v = 2.5 + 3 * hash(i, 82);
            double up = 5 + 3 * hash(i, 83);
            double high = up * age - 12 * age * age;
            if (high > -0.1) {
                p.sprite("moves_shared2", "rock.bit", x + Math.cos(b) * v * age, y + 0.1 + high, z + Math.sin(b) * v * age, 0.4, i, i,
                        WHITE, 1, false);
            }
            if (i % 2 == 0) {
                p.sprite("moves_shared2", "dust", x + Math.cos(b) * (0.6 + 1.4 * k), y + 0.35 + 0.3 * k, z + Math.sin(b) * (0.6 + 1.4 * k),
                        1.1, 0, (int) (k * 6), WHITE, 1, false);
            }
        }
    }

    private static final int ICE = 0x86D4FF;
    private static final int ICE_LIGHT = 0xDCF6FF;
    private static final int ICE_DEEP = 0x3C8CD8;

    static void breath(GuardPen p, double mx, double my, double mz, double x, double y, double z, double wx, double wz, double far,
            double k, boolean set, double t) {
        for (int i = 0; i < 24; i++) {
            double q = part(t, 0.55 + 0.2 * hash(i, 91), hash(i, 92));
            double b = 2 * Math.PI * hash(i, 93);
            double e = Math.PI * (hash(i, 94) - 0.5);
            double out = 3 * (1 - q);
            p.dot(mx + Math.cos(b) * Math.cos(e) * out, my + Math.sin(e) * out, mz + Math.sin(b) * Math.cos(e) * out,
                    TEXEL * (i % 3 == 0 ? 4 : 3), i % 2 == 0 ? ICE : WHITE, 1, false);
        }
        p.sprite("moves_ice", "mist.ice", mx, my, mz, 0.6 + 1.3 * k, (int) (t * 6) * 4, 1, WHITE, 0.75, false);
        if (!set) return;
        for (int i = 0; i < 60; i++) {
            double on = far * (i + 0.5) / 60;
            double side = FreezeAct.WIDE * 0.85 * (2 * hash(i, 95) - 1);
            if (on > far * k) break;
            double px = x + wx * on - wz * side;
            double pz = z + wz * on + wx * side;
            p.sprite("moves_ice", "mist.ice", px, y + 0.3, pz, 0.9, i % 4 * 4, (int) (t * 5 + i) % 3, WHITE, 0.5, false);
            if (i % 2 == 0) p.upright("moves_ice", "spire.ice", px, y, pz, 0.35, i, WHITE, 1);
        }
    }

    static void cold(GuardPen p, double x, double y, double z, double wx, double wz, double far, double age, double t) {
        double life = 0.9;
        if (age > life) return;
        for (int i = 0; i < 90; i++) {
            double on = far * (i + 0.5) / 90;
            double side = FreezeAct.WIDE * (2 * hash(i, 96) - 1);
            double since = age - 0.15 * on / far;
            double px = x + wx * on - wz * side;
            double pz = z + wz * on + wx * side;
            if (since < 0) continue;
            double grown = clamp01(since / 0.1) * clamp01((life - age) / 0.2);
            p.upright("moves_ice", "spire.ice", px, y, pz, (0.9 + 1.3 * hash(i, 97)) * grown, i, WHITE, 1);
            if (i % 5 == 0) {
                p.flat("moves_ice", "frost", px, y + FLOOR + 0.002 * i / 5, pz, 2.6, i, 0, WHITE,
                        0.75 * quarter(clamp01((life - age) / 0.3)), false);
            }
            if (i % 3 == 0 && since < 0.5) {
                p.sprite("moves_ice", "mist.ice", px, y + 0.7 + 1.4 * since, pz, 1.6, i % 4 * 4, (int) (since * 12), WHITE,
                        since > 0.35 ? 0.5 : 0.75, false);
            }
            if (i % 2 == 0 && since < 0.35) {
                p.streak(px + wx * 3 * since, y + 0.4 + 1.6 * hash(i, 98), pz + wz * 3 * since, wx, 0, wz, 2.4, TEXEL * 2,
                        i % 4 == 0 ? WHITE : ICE, 1, false);
            }
        }
    }

    static void ice(GuardPen p, double x, double y, double z, double w, double h, double age, double k, double t) {
        double half = w / 2 + 0.28;
        double grown = clamp01(age / 0.12);
        double ex = p.eye[0] - x;
        double ez = p.eye[2] - z;
        double n = Math.max(1e-6, Math.hypot(ex, ez));
        double c = ex / n;
        double s = ez / n;
        sheet(p, x - c * half, z - s * half, -s, c, y, half * 1.2, (h + 0.45) * grown, 0.75, 0, 3);
        sheet(p, x + c * half, z + s * half, -s, c, y, half, (h + 0.2) * grown, 0.5, k, 7);
        for (int i = 0; i < 9; i++) {
            double b = 2 * Math.PI * i / 9;
            p.upright("moves_ice", "spire.ice", x + Math.cos(b) * (half + 0.3), y, z + Math.sin(b) * (half + 0.3),
                    (0.5 + 0.5 * hash(i, 104)) * clamp01(age / 0.12), i, WHITE, 1);
        }
        for (int i = 0; i < 6; i++) {
            double q = part(t, 1.4, i / 6.0);
            double b = i * 2.4;
            p.dot(x + Math.cos(b) * (half + 0.2), y + h * (1 - q), z + Math.sin(b) * (half + 0.2), TEXEL * 2, ICE_LIGHT, 0.75, false);
        }
    }

    private static void sheet(GuardPen p, double fx, double fz, double ax, double az, double y, double half, double high, double a,
            double k, long salt) {
        int many = Math.max(4, (int) Math.round(2 * half / 0.125));
        for (int i = 0; i < many; i++) {
            double at = (i + 0.5) / many;
            double one = 1 - Math.abs(at - 0.36) * 1.15;
            double two = 0.86 - Math.abs(at - 0.78) * 1.6;
            double top = Math.round(high * Math.min(1, Math.max(one, two) - 0.06 * hash(i, salt)) / TEXEL) * TEXEL;
            double from = -half + i * 0.125;
            if (top <= 0.125) continue;
            face(p, fx, fz, ax, az, from, from + 0.125, y, top, i < 2 ? ICE_LIGHT : i >= many - 2 ? ICE_DEEP : ICE, a);
            face(p, fx, fz, ax, az, from, from + 0.125, y + top, 0.0625, WHITE, 1);
            if (hash(i, salt + 1) > 0.55) {
                face(p, fx, fz, ax, az, from, from + 0.0625, y + top * (0.2 + 0.5 * hash(i, salt + 2)), 0.3125, WHITE, 0.75);
            }
        }
        double on = 0;
        for (int i = 0; i < (int) (k * 9) - 2; i++) {
            on = Math.max(-half + 0.2, Math.min(half - 0.3, on + (hash(i, salt + 3) > 0.5 ? 0.125 : -0.125)));
            face(p, fx, fz, ax, az, on, on + 0.0625, y + high * (0.12 + 0.1 * i), high * 0.1, WHITE, 1);
        }
    }

    private static void face(GuardPen p, double fx, double fz, double ax, double az, double from, double to, double y, double high, int rgb,
            double a) {
        p.panel(fx + ax * from, fz + az * from, fx + ax * to, fz + az * to, y, high, rgb, a, false);
    }

    static void breaks(GuardPen p, double x, double y, double z, double h, double age, double t) {
        double k = age / 0.9;
        if (k >= 1) return;
        if (age < 0.25) p.sprite("moves", "burst", x, y + h / 2, z, 5, 0, 0, ICE, 1 - age / 0.25, true);
        if (age < 0.5) {
            p.ring(x, y + FLOOR, z, 3 * smooth(age / 0.5) - 0.25, 3 * smooth(age / 0.5), ICE_LIGHT, quarter(1 - age / 0.5), false);
        }
        for (int i = 0; i < 40; i++) {
            double b = i * 2.4;
            double v = 2 + 4 * hash(i, 105);
            double up = 1.5 + 5 * hash(i, 106);
            double high = h * hash(i, 107) + up * age - 11 * age * age;
            if (high > 0) {
                p.sprite("moves_ice", "chip.ice", x + Math.cos(b) * v * age, y + high, z + Math.sin(b) * v * age,
                        0.45 + 0.35 * hash(i, 108), (int) (t * 10 + i) * 4, i, WHITE, 1, false);
            }
        }
        for (int i = 0; i < 9; i++) {
            double b = 2 * Math.PI * i / 9;
            double out = 0.5 + 1.5 * smooth(k);
            p.sprite("moves_ice", "mist.ice", x + Math.cos(b) * out, y + 0.6 + 0.5 * k, z + Math.sin(b) * out, 1.2, i % 4 * 4,
                    (int) (k * 6), WHITE, k > 0.6 ? 0.5 : 1, false);
        }
    }
}
