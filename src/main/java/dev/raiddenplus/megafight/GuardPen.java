package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.quarter;

/** Draws effect textures and single pixels for the acts. */
final class GuardPen {
    interface Out {
        void quad(String sheet, double[] p, float[] uv, int argb, boolean add);

        default void solid(String sheet, double[] p, float[] uv, int argb) {
            quad(sheet, p, uv, argb, false);
        }
    }

    static final double TEXEL = 1 / 16.0;
    static final String GROUND = "ground";
    static final String GEM = "guard_gem";
    private static final int GEM_WIDE = 64;
    private static final int GEM_HIGH = 32;
    private static final int FACET = 14;
    private static final double STEP = Math.PI / 8;
    private static final double[] COS4 = {1, 0, -1, 0};
    private static final double NEAR = 1.4;
    private static final double FADES = 1.6;

    private final Out out;
    final double[] eye, right, up;
    boolean hidden;
    private final double[] p = new double[12];
    private final float[] uv = new float[8];

    GuardPen(Out out, double[] eye, double[] right, double[] up) {
        this.out = out;
        this.eye = eye;
        this.right = right;
        this.up = up;
    }

    double far(double x, double y, double z) {
        x -= eye[0];
        y -= eye[1];
        z -= eye[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private double near(double x, double y, double z, double a) {
        return quarter(a * Math.max(0, Math.min(1, (far(x, y, z) - NEAR) / FADES)));
    }

    private void put(double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz) {
        p[0] = x - ax - bx;
        p[1] = y - ay - by;
        p[2] = z - az - bz;
        p[3] = x + ax - bx;
        p[4] = y + ay - by;
        p[5] = z + az - bz;
        p[6] = x + ax + bx;
        p[7] = y + ay + by;
        p[8] = z + az + bz;
        p[9] = x - ax + bx;
        p[10] = y - ay + by;
        p[11] = z - az + bz;
    }

    private void plain(int rgb, double a, boolean add) {
        plain("", rgb, a, add);
    }

    private void plain(String sheet, int rgb, double a, boolean add) {
        if (a < 0.02) return;
        Arrays.fill(uv, 0);
        out.quad(sheet, p, uv, (int) Math.round(255 * Math.min(1, a)) << 24 | rgb & 0xFFFFFF, add);
    }

    void dot(double x, double y, double z, double wide, int rgb, double a, boolean add) {
        a = near(x, y, z, a);
        if (a <= 0) return;
        double h = wide / 2;
        put(x, y, z, right[0] * h, right[1] * h, right[2] * h, up[0] * h, up[1] * h, up[2] * h);
        plain(rgb, a, add);
    }

    void round(double x, double y, double z, double r, double px, int rgb, double a, boolean add) {
        int n = (int) Math.round(r / px);
        for (int k = -n; k < n; k++) {
            double h = (k + 0.5) / n;
            double w = Math.round(Math.sqrt(Math.max(0, 1 - h * h)) * n) * px;
            double at = (k + 0.5) * px;
            if (w <= 0) continue;
            put(x + up[0] * at, y + up[1] * at, z + up[2] * at, right[0] * w, right[1] * w, right[2] * w, up[0] * px / 2, up[1] * px / 2,
                    up[2] * px / 2);
            plain(rgb, a, add);
        }
    }

    boolean close(double x, double y, double z, double blocks) {
        x -= eye[0];
        y -= eye[1];
        z -= eye[2];
        return x * x + y * y + z * z < blocks * blocks;
    }

    void streak(double x, double y, double z, double wx, double wy, double wz, double length, double wide, int rgb, double a, boolean add) {
        double ex = x - eye[0];
        double ey = y - eye[1];
        double ez = z - eye[2];
        double cx = wy * ez - wz * ey;
        double cy = wz * ex - wx * ez;
        double cz = wx * ey - wy * ex;
        double n = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (n < 1e-6) return;
        double part = Math.max(TEXEL, Math.round(length / 4 / TEXEL) * TEXEL);
        int across = Math.max(1, (int) Math.round(wide / TEXEL));
        for (int i = 0; i < 4; i++) {
            double on = (i + 0.5) * part;
            double mx = x - wx * on;
            double my = y - wy * on;
            double mz = z - wz * on;
            double k = near(mx, my, mz, a) * (i < 3 ? 1 : 0.5);
            double h = Math.max(1, across - i) * TEXEL / 2 / n;
            if (k <= 0) continue;
            put(mx, my, mz, wx * part / 2, wy * part / 2, wz * part / 2, cx * h, cy * h, cz * h);
            plain(rgb, k, add);
        }
    }

    static double grain(double r) {
        return r > 3.2 ? 2 * TEXEL : TEXEL;
    }

    private void span(double x0, double x1, double z, double px, double y, int rgb, double a, boolean add) {
        x0 = Math.round(x0 / px) * px;
        x1 = Math.round(x1 / px) * px;
        if (hidden || x1 - x0 < px * 0.5) return;
        put((x0 + x1) / 2, y, z, (x1 - x0) / 2, 0, 0, 0, 0, px / 2);
        plain(GROUND, rgb, a, add);
    }

    void ring(double x, double y, double z, double inner, double outer, int rgb, double a, boolean add) {
        area(x, y, z, inner, outer, 0, 0, -1e9, 1e9, rgb, a, add);
    }

    void area(double x, double y, double z, double inner, double outer, double nx, double nz, double from, double to, int rgb, double a,
            boolean add) {
        if (outer <= 0 || a < 0.02) return;
        double px = grain(outer);
        boolean cut = nx != 0 || nz != 0;
        for (int k = (int) Math.floor((z - outer) / px); k <= (int) Math.floor((z + outer) / px); k++) {
            double zc = (k + 0.5) * px;
            double dz = zc - z;
            if (Math.abs(dz) >= outer) continue;
            double w = Math.sqrt(outer * outer - dz * dz);
            double lo = -w;
            double hi = w;
            if (cut) {
                if (Math.abs(nx) < 1e-6) {
                    if (dz * nz < from || dz * nz > to) continue;
                } else {
                    double u = (from - dz * nz) / nx;
                    double v = (to - dz * nz) / nx;
                    lo = Math.max(lo, Math.min(u, v));
                    hi = Math.min(hi, Math.max(u, v));
                    if (hi <= lo) continue;
                }
            }
            double in = Math.abs(dz) < inner ? Math.sqrt(inner * inner - dz * dz) : 0;
            if (in > 0) {
                in = Math.min(in, w - px);
                if (lo < -in) span(x + lo, x + Math.min(hi, -in), zc, px, y, rgb, a, add);
                if (hi > in) span(x + Math.max(lo, in), x + hi, zc, px, y, rgb, a, add);
            } else {
                span(x + lo, x + hi, zc, px, y, rgb, a, add);
            }
        }
    }

    interface Hole {
        boolean row(double z, double[] into);
    }

    static Hole disc(double x, double z, double r) {
        return (row, into) -> {
            double d = row - z;
            if (Math.abs(d) >= r) return false;
            double w = Math.sqrt(r * r - d * d);
            into[0] = x - w;
            into[1] = x + w;
            return true;
        };
    }

    static Hole patch(double... c) {
        return (row, into) -> {
            double lo = 1e9;
            double hi = -1e9;
            for (int i = 0, n = c.length; i < n; i += 2) {
                double x0 = c[i];
                double z0 = c[i + 1];
                double x1 = c[(i + 2) % n];
                double z1 = c[(i + 3) % n];
                if ((z0 <= row) == (z1 <= row)) continue;
                double x = x0 + (x1 - x0) * (row - z0) / (z1 - z0);
                lo = Math.min(lo, x);
                hi = Math.max(hi, x);
            }
            into[0] = lo;
            into[1] = hi;
            return hi > lo;
        };
    }

    static Hole strip(double x0, double z0, double x1, double z1, double wide) {
        double n = Math.max(1e-6, Math.hypot(x1 - x0, z1 - z0));
        double sx = -(z1 - z0) / n * wide / 2;
        double sz = (x1 - x0) / n * wide / 2;
        return patch(x0 + sx, z0 + sz, x1 + sx, z1 + sz, x1 - sx, z1 - sz, x0 - sx, z0 - sz);
    }

    private final double[] cuts = new double[2];
    private final double[] runs = new double[128];

    void open(double x, double y, double z, double inner, double outer, Hole[] holes, boolean within, int rgb, double a, boolean add) {
        if (outer <= 0 || a < 0.02 || hidden) return;
        double px = grain(outer);
        for (int k = (int) Math.floor((z - outer) / px); k <= (int) Math.floor((z + outer) / px); k++) {
            double zc = (k + 0.5) * px;
            double dz = zc - z;
            if (Math.abs(dz) >= outer) continue;
            double w = Math.sqrt(outer * outer - dz * dz);
            double in = Math.abs(dz) < inner ? Math.min(w - px, Math.sqrt(inner * inner - dz * dz)) : 0;
            int n = 0;
            runs[n++] = x - w;
            if (in > 0) {
                runs[n++] = x - in;
                runs[n++] = x + in;
            }
            runs[n++] = x + w;
            if (within) {
                for (Hole h : holes) {
                    if (h.row(zc, cuts)) {
                        for (int i = 0; i < n; i += 2) {
                            span(Math.max(runs[i], cuts[0]), Math.min(runs[i + 1], cuts[1]), zc, px, y, rgb, a, add);
                        }
                    }
                }
                continue;
            }
            for (Hole h : holes) {
                if (!h.row(zc, cuts)) continue;
                for (int i = 0, had = n; i < had; i += 2) {
                    double lo = runs[i];
                    double hi = runs[i + 1];
                    if (cuts[1] <= lo || cuts[0] >= hi) continue;
                    runs[i + 1] = Math.max(lo, cuts[0]);
                    if (cuts[1] < hi && n < runs.length) {
                        runs[n++] = cuts[1];
                        runs[n++] = hi;
                    }
                }
            }
            for (int i = 0; i < n; i += 2) {
                span(runs[i], runs[i + 1], zc, px, y, rgb, a, add);
            }
        }
    }

    void wedge(double x, double y, double z, double inner, double outer, double wx, double wz, double side, int rgb, double a,
            boolean add) {
        if (outer <= 0 || a < 0.02 || hidden) return;
        double px = grain(outer);
        double c = Math.cos(side);
        double s = Math.sin(side);
        double[] nx = {wx * s - wz * c, wx * s + wz * c};
        double[] nz = {wz * s + wx * c, wz * s - wx * c};
        for (int k = (int) Math.floor((z - outer) / px); k <= (int) Math.floor((z + outer) / px); k++) {
            double zc = (k + 0.5) * px;
            double dz = zc - z;
            if (Math.abs(dz) >= outer) continue;
            double hi = Math.sqrt(outer * outer - dz * dz);
            double lo = -hi;
            for (int i = 0; i < 2; i++) {
                if (Math.abs(nx[i]) < 1e-6) {
                    if (dz * nz[i] < 0) hi = lo;
                } else if (nx[i] > 0) {
                    lo = Math.max(lo, -dz * nz[i] / nx[i]);
                } else {
                    hi = Math.min(hi, -dz * nz[i] / nx[i]);
                }
            }
            if (hi <= lo) continue;
            double in = Math.abs(dz) < inner ? Math.sqrt(inner * inner - dz * dz) : 0;
            if (in > 0) {
                if (lo < -in) span(x + lo, x + Math.min(hi, -in), zc, px, y, rgb, a, add);
                if (hi > in) span(x + Math.max(lo, in), x + hi, zc, px, y, rgb, a, add);
            } else {
                span(x + lo, x + hi, zc, px, y, rgb, a, add);
            }
        }
    }

    void plate(double x, double y, double z, double half, int rgb, double a, boolean add) {
        a = near(x, y, z, a);
        if (a <= 0) return;
        put(x, y, z, half, 0, 0, 0, 0, half);
        plain(rgb, a, add);
    }

    void panel(double x0, double z0, double x1, double z1, double y, double high, int rgb, double a, boolean add) {
        a = near((x0 + x1) / 2, y + high / 2, (z0 + z1) / 2, a);
        if (a <= 0 || high <= 0) return;
        put((x0 + x1) / 2, y + high / 2, (z0 + z1) / 2, (x1 - x0) / 2, 0, (z1 - z0) / 2, 0, high / 2, 0);
        plain(rgb, a, add);
    }

    void sprite(String sheet, String name, double x, double y, double z, double size, int step, int frame, int rgb, double a, boolean add) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || (a = near(x, y, z, a)) <= 0) return;
        size = Math.min(size, (add ? 0.5 : 0.65) * far(x, y, z));
        double px = px(q, size);
        int k = q.pick(size / px);
        int turn = Math.floorMod(step, 16);
        int cut = q.dirs == 4 ? turn & 3 : 0;
        int quart = turn >> 2;
        double c = COS4[quart];
        double n = COS4[quart + 3 & 3];
        double w = q.w[k] * px / 2;
        double h = q.h[k] * px / 2;
        cut(q, k, cut * q.n + Math.floorMod(frame, q.n));
        put(x, y, z, (right[0] * c - up[0] * n) * w, (right[1] * c - up[1] * n) * w, (right[2] * c - up[2] * n) * w,
                (up[0] * c + right[0] * n) * h, (up[1] * c + right[1] * n) * h, (up[2] * c + right[2] * n) * h);
        draw(sheet, rgb, a, add);
    }

