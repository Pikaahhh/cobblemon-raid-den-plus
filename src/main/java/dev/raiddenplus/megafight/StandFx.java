package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

/** Draws what bosses leave standing. */
final class StandFx {
    private static final int WHITE = 0xFFFFFF;
    private static final double FLOOR = 0.05;
    private static final double RISES = 0.15;
    private static final double OPENS = 0.25;
    static final double GONE = 1.2;

    private StandFx() {
    }

    private static final int DEEP_ICE = 0xA8CCF0;
    private static final int ICE = 0xF4FAFF;

    static void icicle(GuardPen p, double x, double y, double z, int id, double age) {
        double up = clamp01(age / RISES);
        double sunk = StandShape.ICICLE_HIGH * (1 - smooth(up));
        p.quarters("moves_ice", "frost", x, y + FLOOR, z, 2.8 * Math.max(0.3, up), 0, WHITE, 0.75, false);
        int i = 0;
        for (StandShape.Part q : StandShape.icicle(id)) {
            double low = Math.max(0, q.low() - sunk);
            double high = q.high() - sunk;
            if (high - low > 0.05) {
                p.box("moves_ice", "rock.ice", x + q.x(), y + (low + high) / 2, z + q.z(), q.halfX(), (high - low) / 2, q.halfZ(), 0, 0,
                        id * 32L + i, MaxMoveFx.mixRgb(DEEP_ICE, ICE, clamp01((q.low() + q.high()) / 7 + 0.35 * hash(id, i))));
            }
            i++;
        }
        for (int k = 0; k < 7; k++) {
            double a = 2 * Math.PI * (k + 0.6 * hash(id, 40 + k)) / 7;
            p.upright("moves_ice", "spire.ice", x + Math.cos(a) * 1.5, y, z + Math.sin(a) * 1.5, (0.8 + 0.8 * hash(id, 50 + k)) * up, k,
                    WHITE, 1);
        }
        if (age < 0.7) burst(p, x, y, z, id, age, 1.5, 0.6);
        double glints = age * 0.8 + hash(id, 3);
        double k = glints - Math.floor(glints);
        long n = (long) Math.floor(glints);
        if (k < 0.4) {
            p.sprite("moves_ice", "star", x + 1.4 * (hash(id + n, 4) - 0.5), y + 1.5 + 3 * hash(id + n, 5),
                    z + 1.4 * (hash(id + n, 6) - 0.5), 0.9 * Math.sin(Math.PI * k / 0.4), 0, 0, WHITE, 1, true);
        }
    }

    static void icicleGone(GuardPen p, double x, double y, double z, int id, double age) {
        if (age > GONE) return;
        for (int k = 0; k < 16; k++) {
            double from = 0.3 + 5.2 * k / 16.0;
            double a = 2 * Math.PI * hash(id, 60 + k);
            double out = 0.3 + age * (1 + 1.6 * hash(id, 70 + k));
            double h = falls(from, 1.5, age);
            double w = (0.58 - 0.025 * k) * (1 - 0.6 * age / GONE);
            if (h > 0.05) {
                p.box("moves_ice", "rock.ice", x + Math.cos(a) * out, y + h, z + Math.sin(a) * out, w * 0.8, w * 1.5, w * 0.7, a + 3 * age,
                        4 * age * (hash(id, 80 + k) - 0.5), id * 32L + k, ICE);
            }
        }
        for (int k = 0; k < 4; k++) {
            burst(p, x, y + 1.3 * k, z, id + 90 + k, age, 1.4 - 0.3 * k, k == 0 ? 0.9 : 0);
        }
    }

    private static void burst(GuardPen p, double x, double y, double z, int id, double age, double wide, double life) {
        for (int k = 0; k < 9; k++) {
            double a = 2 * Math.PI * (k + hash(id, 100 + k)) / 9;
            double out = wide * 0.8 + age * (2 + 2.5 * hash(id, 110 + k));
            double h = falls(0.5, 3 + 2 * hash(id, 120 + k), age);
            if (h > 0 && age < Math.max(0.9, life + 0.3)) {
                p.sprite("moves_ice", k % 3 == 0 ? "shard.ice" : "chip.ice", x + Math.cos(a) * out, y + h, z + Math.sin(a) * out,
                        k % 3 == 0 ? 0.8 : 0.4, (int) (age * 16) + k, k, WHITE, 1, false);
            }
        }
        for (int k = 0; k < 5 && age < life; k++) {
            double a = 2 * Math.PI * (k + hash(id, 130)) / 5;
            double on = age / life;
            p.sprite("moves_ice", "mist.ice", x + Math.cos(a) * (wide + on), y + 0.4 + 0.3 * on, z + Math.sin(a) * (wide + on), 1.5, 4 * k,
                    (int) (on * 6), WHITE, 0.75, false);
        }
    }

