package dev.raiddenplus.megafight;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.quarter;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.megafight.GuardFx.FLOOR;
import static dev.raiddenplus.megafight.GuardFx.OVER;
import static dev.raiddenplus.megafight.GuardFx.WHITE;
import static dev.raiddenplus.megafight.GuardFx.hash;
import static dev.raiddenplus.megafight.GuardFx.part;
import static dev.raiddenplus.megafight.GuardFx.pops;
import static dev.raiddenplus.megafight.GuardFx.turn;

/** Draws the acts of ActsArea. */
final class FieldFx {
    private static final double TEXEL = GuardPen.TEXEL;

    private FieldFx() {
    }

    private static boolean lit(double k, double t) {
        return part(t, k > 0.65 ? 0.2 : 0.4, 0) < 0.5;
    }

    private static void spot(GuardPen p, double x, double y, double z, double r, double k, double t, int dark, int main) {
        double f = y + FLOOR;
        p.ring(x, f, z, 0, r, dark, 0.3, false);
        p.ring(x, f + OVER, z, 0, r * k, main, 0.45, false);
        p.ring(x, f + 2 * OVER, z, r - 0.2, r, lit(k, t) ? WHITE : main, 1, false);
    }

    private static final int CLAY = 0xB2843E;
    private static final int CLAY_DARK = 0x5A3C1C;
    private static final int MUD = 0x6A4320;
    private static final int MUD_DARK = 0x3C2410;
    private static final int FOAM = 0xC79A62;
    private static final int SAND = 0xFFE9B8;

    static void rocks(GuardPen p, double x, double y, double z, double arena, double turn, double k, double down, double t) {
        for (int i = 0; i < FieldShape.ROCKS; i++) {
            double a = FieldShape.rockTurn(i, turn);
            double out = FieldShape.rockOut(i, arena);
            double rx = x + Math.cos(a) * out;
            double rz = z + Math.sin(a) * out;
            if (k < 1) spot(p, rx, y, rz, FieldShape.ROCK + 0.4, k, t, CLAY_DARK, CLAY);
            double fall = clamp01(down * 1.2 - 0.2 * hash(i, 201));
            if (fall > 0) {
                GuardFx.rock(p, "moves_shared2", rx, y + 12 * (1 - fall * fall), rz, FieldShape.ROCK, FieldShape.ROCK_HIGH, 0,
                        2 * (1 - fall), 40 + i);
            }
            if (k < 1 && k > 0.3) {
                for (int j = 0; j < 3; j++) {
                    double q = part(t, 0.5 + 0.2 * hash(i * 9 + j, 202), hash(i * 9 + j, 203));
                    p.sprite("moves_shared2", "rock.bit", rx + 2 * hash(i * 9 + j, 204) - 1, y + 5 * (1 - q * q),
                            rz + 2 * hash(i * 9 + j, 205) - 1, 0.35, i, j, WHITE, 1, false);
                }
            }
        }
    }

    static void rocksLand(GuardPen p, double x, double y, double z, double arena, double turn, double age) {
        if (age > 0.8) return;
        for (int i = 0; i < FieldShape.ROCKS; i++) {
            for (int j = 0; j < 9; j++) {
                double a = FieldShape.rockTurn(i, turn);
                double out = FieldShape.rockOut(i, arena);
                double b = 2 * Math.PI * j / 9;
                double k = age / (0.55 + 0.25 * hash(i * 9 + j, 206));
                double o = FieldShape.ROCK + 0.3 + 1.2 * smooth(k);
                if (k < 1) {
                    p.sprite("moves_shared2", "dust", x + Math.cos(a) * out + Math.cos(b) * o, y + 0.5 + 0.5 * k,
                            z + Math.sin(a) * out + Math.sin(b) * o, 1.5, j % 4 * 4, (int) (k * 6), WHITE, 1, false);
                }
            }
        }
    }

    static void rocksGone(GuardPen p, double x, double y, double z, double arena, double turn, double age) {
        for (int i = 0; i < FieldShape.ROCKS; i++) {
            double a = FieldShape.rockTurn(i, turn);
            double out = FieldShape.rockOut(i, arena);
            for (int j = 0; j < 3; j++) {
                double b = 2 * Math.PI * j / 3 + i;
                GuardFx.crumbles(p, x + Math.cos(a) * out + 0.75 * Math.cos(b), y, z + Math.sin(a) * out + 0.75 * Math.sin(b), 0.75,
                        FieldShape.ROCK_HIGH, age, 40 + i * 3L + j);
            }
        }
    }

    private static GuardPen.Hole[] dry(double x, double z, double arena, double turn, boolean edges) {
        GuardPen.Hole[] out = new GuardPen.Hole[FieldShape.ROCKS * (edges ? 3 : 1)];
        double end = FieldShape.ROCK + FieldShape.DRY;
        for (int i = 0, n = 0; i < FieldShape.ROCKS; i++) {
            double a = FieldShape.rockTurn(i, turn);
            double c = Math.cos(a);
            double s = Math.sin(a);
            double r = FieldShape.rockOut(i, arena);
            double h0 = FieldShape.dryHalf(0);
            double h1 = FieldShape.dryHalf(end);
            double ax = x + c * r - s * h0;
            double az = z + s * r + c * h0;
            double bx = x + c * (r + end) - s * h1;
            double bz = z + s * (r + end) + c * h1;
            double cx = x + c * (r + end) + s * h1;
            double cz = z + s * (r + end) - c * h1;
            double dx = x + c * r + s * h0;
            double dz = z + s * r - c * h0;
            if (edges) {
                out[n++] = GuardPen.strip(ax, az, bx, bz, 0.25);
                out[n++] = GuardPen.strip(bx, bz, cx, cz, 0.25);
                out[n++] = GuardPen.strip(cx, cz, dx, dz, 0.25);
            } else {
                out[n++] = GuardPen.patch(ax, az, bx, bz, cx, cz, dx, dz);
            }
        }
        return out;
    }