    record Strip(String at, int wide, int high, int w, int h) {
        String sheet() {
            return "cobblemon:textures/particle/generic/" + at + ".png";
        }

        int frames() {
            return wide / w * (high / h);
        }
    }

    void strip(Strip s, double x, double y, double z, double size, int step, int frame, int rgb, double a, boolean add, boolean foot) {
        if ((a = near(x, foot ? y + size / 2 : y, z, a)) <= 0) return;
        size = Math.min(size, (add ? 0.6 : 0.75) * far(x, y, z));
        double w = size / 2;
        double h = w * s.h / s.w;
        if (foot) {
            double ex = x - eye[0];
            double ez = z - eye[2];
            double n = Math.hypot(ex, ez);
            if (n < 1e-6) return;
            put(x, y + h, z, -ez / n * w, 0, ex / n * w, 0, h, 0);
        } else {
            int quart = Math.floorMod(step, 4);
            double c = COS4[quart];
            double n = COS4[quart + 3 & 3];
            put(x, y, z, (right[0] * c - up[0] * n) * w, (right[1] * c - up[1] * n) * w, (right[2] * c - up[2] * n) * w,
                    (up[0] * c + right[0] * n) * h, (up[1] * c + right[1] * n) * h, (up[2] * c + right[2] * n) * h);
        }
        int cols = s.wide / s.w;
        int f = Math.floorMod(frame, s.frames());
        float e = 0.01f;
        float u = f % cols * s.w;
        float v = f / cols * s.h;
        uv[0] = uv[6] = (u + e) / s.wide;
        uv[2] = uv[4] = (u + s.w - e) / s.wide;
        uv[1] = uv[3] = (v + s.h - e) / s.high;
        uv[5] = uv[7] = (v + e) / s.high;
        draw(s.sheet(), rgb, a, add);
    }