    private static double falls(double from, double up, double age) {
        return from + up * age - 10 * age * age;
    }

    private static final int BURNT = 0x6E809C;
    private static final int SEAM = 0xFFB070;
    private static final int EMBER = 0xFF7C3C;
    private static final double ARC = 3.4;

    static void rock(GuardPen p, double x, double y, double z, int id, double age, double t) {
        boulder(p, x, y + StandShape.ROCK_HIGH / 2, z, 1, 0, 0, id, t);
        p.flat("moves_shared2", "shade", x, y + FLOOR, z, 4, id, 0, WHITE, 0.75, false);
        for (int k = 0; k < 4; k++) {
            double on = t * 0.7 + k / 4.0 + hash(id, 5);
            double part = on - Math.floor(on);
            long n = (long) Math.floor(on) * 4 + k;
            double a = 2 * Math.PI * hash(id, n);
            p.sprite("moves", "ember", x + Math.cos(a) * 1.5, y + 1 + 2.4 * part, z + Math.sin(a) * 1.5, 0.45, 0, (int) (part * 16), WHITE,
                    part > 0.7 ? 0.5 : 1, false);
        }
        if (age < 0.6) dust(p, x, y, z, id, age, 1);
    }

    static void rockThrown(GuardPen p, double fromX, double fromY, double fromZ, double x, double y, double z, double k, int id, double t) {
        k = clamp01(k);
        double size = 0.4 + 0.6 * smooth(clamp01(k / 0.4));
        double mid = size * StandShape.ROCK_HIGH / 2;
        double turn = Math.PI * 3 * (1 - k);
        double px = fromX + (x - fromX) * k;
        double py = fromY + (y - fromY) * k + 4 * ARC * k * (1 - k);
        double pz = fromZ + (z - fromZ) * k;
        boulder(p, px, py + mid, pz, size, turn * 0.4, turn, id, t);
        for (int i = 1; i <= 5; i++) {
            double was = k - 0.035 * i;
            if (was < 0) break;
            double h = fromY + (y - fromY) * was + 4 * ARC * was * (1 - was) + mid;
            p.sprite("moves_beams", "smoke.burn", fromX + (x - fromX) * was, h, fromZ + (z - fromZ) * was, 1.7, 5 * i, i, WHITE, 0.75,
                    false);
            p.sprite("moves", "ember", fromX + (x - fromX) * was + hash(id, i) - 0.5, h + hash(id, i + 9) - 0.5, fromZ + (z - fromZ) * was,
                    0.5, 0, i * 3, WHITE, 1, false);
        }
        double near = clamp01((k - 0.35) / 0.65);
        if (near > 0) {
            p.flat("moves_shared2", "shade", x, y + FLOOR, z, 1.5 + 2.5 * near, id, 0, WHITE, 0.25 + 0.5 * near, false);
        }
    }

    private static void boulder(GuardPen p, double x, double y, double z, double size, double yaw, double lean, int id, double t) {
        double cy = Math.cos(yaw);
        double sy = Math.sin(yaw);
        double cl = Math.cos(lean);
        double sl = Math.sin(lean);
        double beat = 0.5 + 0.5 * Math.sin(t * 3 + id);
        int hot = MaxMoveFx.mixRgb(SEAM, WHITE, Math.round(beat * 3) / 3.0);
        int i = 0;
        for (StandShape.Part q : StandShape.rock(id)) {
            double a = q.x() * size;
            double b = ((q.low() + q.high()) / 2 - StandShape.ROCK_HIGH / 2) * size;
            double c = q.z() * size;
            double hx = q.halfX() * size;
            double hy = (q.high() - q.low()) / 2 * size;
            double hz = q.halfZ() * size;
            double mx = x + cy * cl * a - cy * sl * b - sy * c;
            double my = y + sl * a + cl * b;
            double mz = z + sy * cl * a - sy * sl * b + cy * c;
            double over = 0.015;
            p.box("moves_shared2", "rock", mx, my, mz, hx, hy, hz, yaw, lean, id * 16L + i, BURNT);
            p.box("moves_beams", "crust.magma", mx, my, mz, hx + over, hy + over, hz + over, yaw, lean, id * 16L + i + 77, hot);
            i++;
        }
    }