    static void waterComes(GuardPen p, double x, double y, double z, double arena, double turn, double w, double k, double t) {
        double f = y + FLOOR;
        GuardPen.Hole[] dry = dry(x, z, arena, turn, false);
        GuardPen.Hole[] edges = dry(x, z, arena, turn, true);
        p.open(x, f, z, 0, arena, dry, false, MUD_DARK, 0.35, false);
        p.open(x, f + OVER, z, 0, arena * k, dry, false, MUD, 0.45, false);
        p.open(x, f + OVER, z, 0, arena, dry, true, SAND, 0.3, false);
        p.open(x, f + 2 * OVER, z, 0, arena, edges, true, lit(k, t) ? WHITE : SAND, 1, false);
        double r = w * 0.6 + 0.6 + 1.6 * k;
        p.ring(x, f + 3 * OVER, z, 0, r, MUD, 0.75, false);
        p.ring(x, f + 4 * OVER, z, r - 0.25, r, FOAM, 1, false);
        for (int i = 0; i < 14; i++) {
            double q = part(t, 0.5, hash(i, 211));
            double a = 2 * Math.PI * hash(turn(t, 0.5, hash(i, 211)) * 31 + i, 212);
            p.sprite("moves_water", "splash.mud", x + Math.cos(a) * r, y + 0.5, z + Math.sin(a) * r, 0.8 + 0.8 * k, 0, (int) (q * 8), WHITE,
                    1, false);
        }
    }

    private static final double WAVE = 81 * TEXEL;
    private static final double WAVE_HIGH = 38 * TEXEL;
    private static final double SPACED = 7.5;
    private static final int STRIPS = 4;
    private static final int CRESTS = 3;
    private static final double RIPPLE = 0.36;
    private static final double CLOSE = 0.92;

    private static void front(GuardPen p, double x, double y, double z, double arena, double turn, double at, double t, double stands) {
        int many = CRESTS;
        int born = 0;
        double room = 2 * Math.PI * at / many;
        for (; room > WAVE * CLOSE; room /= 2, born++) {
            many *= 2;
        }
        double up = born == 0 ? 1 : Math.min(1, (2 * room - WAVE * CLOSE) / (WAVE * 0.3));
        double start = Math.min(1, (at - 1.5) / 2);
        for (int i = 0; i < many; i++) {
            int level = i == 0 ? 0 : Math.max(0, born - Integer.numberOfTrailingZeros(i));
            double out = at + 0.12 * level;
            double high = stands * Math.min(start, level == born ? up : 1);
            double middle = 2 * Math.PI * i / many;
            double wide = WAVE / STRIPS;
            long own = Math.round(1000.0 * i / many);
            for (int j = 0; j < STRIPS; j++) {
                double b = middle + (j + 0.5 - STRIPS / 2.0) * wide / out;
                double c = Math.cos(b);
                double s = Math.sin(b);
                double half = wide / 2 * 1.02;
                if (FieldShape.dry(c * out, s * out, arena, turn, 0.1)) continue;
                boolean ahead = (p.eye[0] - x - c * out) * c + (p.eye[2] - z - s * out) * s > 0;
                int part = ahead ? STRIPS - 1 - j : j;
                p.across("moves_water", ahead ? "mud.front" : "mud.back", x + c * out, y - WAVE_HIGH * (1 - high), z + s * out,
                        (ahead ? s : -s) * half, (ahead ? -c : c) * half, part / (double) STRIPS, (part + 1.0) / STRIPS, WAVE_HIGH,
                        (int) (t * 8) + (int) (own % 7), WHITE, 1);
            }
        }
    }

    static void flood(GuardPen p, double x, double y, double z, double arena, double turn, double front, double left, double t) {
        double f = y + FLOOR;
        double r = Math.min(front, arena);
        double a = quarter(left);
        double flows = MuddyWaterAct.FLOWS * 20;
        GuardPen.Hole[] dry = dry(x, z, arena, turn, false);
        p.open(x, f, z, 0, r, dry, false, MUD, 0.85 * a, false);
        for (int i = 0; i < 9; i++) {
            double at = arena * part(t, arena / flows, i / 9.0);
            if (at < r && at > 0.6) {
                p.open(x, f + OVER, z, at - 0.6, at, dry, false, i % 3 == 0 ? FOAM : MUD_DARK, 0.5 * a, false);
            }
        }
        p.open(x, f + 2 * OVER, z, 0, r, dry(x, z, arena, turn, true), true, FOAM, a, false);
        for (double at = left < 1 ? 0 : front; at > 2.5; at -= SPACED) {
            if (at > arena) continue;
            front(p, x, y, z, arena, turn, at, t, at == front ? 1 : RIPPLE);
        }
        for (int i = 0; i < FieldShape.ROCKS; i++) {
            double b = FieldShape.rockTurn(i, turn);
            double out = FieldShape.rockOut(i, arena) - FieldShape.ROCK - 0.2;
            double c = Math.cos(b);
            double s = Math.sin(b);
            if (out > front || left < 1) continue;
            for (int j = 0; j < 4; j++) {
                double q = part(t, 0.55, j * 0.25);
                double aside = 3 * hash(turn(t, 0.55, j * 0.25) * 31 + i * 7L + j, 213) - 1.5;
                p.sprite("moves_water", "splash.mud", x + c * out - s * aside, y + 0.7 + q, z + s * out + c * aside, 1.7, 0, (int) (q * 8),
                        WHITE, 1, false);
            }
        }
    }