    void hanging(String sheet, String name, double x, double y, double z, double high, int frame, int rgb, double a) {
        upright(sheet, name, x, y, z, high, frame, rgb, a, true);
    }

    void upright(String sheet, String name, double x, double y, double z, double high, int frame, int rgb, double a) {
        upright(sheet, name, x, y, z, high, frame, rgb, a, false);
    }

    private void upright(String sheet, String name, double x, double y, double z, double high, int frame, int rgb, double a, boolean over) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || (a = near(x, y + high / 2, z, a)) <= 0) return;
        double ex = x - eye[0];
        double ez = z - eye[2];
        double n = Math.hypot(ex, ez);
        double px = px(q, high);
        if (n < 1e-6) return;
        int k = q.pick(high / px);
        double w = q.w[k] * px / 2;
        double h = q.h[k] * px / 2;
        cut(q, k, Math.floorMod(frame, q.n));
        put(x, y + h, z, -ez / n * w, 0, ex / n * w, 0, over ? -h : h, 0);
        draw(sheet, rgb, a, false);
    }

    void across(String sheet, String name, double x, double y, double z, double tx, double tz, double from, double to, double high,
            int frame, int rgb, double a) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || (a = near(x, y + high / 2, z, a)) <= 0) return;
        int k = 0;
        cut(q, k, Math.floorMod(frame, q.n));
        float wide = uv[2] - uv[0];
        float u = uv[0];
        uv[0] = uv[6] = u + wide * (float) from;
        uv[2] = uv[4] = u + wide * (float) to;
        put(x, y + high / 2, z, tx, 0, tz, 0, high / 2, 0);
        draw(sheet, rgb, a, false);
    }

    void plane(String sheet, String name, double x, double y, double z, double wx, double wz, double size, int frame, int rgb, double a) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || (a = near(x, y, z, a)) <= 0) return;
        double px = px(q, size);
        int k = q.pick(size / px);
        double w = q.w[k] * px / 2;
        double h = q.h[k] * px / 2;
        cut(q, k, Math.floorMod(frame, q.n));
        put(x, y, z, wx * w, 0, wz * w, 0, h, 0);
        draw(sheet, rgb, a, false);
    }

    void flat(String sheet, String name, double x, double y, double z, double size, int quarters, int frame, int rgb, double a,
            boolean add) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || a < 0.02) return;
        double px = px(q, size);
        int k = q.pick(size / px);
        int turn = Math.floorMod(quarters, 4);
        double w = q.w[k] * px / 2;
        double h = q.h[k] * px / 2;
        double c = COS4[turn];
        double n = COS4[turn + 3 & 3];
        cut(q, k, Math.floorMod(frame, q.n));
        put(Math.round(x / px) * px, y, Math.round(z / px) * px, c * w, 0, n * w, -n * h, 0, c * h);
        draw(sheet, rgb, a, add);
    }

    void quarters(String sheet, String name, double x, double y, double z, double r, int frame, int rgb, double a, boolean add) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || a < 0.02) return;
        double px = px(q, r);
        int k = q.pick(r / px);
        double h = q.w[k] * px / 2;
        double cx = Math.round(x / px) * px;
        double cz = Math.round(z / px) * px;
        cut(q, k, Math.floorMod(frame, q.n));
        for (int i = 0; i < 4; i++) {
            double c = COS4[i] * h;
            double n = COS4[i + 3 & 3] * h;
            put(cx + c - n, y, cz + n + c, c, 0, n, n, 0, -c);
            draw(sheet, rgb, a, add);
        }
    }

    private static double px(FxScripts.Piece q, double size) {
        return size / TEXEL > q.largest * 1.15 ? 2 * TEXEL : TEXEL;
    }

    private void cut(FxScripts.Piece q, int k, int frame) {
        float e = 0.01f;
        float u = q.x[k] + frame % q.cols[k] * q.stride[k];
        float v = q.y[k] + frame / q.cols[k] * q.h[k];
        uv[0] = uv[6] = (u + e) * q.iw;
        uv[2] = uv[4] = (u + q.w[k] - e) * q.iw;
        uv[1] = uv[3] = (v + q.h[k] - e) * q.ih;
        uv[5] = uv[7] = (v + e) * q.ih;
    }

    private void draw(String sheet, int rgb, double a, boolean add) {
        out.quad(sheet, p, uv, (int) Math.round(255 * Math.min(1, a)) << 24 | rgb & 0xFFFFFF, add);
    }

    void box(String sheet, String name, double x, double y, double z, double hx, double hy, double hz, double yaw, double lean, long salt,
            int rgb) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        double a = near(x, y, z, 1);
        if (q == null || a <= 0) return;
        double px = Math.max(hx, Math.max(hy, hz)) * 2 / TEXEL > q.w[0] ? 2 * TEXEL : TEXEL;
        double cy = Math.cos(yaw);
        double sy = Math.sin(yaw);
        double cl = Math.cos(lean);
        double sl = Math.sin(lean);
        double[][] e = {{cy * cl, sl, sy * cl}, {-cy * sl, cl, -sy * sl}, {-sy, 0, cy}};
        double[] h = {hx, hy, hz};
        for (int f = 0; f < 6; f++) {
            int k = f >> 1;
            int w = k == 0 ? 2 : 0;
            int u = k == 1 ? 2 : 1;
            double s = (f & 1) == 0 ? 1 : -1;
            double nx = e[k][0] * s;
            double ny = e[k][1] * s;
            double nz = e[k][2] * s;
            double mx = x + nx * h[k];
            double my = y + ny * h[k];
            double mz = z + nz * h[k];
            if (nx * (eye[0] - mx) + ny * (eye[1] - my) + nz * (eye[2] - mz) <= 0) continue;
            int tw = Math.max(1, Math.min(q.w[0], (int) Math.round(2 * h[w] / px)));
            int th = Math.max(1, Math.min(q.h[0], (int) Math.round(2 * h[u] / px)));
            put(mx, my, mz, e[w][0] * h[w], e[w][1] * h[w], e[w][2] * h[w], e[u][0] * h[u], e[u][1] * h[u], e[u][2] * h[u]);
            float d = 0.01f;
            float u0 = q.x[0] + (int) (MaxMoveFx.hash(salt, f * 2L) * (q.w[0] - tw + 1));
            float v0 = q.y[0] + (int) (MaxMoveFx.hash(salt, f * 2L + 1) * (q.h[0] - th + 1));
            uv[0] = uv[6] = (u0 + d) * q.iw;
            uv[2] = uv[4] = (u0 + tw - d) * q.iw;
            uv[1] = uv[3] = (v0 + th - d) * q.ih;
            uv[5] = uv[7] = (v0 + d) * q.ih;
            double light = ny > 0.5 ? 1 : ny < -0.5 ? 0.5 : Math.abs(nx) > Math.abs(nz) ? 0.65 : 0.82;
            int c = MaxMoveFx.mixRgb(0, rgb, light);
            if (a < 1) {
                draw(sheet, c, a, false);
            } else {
                out.solid(sheet, p, uv, 0xFF000000 | c & 0xFFFFFF);
            }
        }
    }

    void tile(double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz, int rgb, double a,
            boolean add) {
        double k = near(x, y, z, a);
        if (k <= 0) return;
        put(x, y, z, ax, ay, az, bx, by, bz);
        plain(rgb, k, add);
    }

    void crossed(String sheet, String name, double x, double y, double z, double wx, double wy, double wz, double size, double turn,
            int rgb, double a) {
        FxScripts.Piece q = FxScripts.piece(sheet, name);
        if (q == null || (a = near(x, y, z, a)) <= 0) return;
        double sx = -wz;
        double sz = wx;
        double n = Math.sqrt(sx * sx + sz * sz);
        if (n < 1.0E-3) {
            sx = n = 1;
            sz = 0;
        }
        sx /= n;
        sz /= n;
        double ux = -wy * sz;
        double uy = wx * sz - wz * sx;
        double uz = wy * sx;
        double h = size / 2;
        for (int i = 0; i < 2; i++) {
            double b = turn + i * Math.PI / 2;
            double c = Math.cos(b) * h;
            double s = Math.sin(b) * h;
            cut(q, q.pick(size / TEXEL), 0);
            put(x, y, z, sx * c + ux * s, uy * s, sz * c + uz * s, wx * h, wy * h, wz * h);
            draw(sheet, rgb, a, false);
        }
    }

    void facet(double[] a, double[] b, double[] c, int which, int rgb, double alpha) {
        double k = near((a[0] + b[0] + c[0]) / 3, (a[1] + b[1] + c[1]) / 3, (a[2] + b[2] + c[2]) / 3, 1);
        if (k <= 0) return;
        System.arraycopy(a, 0, p, 0, 3);
        System.arraycopy(b, 0, p, 3, 3);
        System.arraycopy(c, 0, p, 6, 3);
        System.arraycopy(c, 0, p, 9, 3);
        float x = which * (FACET + 1f);
        float e = 0.3f;
        uv[0] = (x + e) / GEM_WIDE;
        uv[1] = uv[3] = (FACET - e) / GEM_HIGH;
        uv[2] = (x + FACET - e) / GEM_WIDE;
        uv[4] = uv[6] = (x + FACET / 2f) / GEM_WIDE;
        uv[5] = uv[7] = e / GEM_HIGH;
        draw(GEM, rgb, alpha * k, false);
    }

    int points(double wx, double wy, double wz) {
        return (int) Math.round(Math.atan2(wx * right[0] + wy * right[1] + wz * right[2], wx * up[0] + wy * up[1] + wz * up[2]) / STEP);
    }
}