    static void rockGone(GuardPen p, double x, double y, double z, int id, double age, boolean blown) {
        if (age > GONE) return;
        double hard = blown ? 2.4 : 1;
        for (int k = 0; k < 10; k++) {
            double a = 2 * Math.PI * (k + hash(id, 20 + k)) / 10;
            double out = 0.7 + age * hard * (1.4 + 2 * hash(id, 30 + k));
            double h = falls(0.4 + 2.2 * hash(id, 40 + k), hard * (2 + 2 * hash(id, 50 + k)), age);
            double w = (0.3 + 0.28 * hash(id, 60 + k)) * (1 - 0.5 * age / GONE);
            if (h < 0.05) continue;
            double yaw = a + 4 * age;
            double lean = 7 * age * (hash(id, 70 + k) - 0.5);
            p.box("moves_shared2", "rock", x + Math.cos(a) * out, y + h, z + Math.sin(a) * out, w, w * 0.9, w, yaw, lean, id * 16L + k,
                    BURNT);
            if (k % 2 == 0) {
                p.box("moves_beams", "crust.magma", x + Math.cos(a) * out, y + h, z + Math.sin(a) * out, w + 0.015, w * 0.9 + 0.015,
                        w + 0.015, yaw, lean, id * 16L + k, WHITE);
            }
        }
        for (int k = 0; k < 12; k++) {
            double a = 2 * Math.PI * hash(id, 80 + k);
            double out = 0.8 + age * hard * (2 + 2.5 * hash(id, 90 + k));
            double h = falls(1.4, hard * (2.5 + 2 * hash(id, 100 + k)), age);
            if (h > 0) {
                p.sprite("moves_shared2", "rock.hot", x + Math.cos(a) * out, y + h, z + Math.sin(a) * out, 0.6, 0, (int) (age * 12) + k,
                        WHITE, 1, false);
            }
        }
        dust(p, x, y, z, id, age, hard);
    }

    private static void dust(GuardPen p, double x, double y, double z, int id, double age, double hard) {
        double on = age / 0.6;
        if (on >= 1) return;
        for (int k = 0; k < 9; k++) {
            double a = 2 * Math.PI * (k + hash(id, 110 + k)) / 9;
            double out = 1.4 + hard * 1.2 * smooth(on);
            p.sprite("moves_beams", "smoke.burn", x + Math.cos(a) * out, y + 0.5 + 0.5 * on, z + Math.sin(a) * out, 1.6, 3 * k,
                    (int) (on * 6), WHITE, 0.75, false);
        }
        p.sprite("moves", "glow", x, y + 1, z, 4.5, 0, 0, EMBER, 0.5 * (1 - on), true);
    }

    private static final int LIGHT_PANE = 0x7DC7FF;
    private static final int LIGHT_FRAME = 0x77D2FF;
    private static final int LIGHT_DEEP = 0xF58AFF;
    private static final int REFLECT_PANE = 0xFF7699;
    private static final int REFLECT_FRAME = 0xFF9CBF;
    private static final int REFLECT_DEEP = 0xFFA36A;
    private static final int LIT = 0xFFE4FF;
    private static final int LIT_RING = 0xFF45FF;
    private static final int LIT_DEEP = 0xA000FF;
    private static final double PX = 2 * GuardPen.TEXEL;