    private static final int ICE = 0xB4F2FF;
    private static final int COLD = 0x63D0FF;
    private static final int SAFE = 0x7CF0A4;
    private static final int SAFE_LIGHT = 0xD2FFDC;

    static void blizzard(GuardPen p, double x, double y, double z, double arena, double fx, double fz, double r, double nx, double nz,
            double next, double there, double t) {
        double f = y + FLOOR;
        GuardPen.Hole[] free = {GuardPen.disc(fx, fz, r)};
        if (there > 0) {
            p.open(x, f, z, 0, arena, free, false, COLD, 0.3 * quarter(there), false);
            for (int i = 0; i < 6; i++) {
                double at = arena * part(t, 3.4, i / 6.0);
                if (at > 0.8) p.open(x, f + OVER, z, at - 0.8, at, free, false, ICE, 0.35 * quarter(there), false);
            }
        }
        p.ring(fx, f + 2 * OVER, fz, r - 0.3, r, SAFE, 1, false);
        if (next >= 0) {
            if (next < 1 && r * next > 0.3) p.ring(nx, f + 3 * OVER, nz, r * next - 0.19, r * next, SAFE_LIGHT, 1, false);
            p.ring(nx, f + 4 * OVER, nz, r - 0.4, r, lit(next, t) ? SAFE_LIGHT : SAFE, 1, false);
        }
        if (there <= 0) return;
        int n = (int) (2 * Math.PI * r / 1.1);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n + 0.15 * Math.sin(t * 2 + i);
            double out = r + 0.6 + 0.5 * hash(i, 221);
            double px = fx + Math.cos(a) * out;
            double pz = fz + Math.sin(a) * out;
            if (Math.hypot(px - x, pz - z) < arena) {
                p.sprite("moves_ice", "mist.ice", px, y + 0.4 + 0.5 * hash(i, 222), pz, 1.5, i % 4 * 4, i % 2, WHITE, 0.75 * there, false);
            }
        }
        double wx = 0.8;
        double wz = -0.6;
        double sx = 0.6;
        double sz = 0.8;
        for (int i = 0; i < 640 * there; i++) {
            boolean streak = i % 5 < 2;
            double pace = streak ? 16 + 6 * hash(i, 223) : 9 + 5 * hash(i, 223);
            double every = 2 * arena / pace;
            double k = part(t, every, hash(i, 224));
            long own = turn(t, every, hash(i, 224)) * 31 + i;
            double aside = (2 * hash(own, 225) - 1) * arena * 0.98;
            double half = Math.sqrt(arena * arena - aside * aside);
            double along = -arena + 2 * arena * k;
            if (Math.abs(along) > half) continue;
            double px = x + wx * along + sx * aside;
            double pz = z + wz * along + sz * aside;
            double up = 0.15 + 4.6 * hash(own, 226) * (streak ? hash(own, 227) : 1);
            if (Math.hypot(px - fx, pz - fz) < r + 0.3) continue;
            if (streak && p.close(px, y + up, pz, 5)) continue;
            if (streak) {
                p.streak(px, y + up, pz, wx, 0, wz, 1 + hash(own, 228), TEXEL * (2 + i % 2), i % 3 == 0 ? WHITE : ICE, 1, false);
            } else if (i % 6 == 0) {
                p.sprite("moves_ice", "chip.ice", px, y + up, pz, 0.45, (int) (t * 8 + i) * 4, i, WHITE, 1, false);
            } else {
                p.sprite("moves", "grain", px, y + up, pz, TEXEL * (3 + i % 3), i % 4 * 4, i, i % 3 == 0 ? ICE : WHITE, 1, false);
            }
        }
        for (int i = 0; i < 90 * there; i++) {
            double every = 2 + hash(i, 229);
            double k = part(t, every, hash(i, 230));
            long own = turn(t, every, hash(i, 230)) * 31 + i;
            double a = 2 * Math.PI * hash(own, 231);
            double far = arena * 0.95 * Math.sqrt(hash(own, 232));
            double px = x + Math.cos(a) * far + wx * 5 * (k - 0.5);
            double pz = z + Math.sin(a) * far + wz * 5 * (k - 0.5);
            if (Math.hypot(px - fx, pz - fz) > r + 0.8 && Math.hypot(px - x, pz - z) < arena) {
                p.sprite("moves_ice", "mist.ice", px, y + 0.4, pz, 1.7, i % 4 * 4, k < 0.2 ? 3 : k < 0.75 ? 1 : 3 + (int) ((k - 0.75) * 12),
                        WHITE, 0.5, false);
            }
        }
    }

    private static final double ICICLE = 5;
    private static final double SUNK = 0.9;

    static void icicleComes(GuardPen p, double x, double y, double z, double r, double k, double down, long salt, double t) {
        spot(p, x, y, z, r, k, t, 0x1E4A78, COLD);
        for (int i = 0; i < 3; i++) {
            double q = part(t, 0.45, hash(salt * 7 + i, 241));
            p.sprite("moves_ice", "chip.ice", x + 1.6 * hash(salt * 7 + i, 242) - 0.8, y + 6 * (1 - q * q),
                    z + 1.6 * hash(salt * 7 + i, 243) - 0.8, 0.35, i * 4, i, WHITE, 1, false);
        }
        if (down > 0) {
            p.hanging("moves_ice", "icicle", x, y - SUNK + 14 * (1 - down), z, ICICLE, (int) (salt & 1), WHITE, 1);
        }
    }

    static void icicle(GuardPen p, double x, double y, double z, double age, long salt) {
        p.hanging("moves_ice", "icicle", x, y - SUNK, z, ICICLE, (int) (salt & 1), WHITE, 1);
        for (int i = 0; i < 9; i++) {
            double b = 2 * Math.PI * (i + 0.6 * hash(salt * 9 + i, 255)) / 9;
            double out = i % 3 == 0 ? 0.75 : 0.95;
            p.upright("moves_ice", "spire.ice", x + Math.cos(b) * out, y, z + Math.sin(b) * out,
                    (i % 3 == 0 ? 1.3 : 0.9) * (0.8 + 0.4 * hash(salt * 9 + i, 256)) * pops(age * 6), i, WHITE, 1);
        }
        if (age > 0.6) return;
        double k = age / 0.6;
        p.ring(x, y + FLOOR, z, Math.max(0, IcicleAct.WIDE * smooth(k * 2) - 0.4), IcicleAct.WIDE * smooth(k * 2), WHITE, quarter(1 - k),
                false);
        p.sprite("moves", "burst", x, y + 1, z, 4, 0, 0, COLD, 1 - clamp01(age / 0.25), true);
        for (int i = 0; i < 10; i++) {
            double b = 2 * Math.PI * i / 10;
            double out = 1 + 1.6 * smooth(k);
            if (i % 2 == 0) {
                p.sprite("moves_ice", "mist.ice", x + Math.cos(b) * out, y + 0.4, z + Math.sin(b) * out, 1.4, i * 4, (int) (k * 6), WHITE,
                        1, false);
            } else {
                p.sprite("moves_ice", "shard.ice", x + Math.cos(b) * out, y + 0.4 + 3 * k - 4 * k * k, z + Math.sin(b) * out, 0.5,
                        (int) (age * 16) + i, i, WHITE, k < 0.8 ? 1 : 0, false);
            }
        }
    }

    static void icicleBreaks(GuardPen p, double x, double y, double z, double age, long salt) {
        if (age > 0.8) return;
        for (int i = 0; i < 12; i++) {
            double a = 2 * Math.PI * hash(salt * 13 + i, 257);
            double out = 0.4 + age * (1 + 1.5 * hash(salt * 13 + i, 258));
            double h = 3.4 * hash(salt * 13 + i, 259) + 1.5 * age - 11 * age * age;
            if (h > -0.3) {
                p.sprite("moves_ice", "shard.ice", x + Math.cos(a) * out, y + Math.max(0.2, h), z + Math.sin(a) * out,
                        0.6 + 0.5 * hash(salt * 13 + i, 260), (int) (age * 14) + i, i, WHITE, 1, false);
            }
        }
        for (int i = 0; i < 4 && age < 0.5; i++) {
            p.sprite("moves_ice", "mist.ice", x + hash(salt + i, 261) - 0.5, y + 0.5 + i * 0.8, z + hash(salt + i, 262) - 0.5, 1.6, i * 4,
                    (int) (age * 12), WHITE, 1, false);
        }
    }

    private static final int POISON = 0xB04AE0;
    private static final int POISON_DARK = 0x4A1664;
    private static final int POISON_LIGHT = 0xF0A8FF;
    private static final int STEEL = 0xD8DCEC;
    private static final int STEEL_DARK = 0x3A3848;
    private static final int STEEL_LIGHT = 0xFFFFFF;

    static void spikesFly(GuardPen p, double x, double y, double z, double tx, double ty, double tz, double r, boolean toxic, double k,
            long salt, double t) {
        spot(p, tx, ty, tz, r, k, t, toxic ? POISON_DARK : STEEL_DARK, toxic ? POISON : STEEL);
        for (int i = 0; i < 9; i++) {
            double a = i * 2.39996 + salt;
            double out = r * 0.9 * Math.sqrt((i + 0.5) / 9);
            double q = clamp01(k * 1.12 - 0.12 * hash(i + salt * 31, 271));
            double ex = tx + Math.cos(a) * out;
            double ez = tz + Math.sin(a) * out;
            p.sprite("moves_ground", toxic ? "spike.toxic" : "spike.iron", x + (ex - x) * q, y + (ty - y) * q + 20 * q * (1 - q),
                    z + (ez - z) * q, 0.9, q < 1 ? (int) (t * 14) + i : 0, 0, WHITE, 1, false);
        }
    }

    static void spikes(GuardPen p, double x, double y, double z, double r, boolean toxic, double there, double going, long salt, double t) {
        double f = y + FLOOR;
        double wide = r * (0.6 + 0.4 * clamp01(there * 3)) * (1 - 0.6 * going);
        int main = toxic ? POISON : STEEL;
        int dark = toxic ? POISON_DARK : STEEL_DARK;
        int light = toxic ? POISON_LIGHT : STEEL_LIGHT;
        p.ring(x, f, z, 0, wide, dark, 0.6, false);
        p.ring(x, f + OVER, z, wide - 0.3, wide, main, 1, false);
        if (toxic) {
            for (int i = 0; i < 3; i++) {
                double at = wide * part(t, 2.6, i / 3.0);
                if (at > 0.4) p.ring(x, f + 0.5 * OVER, z, at - 0.25, at, main, 0.4, false);
            }
        }
        int n = (int) Math.round(r * r * 3.6);
        for (int i = 0; i < n; i++) {
            double a = i * 2.39996 + salt;
            double out = wide * 0.93 * Math.sqrt((i + 0.5) / n);
            double size = (toxic ? 0.85 : 1.05) * (0.8 + 0.4 * hash(i + salt * 31, 272)) * pops(there * 1.5) * (1 - going);
            if (size > 0.2) {
                p.upright("moves_ground", toxic ? "spike.toxic" : "spike.iron", x + Math.cos(a) * out, y, z + Math.sin(a) * out, size, 0,
                        WHITE, 1);
            }
        }
        for (int i = 0; i < (toxic ? 14 : 5); i++) {
            double every = 1 + 0.5 * hash(i, 273);
            double k = part(t, every, hash(i, 274));
            long own = turn(t, every, hash(i, 274)) * 31 + i + salt * 977;
            double a = 2 * Math.PI * hash(own, 275);
            double out = wide * Math.sqrt(hash(own, 276));
            if (toxic) {
                p.round(x + Math.cos(a) * out, y + 0.2 + 1.3 * k, z + Math.sin(a) * out, 0.1 + 0.08 * hash(own, 277), TEXEL,
                        i % 2 == 0 ? POISON : POISON_LIGHT, k < 0.8 ? 0.75 : 0.5, false);
            } else {
                p.sprite("moves", "star", x + Math.cos(a) * out, y + 0.7, z + Math.sin(a) * out, 0.9 * Math.sin(Math.PI * clamp01(k * 4)),
                        0, 0, light, k < 0.25 ? 1 : 0, true);
            }
        }
    }

    static void poisoned(GuardPen p, double x, double y, double z, double h, double left, double t) {
        for (int i = 0; i < 9; i++) {
            double k = part(t, 1.2, i / 9.0);
            long own = turn(t, 1.2, i / 9.0) * 31 + i;
            double a = 2 * Math.PI * hash(own, 281);
            p.round(x + 0.5 * Math.cos(a), y + 0.2 + h * k, z + 0.5 * Math.sin(a), 0.07 + 0.06 * hash(own, 282), TEXEL,
                    i % 3 == 0 ? POISON_LIGHT : POISON, left * (k < 0.8 ? 1 : 0.5), false);
        }
    }

    private static final int VOLT = 0xFFD42A;
    private static final int VOLT_LIGHT = 0xFFF7B8;
    private static final int VOLT_DARK = 0x8A5A00;

    static void charges(GuardPen p, double x, double y, double z, double r, double h, double k, double t) {
        spot(p, x, y, z, r, k, t, VOLT_DARK, VOLT);
        for (int i = 0; i < 40; i++) {
            double every = 0.5 + 0.3 * hash(i, 291);
            double q = part(t, every, hash(i, 292));
            long own = turn(t, every, hash(i, 292)) * 31 + i;
            double a = 2 * Math.PI * hash(own, 293);
            double out = (1 + r * 0.6 * hash(own, 294)) * (1 - q);
            p.dot(x + Math.cos(a) * out, y + h * (0.2 + 0.6 * hash(own, 295)), z + Math.sin(a) * out, TEXEL * (2 + i % 2),
                    i % 2 == 0 ? VOLT : VOLT_LIGHT, 1, true);
        }
        bolts(p, x, y, z, 1.6, (int) (2 + 5 * k), 1.8, t);
    }

    private static void bolts(GuardPen p, double x, double y, double z, double r, int many, double high, double t) {
        long now = (long) Math.floor(t * 11);
        for (int i = 0; i < many; i++) {
            double a = 2 * Math.PI * hash(now * 31 + i, 296);
            double out = r * Math.sqrt(hash(now * 31 + i, 297));
            p.upright("moves_balls", "bolt.zap", x + Math.cos(a) * out, y, z + Math.sin(a) * out,
                    high * (0.7 + 0.5 * hash(now * 31 + i, 298)), (int) now + i, WHITE, 1);
        }
    }

    private static final int ROUND = 112;
    private static final int UP = 28;
    private static final int ARCS = 34;
    private static final double BENDS = 1.3;

    private static void dome(GuardPen p, double x, double y, double z, double r, double a, double t) {
        long beat = (long) Math.floor(t * 7);
        for (int j = 0; j < UP; j++) {
            double lo = Math.PI / 2 * j / UP;
            double hi = Math.PI / 2 * (j + 1) / UP;
            double mid = (lo + hi) / 2;
            int n = Math.max(8, (int) Math.round(ROUND * Math.cos(mid) / 4) * 4);
            double half = Math.PI * r * Math.cos(mid) / n;
            double high = r * Math.PI / 4 / UP;
            for (int i = 0; i < n; i++) {
                double h = hash(i * 131L + j * 17L + beat * 7919, 321);
                double b = 2 * Math.PI * (i + 0.5) / n;
                double c = Math.cos(b);
                double s = Math.sin(b);
                double out = r * Math.cos(mid);
                if (h <= 0.92) continue;
                double lit = h > 0.98 ? 0.75 : 0.5;
                p.tile(x + c * out, y + r * Math.sin(mid), z + s * out, -s * half, 0, c * half, -c * Math.sin(mid) * high,
                        Math.cos(mid) * high, -s * Math.sin(mid) * high, h > 0.97 ? VOLT_LIGHT : VOLT, lit * a, false);
            }
        }
        for (int i = 0; i < ARCS; i++) {
            double every = 0.35 + 0.25 * hash(i, 322);
            double late = hash(i, 323);
            long own = turn(t, every, late) * 31 + i;
            boolean falls = i % 3 != 0;
            double b = 2 * Math.PI * hash(own, 324);
            double up = falls ? 1.45 - 0.5 * hash(own, 325) : 0.02;
            double step = BENDS / r;
            int most = 6 + (int) (8 * hash(own, 326));
            for (int k = 0; k < most; k++) {
                double nb = b + (hash(own * 13 + k, 327) - 0.5) * 2.2 * step / Math.max(0.25, Math.cos(up));
                double nu = up + (falls ? -1 : 1) * step * (0.5 + 0.7 * hash(own * 13 + k, 328));
                if (nu < 0 || nu > 1.5) break;
                int dots = (int) Math.ceil(BENDS * 1.3 / (TEXEL * 5));
                for (int q = 0; q < dots; q++) {
                    double w = q / (double) dots;
                    double bb = b + (nb - b) * w;
                    double uu = up + (nu - up) * w;
                    double out = (r + 0.05) * Math.cos(uu);
                    p.dot(x + Math.cos(bb) * out, y + (r + 0.05) * Math.sin(uu), z + Math.sin(bb) * out, TEXEL * (k < 2 ? 6 : 5),
                            q % 5 == 0 ? VOLT : VOLT_LIGHT, a, false);
                }
                b = nb;
                up = nu;
            }
        }
    }

    static void field(GuardPen p, double x, double y, double z, double r, double left, double t) {
        double f = y + FLOOR;
        double a = quarter(left);
        dome(p, x, y, z, r * (0.9 + 0.1 * left), a, t);
        p.ring(x, f, z, 0, r, VOLT_DARK, 0.35 * a, false);
        for (int i = 0; i < 3; i++) {
            double at = r * part(t, 0.9, i / 3.0);
            if (at > 0.6) p.ring(x, f + OVER, z, at - 0.4, at, VOLT, 0.45 * a, false);
        }
        p.ring(x, f + 2 * OVER, z, r - 0.3, r, part(t, 0.24, 0) < 0.5 ? VOLT_LIGHT : VOLT, a, false);
        GuardPen.Hole[] lines = new GuardPen.Hole[9 * 6];
        for (int i = 0, n = 0; i < 9; i++) {
            long now = (long) Math.floor(t * 8 + hash(i, 301)) * 31 + i;
            double way = 2 * Math.PI * (i + hash(now, 302)) / 9;
            double px = x;
            double pz = z;
            for (int j = 1; j <= 6; j++) {
                double w = way + 0.5 * (hash(now * 7 + j, 303) - 0.5);
                double o = r * j / 6;
                double qx = x + Math.cos(w) * o;
                double qz = z + Math.sin(w) * o;
                lines[n++] = GuardPen.strip(px, pz, qx, qz, 0.28);
                px = qx;
                pz = qz;
            }
        }
        p.open(x, f + 3 * OVER, z, 0, r, lines, true, VOLT_LIGHT, a, false);
        if (left >= 1) bolts(p, x, y, z, r * 0.95, (int) (r * 3.2), 2, t);
        for (int i = 0; i < 40 * left; i++) {
            double k = part(t, 0.6, hash(i, 304));
            double b = 2 * Math.PI * hash(turn(t, 0.6, hash(i, 304)) * 31 + i, 305);
            double out = r * Math.sqrt(hash(turn(t, 0.6, hash(i, 304)) * 31 + i, 306));
            p.dot(x + Math.cos(b) * out, y + 0.2 + 1.8 * k, z + Math.sin(b) * out, TEXEL * (2 + i % 2), i % 2 == 0 ? VOLT : VOLT_LIGHT, 1,
                    true);
        }
    }

    static void calls(GuardPen p, double x, double y, double z, double h, double k, double t) {
        bolts(p, x, y, z, 0.9, (int) (2 + 4 * k), 1.5, t);
        long now = (long) Math.floor(t * 12);
        for (int i = 0; i < 3; i++) {
            if (k * 3 > i) {
                p.upright("moves_beams", "bolt.charge", x + 0.4 * (hash(now + i, 317) - 0.5), y + h + 3.9 * i,
                        z + 0.4 * (hash(now + i, 318) - 0.5), 4, (int) now + i, WHITE, 1);
            }
        }
    }

    static void boltComes(GuardPen p, double x, double y, double z, double r, double k, long salt, double t) {
        spot(p, x, y, z, r, k, t, VOLT_DARK, VOLT);
        for (int i = 0; i < 4; i++) {
            double q = part(t, 0.4, i / 4.0);
            double a = 2 * Math.PI * hash(turn(t, 0.4, i / 4.0) * 31 + i + salt * 17, 311);
            p.dot(x + Math.cos(a) * r * 0.7, y + 0.1 + (0.5 + k) * q, z + Math.sin(a) * r * 0.7, TEXEL * 2, i % 2 == 0 ? VOLT : VOLT_LIGHT,
                    1, true);
        }
    }

    static void bolt(GuardPen p, double x, double y, double z, double r, double age, long salt) {
        if (age > 0.6) return;
        double f = y + FLOOR;
        double k = clamp01(age / 0.5);
        if (age < 0.26) {
            for (int i = 0; i < 4; i++) {
                p.upright("moves_beams", "bolt.charge", x + 0.3 * (hash(salt + i, 312) - 0.5), y + 3.9 * i,
                        z + 0.3 * (hash(salt + i, 313) - 0.5), 4, (int) (age * 20) + i + (int) (salt & 7), WHITE, age < 0.17 ? 1 : 0.5);
            }
        }
        if (age < 0.2) p.sprite("moves", "burst", x, y + 0.6, z, 4.5, 0, 0, VOLT, 1 - age / 0.25, true);
        p.ring(x, f, z, 0, r, age < 0.12 ? VOLT_LIGHT : VOLT_DARK, quarter(0.8 * (1 - k)), false);
        double out = r * 1.25 * smooth(age / 0.25);
        p.ring(x, f + OVER, z, Math.max(0, out - 0.25), out, VOLT, quarter(1 - k), false);
        for (int i = 0; i < 9; i++) {
            double a = 2 * Math.PI * hash(salt * 11 + i, 314);
            double v = 2 + 4 * hash(salt * 11 + i, 315);
            double h = 0.3 + (3 + 3 * hash(salt * 11 + i, 316)) * age - 11 * age * age;
            if (h > 0) {
                p.dot(x + Math.cos(a) * v * age, y + h, z + Math.sin(a) * v * age, TEXEL * (2 + i % 2), i % 2 == 0 ? VOLT : VOLT_LIGHT, 1,
                        true);
            }
        }
    }

    private static final int LEAF = 0x68D838;
    private static final int LEAF_LIGHT = 0xD8FF9A;
    private static final int LEAF_DARK = 0x1E5C16;

    static void stormComes(GuardPen p, double x, double y, double z, double r, double k, long salt, double t) {
        spot(p, x, y, z, r, k, t, LEAF_DARK, LEAF);
        for (int i = 0; i < 10 + 26 * k; i++) {
            double a = 2 * Math.PI * hash(i + salt * 77, 321) + t * (1.5 + 2 * k);
            double out = r * (0.9 + 0.08 * Math.sin(t * 2 + i));
            p.sprite("moves_shots", "leaf.bullet", x + Math.cos(a) * out, y + 0.2 + 0.5 * k * hash(i, 322), z + Math.sin(a) * out, 0.55,
                    (int) (t * 10) + i, 0, WHITE, 1, false);
        }
    }

    static void leaves(GuardPen p, double x, double y, double z, double r, double left, long salt, double t) {
        double f = y + FLOOR;
        double a = quarter(left);
        p.ring(x, f, z, 0, r, LEAF_DARK, 0.5 * a, false);
        p.ring(x, f + 2 * OVER, z, r - 0.3, r, LEAF_LIGHT, a, false);
        p.quarters("moves_wind", "whirl.hurricane", x, f + OVER, z, r * 0.96, (int) (t * 14), LEAF, a, false);
        p.quarters("moves_wind", "whirl.hurricane", x, y + 1.3, z, r * 0.72, (int) (t * 14) + 2, LEAF_LIGHT, 0.5 * a, false);
        for (int i = 0; i < 150 * left; i++) {
            double out = r * (0.12 + 0.86 * Math.sqrt(hash(i + salt * 77, 323)));
            double every = 1.4 + hash(i, 324);
            double k = part(t, every, hash(i, 325));
            double b = 2 * Math.PI * hash(i + salt * 77, 326) + t * (5.5 - 2.6 * out / r);
            double up = 0.15 + 4.4 * k * (0.5 + 0.5 * out / r);
            double px = x + Math.cos(b) * out;
            double pz = z + Math.sin(b) * out;
            int way = p.points(-Math.sin(b), 0.2, Math.cos(b));
            if (i % 4 == 0) {
                p.sprite("moves", "leafstreak", px, y + up, pz, 1.5, way, 0, WHITE, 1, false);
            } else {
                p.sprite("moves_shots", "leaf.bullet", px, y + up, pz, 0.6 + 0.25 * hash(i, 327), way + (int) (t * 9 + i) % 3, 0, WHITE, 1,
                        false);
            }
        }
    }

    private static final int SMOKE = 0x4E4E56;
    private static final int[] GREYS = {0x6C6C76, 0x7C7C86, 0x8E8E98, 0x62626C};
    private static final double PUFFS = 1.2;
    private static final double KNEE = 0.05;

    static void smokeComes(GuardPen p, double x, double y, double z, double wx, double wz, double k, double t) {
        for (int i = 0; i < 26; i++) {
            double q = part(t, 0.5, hash(i, 331));
            double aside = 0.8 * q * (2 * hash(i, 332) - 1);
            if (q < k * 1.5) {
                p.sprite("moves_beams", "smoke.burn", x + wx * 2.5 * q - wz * aside, y * (1 - q) + y * q - 1.2 * q,
                        z + wz * 2.5 * q + wx * aside, 0.7 + 1.1 * q, i % 4 * 4, i % 2, WHITE, 1, false);
            }
        }
    }

    static void smoke(GuardPen p, double x, double y, double z, double arena, double fx, double fz, double reach, double left, double t) {
        GuardPen.Hole[] there = {GuardPen.disc(fx, fz, reach)};
        p.open(x, y + FLOOR + 6 * OVER, z, 0, arena, there, true, SMOKE, left >= 1 ? 1 : 0.75 * quarter(left), false);
        int n = (int) Math.ceil(arena / PUFFS);
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                long own = i * 7919L + j * 104729L;
                double drift = t * 0.35 + 6 * hash(own, 333);
                double px = x + (i + 0.6 * (hash(own, 334) - 0.5) + 0.3 * Math.sin(drift)) * PUFFS;
                double pz = z + (j + 0.6 * (hash(own, 335) - 0.5) + 0.3 * Math.cos(drift * 0.8)) * PUFFS;
                if (Math.hypot(px - x, pz - z) > arena - 0.5 || Math.hypot(px - fx, pz - fz) > reach || hash(own, 336) > left * 1.01)
                    continue;
                double size = 2.5 * (0.88 + 0.12 * Math.sin(drift * 1.3));
                p.sprite("moves_beams", "steam", px, y + KNEE + 0.25 * hash(own, 337), pz, size, (int) (own & 3) * 4, (int) (own >> 2 & 1),
                        GREYS[(int) (hash(own, 338) * GREYS.length)], 0.5, false);
            }
        }
    }

    private static final int FIRE = 0xFF4A14;
    private static final int FIRE_LIGHT = 0xFFC04A;
    private static final int FIRE_DARK = 0x7A1606;

    static void slamComes(GuardPen p, double x, double y, double z, double r, double k, double t) {
        spot(p, x, y, z, r, k, t, FIRE_DARK, FIRE);
    }

    static void slam(GuardPen p, double x, double y, double z, double r, double age) {
        if (age > 0.7) return;
        double f = y + FLOOR;
        double out = r * smooth(age / 0.2);
        double k = clamp01(age / 0.7);
        p.ring(x, f, z, 0, out, FIRE_DARK, 0.6 * quarter(1 - k), false);
        p.ring(x, f + OVER, z, Math.max(0, out - 0.8), out, age < 0.25 ? WHITE : FIRE_LIGHT, quarter(1 - k), false);
        p.flat("moves_shared2", "cracks", x, f + 2 * OVER, z, 6, 0, 4, WHITE, quarter(1.4 * (1 - k)), false);
        p.sprite("moves", "burst", x, y + 0.7, z, 6, 0, 0, FIRE_LIGHT, 1 - clamp01(age / 0.25), true);
        int n = (int) (r * 5);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n + hash(i, 341);
            double at = out * (0.55 + 0.42 * hash(i, 342));
            if (age < 0.5) {
                p.upright("moves", "fire7", x + Math.cos(a) * at, y, z + Math.sin(a) * at,
                        (0.9 + 0.8 * hash(i, 343)) * Math.sin(Math.PI * clamp01(age / 0.5)), (int) (age * 14) + i, WHITE, 1);
            }
            double h = 0.3 + (4 + 4 * hash(i, 344)) * age - 11 * age * age;
            if (h > 0) {
                p.sprite("moves_shared2", "rock.bit", x + Math.cos(a) * at * 1.05, y + h, z + Math.sin(a) * at * 1.05, 0.4, i, i, WHITE, 1,
                        false);
            }
        }
    }

    static void spins(GuardPen p, double x, double y, double z, double k, double t) {
        double r = 1.6 + 0.8 * k;
        for (int i = 0; i < 20; i++) {
            double a = 2 * Math.PI * i / 20 + t * (4 + 5 * k);
            p.upright("moves", "fire7", x + Math.cos(a) * r, y + 0.3 * (i % 3), z + Math.sin(a) * r, 0.7 + 0.8 * k, (int) (t * 12) + i,
                    WHITE, 1);
        }
    }

    static void hoop(GuardPen p, double x, double y, double z, double wx, double wz, double on, double left, double t) {
        double r = FireSpinAct.HOOP * (0.5 + 0.5 * left);
        double f = y + FLOOR;
        double cy = y + r;
        for (int i = 0; i < 3; i++) {
            p.open(x, f, z, 0, 6, new GuardPen.Hole[]{GuardPen.strip(x + wx * (r + i * 0.9), z + wz * (r + i * 0.9),
                    x + wx * (r + 0.55 + i * 0.9), z + wz * (r + 0.55 + i * 0.9), 0.9 - 0.2 * i)}, true, FIRE_LIGHT, 0.75 - 0.2 * i, false);
        }
        p.open(x, f, z, 0, 6, new GuardPen.Hole[]{GuardPen.strip(x - wx * 4.5, z - wz * 4.5, x + wx * r * 0.5, z + wz * r * 0.5, 0.7)},
                true, FIRE_DARK, 0.6, false);
        for (int i = 1; i < 5; i++) {
            p.upright("moves", "fire7", x - wx * i * 1.05, y, z - wz * i * 1.05, 0.95 - 0.15 * i, (int) (t * 12) + i * 3, WHITE, 1);
        }
        p.plane("moves", "ring.fire", x, cy, z, wx, wz, 2 * r, (int) (t * 10), WHITE, 1);
        double roll = on / FireSpinAct.HOOP;
        for (int i = 0; i < 16; i++) {
            double a = 2 * Math.PI * i / 16 - roll;
            double c = Math.cos(a) * r * 0.94;
            double s = Math.sin(a) * r * 0.94;
            double size = 0.85 + 0.25 * hash(i, 351);
            p.sprite("moves", "fire7", x + wx * c, cy + s + 0.1, z + wz * c, size, 0, (int) (t * 12) + i * 3, WHITE, 1, false);
            if (i % 2 == 0) p.dot(x + wx * c * 1.2, cy + s * 1.2, z + wz * c * 1.2, TEXEL * 2, FIRE_LIGHT, 1, true);
        }
    }
}