    static void wall(GuardPen p, double x, double y, double z, double alongX, double alongZ, double half, double high, boolean heated,
            boolean front, double worn, double sinceHit, double age, double t) {
        double open = smooth(clamp01(age / OPENS));
        int cols = StandShape.along(2 * half);
        int rows = StandShape.up(high);
        double thick = StandShape.WALL_THICK;
        double wide = 2 * half / cols;
        double tall = high / rows;
        int pane = heated ? REFLECT_PANE : LIGHT_PANE;
        int frame = heated ? REFLECT_FRAME : LIGHT_FRAME;
        int deep = heated ? REFLECT_DEEP : LIGHT_DEEP;
        int pale = MaxMoveFx.mixRgb(frame, WHITE, 0.65);
        double gleams = t / 0.16 - (heated ? 3 : 0);
        int faces = (p.eye[0] - x) * -alongZ + (p.eye[2] - z) * alongX > 0 ? 1 : -1;
        for (int side = -faces; side != 3 * faces; side += 2 * faces) {
            double ox = x - alongZ * thick * side;
            double oz = z + alongX * thick * side;
            boolean near = side == faces;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    double a0 = -half + c * wide;
                    double y0 = r * tall;
                    double top = Math.min(tall, high * open - y0);
                    if (top < 4 * PX) continue;
                    boolean lit = front && c == cols / 2 && r == 0;
                    Pane q = new Pane(p, ox, y, oz, alongX, alongZ, side * 0.012);
                    double a1 = a0 + wide;
                    double y1 = y0 + top;
                    double in = 2 * PX;
                    q.fill(a0 + in, a1 - in, y0 + in, y1 - in, 0, lit ? LIT : pane, lit ? near ? 0.75 : 0.5 : near ? 0.5 : 0.25);
                    q.frame(a0, a1, y0, y1, PX, 0, pale, near ? 0.75 : 0.5);
                    q.frame(a0 + PX, a1 - PX, y0 + PX, y1 - PX, PX, 0, lit ? LIT_RING : frame, near ? 1 : 0.5);
                    if (!near) continue;
                    if (lit) {
                        for (int k = 0; k < 3; k++) {
                            double on = t * 0.9 + k / 3.0;
                            double shut = Math.round((on - Math.floor(on)) * (wide / 2 - 4 * PX) / PX) * PX;
                            double less = shut * Math.min(1, (top / 2 - 4 * PX) / Math.max(PX, wide / 2 - 4 * PX));
                            less = Math.round(less / PX) * PX;
                            q.frame(a0 + in + PX + shut, a1 - in - PX - shut, y0 + in + PX + less, y1 - in - PX - less, PX, 1,
                                    k == 0 ? LIT_DEEP : LIT_RING, 0.75);
                        }
                        if (sinceHit < 0.2) q.fill(a0 + in, a1 - in, y0 + in, y1 - in, 3, WHITE, 0.75);
                        q.cracks((a0 + a1) / 2, (y0 + y1) / 2, wide / 2 - in, top / 2 - in, worn);
                        continue;
                    }
                    for (int k = 0; k < 2; k++) {
                        q.frame(a0 + in + k * PX, a1 - in - k * PX, y0 + in + k * PX, y1 - in - k * PX, PX, 0.5, deep, k == 0 ? 0.5 : 0.25);
                    }
                    double on = (gleams - (c + r * 2 + side) * 1.0) % 24;
                    if (on < 0) on += 24;
                    if (on < 6) q.gleam(a0 + in, a1 - in, y0 + in, y1 - in, on / 6);
                }
            }
        }
        if (open >= 1) {
            for (int e = -1; e <= 1; e += 2) {
                double ex = x + alongX * half * e;
                double ez = z + alongZ * half * e;
                p.panel(ex + alongZ * thick, ez - alongX * thick, ex - alongZ * thick, ez + alongX * thick, y, high, frame, 0.5, false);
            }
        }
        for (int k = 0; k < 7; k++) {
            double on = t * 0.5 + hash(k, 7);
            double part = on - Math.floor(on);
            double a = 2 * half * (hash(k, (long) Math.floor(on)) - 0.5);
            p.sprite("moves", "star", x + alongX * a, y + high * open * (0.15 + 0.7 * hash(k + 9L, (long) Math.floor(on)) + 0.15 * part),
                    z + alongZ * a, 0.8 * Math.sin(Math.PI * part), 0, 0, frame, 1, true);
        }
    }

    private record Pane(GuardPen p, double x, double y, double z, double ax, double az, double out) {
        void fill(double a0, double a1, double h0, double h1, double lift, int rgb, double alpha) {
            if (a1 - a0 < PX / 2 || h1 - h0 < PX / 2) return;
            double ox = x - az * out * lift;
            double oz = z + ax * out * lift;
            p.panel(ox + ax * a0, oz + az * a0, ox + ax * a1, oz + az * a1, y + h0, h1 - h0, rgb, alpha, false);
        }

        void frame(double a0, double a1, double h0, double h1, double wide, double lift, int rgb, double alpha) {
            if (a1 - a0 < 2 * wide || h1 - h0 < 2 * wide) return;
            fill(a0, a1, h0, h0 + wide, lift, rgb, alpha);
            fill(a0, a1, h1 - wide, h1, lift, rgb, alpha);
            fill(a0, a0 + wide, h0 + wide, h1 - wide, lift, rgb, alpha);
            fill(a1 - wide, a1, h0 + wide, h1 - wide, lift, rgb, alpha);
        }

        void gleam(double a0, double a1, double h0, double h1, double on) {
            double from = a0 - (h1 - h0) + on * (a1 - a0 + h1 - h0);
            for (double h = h0; h < h1 - PX / 2; h += PX) {
                double a = Math.round((from + h - h0) / PX) * PX;
                fill(Math.max(a0, a), Math.min(a1, a + 4 * PX), h, h + PX, 2, WHITE, 0.75);
                fill(Math.max(a0, a - 2 * PX), Math.min(a1, a - PX), h, h + PX, 2, WHITE, 0.75);
            }
        }

        void cracks(double a, double h, double wide, double tall, double worn) {
            for (int k = 0; k < 5 && worn > 0; k++) {
                double turn = 2 * Math.PI * (k + 0.4 * hash(k, 1)) / 9;
                double ca = a;
                double ch = h;
                int n = (int) Math.round(worn * (12 + 10 * hash(k, 2)));
                for (int i = 0; i < n; i++) {
                    if (i % 3 == 2) turn += (i % 2 == 0 ? 0.9 : -0.9) * hash(k, 10 + i);
                    ca += Math.cos(turn) * PX;
                    ch += Math.sin(turn) * PX;
                    if (Math.abs(ca - a) > wide - PX || Math.abs(ch - h) > tall - PX) break;
                    double qa = a + Math.round((ca - a) / PX) * PX;
                    double qh = h + Math.round((ch - h) / PX) * PX;
                    fill(qa - PX / 2, qa + PX / 2, qh - PX / 2, qh + PX / 2, 2, LIT_DEEP, 1);
                }
            }
        }
    }

    static void wallGone(GuardPen p, double x, double y, double z, double alongX, double alongZ, double half, double high, boolean heated,
            boolean front, double age) {
        if (age > GONE) return;
        int cols = StandShape.along(2 * half);
        int rows = StandShape.up(high);
        int pane = heated ? REFLECT_PANE : LIGHT_PANE;
        int frame = heated ? REFLECT_FRAME : LIGHT_FRAME;
        double wide = 2 * half / cols;
        double tall = high / rows;
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows; r++) {
                boolean lit = front && c == cols / 2 && r == 0;
                double a0 = -half + (c + 0.5) * wide;
                double y0 = (r + 0.5) * tall;
                for (int k = 0; k < 9; k++) {
                    long s = c * 97L + r * 31L + k * 7L;
                    double a = a0 + ((k % 3) - 1) * wide / 3 + 0.4 * (hash(s, 1) - 0.5);
                    double out = age * 3 * (hash(s, 2) - 0.5);
                    double turn = 6 * age * (hash(s, 3) - 0.5) + Math.atan2(alongZ, alongX);
                    double h = falls(y0 + (k / 3 - 1) * tall / 3, 2.5 * hash(s, 4), age);
                    double w = Math.round((0.3 + 0.35 * hash(s, 5)) / PX) * PX;
                    if (h < 0.1) continue;
                    double mx = x + alongX * a - alongZ * out;
                    double mz = z + alongZ * a + alongX * out;
                    double dx = Math.cos(turn) * w;
                    double dz = Math.sin(turn) * w;
                    double left = age < 0.6 ? 1 : 0.5;
                    p.panel(mx - dx, mz - dz, mx + dx, mz + dz, y + h - w, 2 * w, k % 4 == 0 ? WHITE : lit ? LIT_RING : frame, 0.75 * left,
                            false);
                    double in = PX;
                    if (w > 2 * in) {
                        p.panel(mx - dx * (1 - in / w), mz - dz * (1 - in / w), mx + dx * (1 - in / w), mz + dz * (1 - in / w),
                                y + h - w + in, 2 * (w - in), lit ? LIT : pane, 0.75 * left, false);
                    }
                }
                if (age < 0.35) {
                    p.sprite("moves", "star", x + alongX * a0, y + y0, z + alongZ * a0, 2 * Math.sin(Math.PI * age / 0.35), 0, 0,
                            lit ? LIT_RING : frame, 1, true);
                }
            }
        }
    }
}
