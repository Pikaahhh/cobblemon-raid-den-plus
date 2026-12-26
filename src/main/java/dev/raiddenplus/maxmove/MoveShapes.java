package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

/** Textured shapes several Max Moves are built from, using parts of the atlas bigger than a cell. */
final class MoveShapes {
    static final int NEAR = 1;
    static final int FAR = 2;
    static final int BOTH = 3;
    static final int WHITE = 0xFFFFFFFF;

    private MoveShapes() {
    }

    static double keyed(double[][] keys, double u) {
        if (u <= keys[0][0]) return keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            if (u <= keys[i][0]) return lerp(keys[i - 1][1], keys[i][1], (u - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
        }
        return keys[keys.length - 1][1];
    }

    static double[] corners(double[] a, double[] b, double[] c, double[] d) {
        return new double[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
    }

    private static double near(Painter p, double[] at) {
        return quarter((len(sub(at, p.eye)) - 1.2) / 0.8);
    }

    private static boolean shown(Painter p, double[] mid, double[] out, int show) {
        return show == BOTH || dot(out, sub(p.eye, mid)) > 0 == (show == NEAR);
    }

    static void wall(Painter p, double[] foot, double[][] prof, double turn, int around, double leanX, double leanZ, int x, int y, int w,
            int h, int argb, boolean add, int show) {
        int n = prof.length - 1;
        double wide = (double) w / around;
        double tall = (double) h / n;
        for (int i = 0; i < around; i++) {
            double a0 = turn + 2 * Math.PI * i / around;
            double a1 = turn + 2 * Math.PI * (i + 1) / around;
            double am = (a0 + a1) / 2;
            double c0 = Math.cos(a0);
            double s0 = Math.sin(a0);
            double c1 = Math.cos(a1);
            double s1 = Math.sin(a1);
            double l0 = c0 * leanX + s0 * leanZ;
            double l1 = c1 * leanX + s1 * leanZ;
            for (int j = 0; j < n; j++) {
                double r0 = prof[j][0];
                double r1 = prof[j + 1][0];
                double y0 = foot[1] + prof[j][1];
                double y1 = foot[1] + prof[j + 1][1];
                double[] q = {foot[0] + c0 * r1, y1 + l0 * r1, foot[2] + s0 * r1, foot[0] + c1 * r1, y1 + l1 * r1, foot[2] + s1 * r1,
                        foot[0] + c1 * r0, y0 + l1 * r0, foot[2] + s1 * r0, foot[0] + c0 * r0, y0 + l0 * r0, foot[2] + s0 * r0};
                double[] mid = {(q[0] + q[6]) / 2, (q[1] + q[7]) / 2, (q[2] + q[8]) / 2};
                if (show != BOTH && !shown(p, mid, new double[]{Math.cos(am) * (y0 - y1), r1 - r0, Math.sin(am) * (y0 - y1)}, show))
                    continue;
                p.piece(q, x + i * wide, y + j * tall, x + (i + 1) * wide, y + (j + 1) * tall, MaxMoveFx.fade(argb, near(p, mid)), add);
            }
        }
    }

    static void wall(Painter p, double[] foot, double[][] prof, double turn, int x, int y, int w, int h, int argb, boolean add, int show) {
        wall(p, foot, prof, turn, 32, 0, 0, x, y, w, h, argb, add, show);
    }

    static void band(Painter p, double[] middle, double r, double tall, double turn, int around, double leanX, double leanZ, int x, int y,
            int w, int h, int argb) {
        wall(p, middle, new double[][]{{r * 1.03, tall / 2}, {r, -tall / 2}}, turn, around, leanX, leanZ, x, y, w, h, argb, false, BOTH);
    }

    static void dome(Painter p, double[] foot, double r, double h, double turn, int sideX, int sideY, int topX, int topY, int n, int argb,
            boolean add, int show) {
        dome(p, foot, r, h, turn, sideX, sideY, topX, topY, n, argb, add, show, 0, 0);
    }

    static void dome(Painter p, double[] foot, double r, double h, double turn, int sideX, int sideY, int topX, int topY, int n, int argb,
            boolean add, int show, double apart, double fall) {
        if (r <= 0 || h <= 0) return;
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double t = n / 8.0;
        for (int face = 0; face < 5; face++) {
            for (int i = 0; i < 8; i++) {
                for (int j = 0; j < (face < 4 ? 4 : 8); j++) {
                    double[] q = new double[12];
                    for (int k = 0; k < 4; k++) {
                        double[] d = way(face, i + (k == 1 || k == 2 ? 1 : 0), j + (k < 2 ? 1 : 0));
                        q[k * 3] = foot[0] + (d[0] * c - d[2] * s) * r;
                        q[k * 3 + 1] = foot[1] + d[1] * h;
                        q[k * 3 + 2] = foot[2] + (d[0] * s + d[2] * c) * r;
                    }
                    double[] mid = {(q[0] + q[6]) / 2, (q[1] + q[7]) / 2, (q[2] + q[8]) / 2};
                    if (show != BOTH && !shown(p, mid,
                            new double[]{(mid[0] - foot[0]) / r / r, (mid[1] - foot[1]) / h / h, (mid[2] - foot[2]) / r / r}, show))
                        continue;
                    if (apart > 0) {
                        double[] way = norm(sub(mid, foot));
                        double far = apart * (0.35 + 0.65 * hash(face * 64L + i * 8L + j, 77));
                        for (int k = 0; k < 12; k++) {
                            q[k] += way[k % 3] * far - (k % 3 == 1 ? fall : 0);
                        }
                    }
                    double x = face < 4 ? sideX + n * face + t * i : topX + t * i;
                    double y = (face < 4 ? sideY : topY) + t * j;
                    p.piece(q, x, y, x + t, y + t, MaxMoveFx.fade(argb, near(p, mid)), add);
                }
            }
        }
    }

    private static double[] way(int face, double i, double j) {
        double a = Math.toRadians(i / 8 * 90 - 45);
        if (face == 4) return norm(new double[]{Math.tan(a), 1, Math.tan(Math.toRadians(j / 8 * 90 - 45))});
        double y = Math.tan(Math.toRadians(45 * (1 - j / 4))) * Math.cos(a);
        double lon = face * Math.PI / 2 + a;
        return norm(new double[]{Math.cos(lon), y, Math.sin(lon)});
    }

    static void halo(Painter p, double[] foot, double r, double h, int rgb, double a) {
        float[] c = uv(SOLID);
        float[] uv = {c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]};
        for (int i = 0; i < 48; i++) {
            for (int j = 0; j < 12; j++) {
                double am = 2 * Math.PI * (i + 0.5) / 48;
                double bm = Math.PI / 2 * (j + 0.5) / 12;
                double[] out = norm(new double[]{Math.cos(am) * Math.cos(bm) / r, Math.sin(bm) / h, Math.sin(am) * Math.cos(bm) / r});
                double[] mid = {foot[0] + Math.cos(am) * Math.cos(bm) * r, foot[1] + Math.sin(bm) * h,
                        foot[2] + Math.sin(am) * Math.cos(bm) * r};
                double facing = dot(out, norm(sub(p.eye, mid)));
                if (facing > 0) continue;
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double a0 = 2 * Math.PI * (i + (k == 1 || k == 2 ? 1 : 0)) / 48;
                    double b0 = Math.PI / 2 * (j + (k > 1 ? 1 : 0)) / 12;
                    q[k * 3] = foot[0] + Math.cos(a0) * Math.cos(b0) * r;
                    q[k * 3 + 1] = foot[1] + Math.sin(b0) * h;
                    q[k * 3 + 2] = foot[2] + Math.sin(a0) * Math.cos(b0) * r;
                }
                p.out.quad(q, uv, argb(rgb, a * quarter(1 + facing)), false);
            }
        }
    }

    static void ground(Painter p, double[] at, double half, double turn, int x, int y, int n, int argb) {
        ground(p, at, half, turn, x, y, n, argb, 8);
    }

    static void ground(Painter p, double[] at, double half, double turn, int x, int y, int n, int argb, int cut) {
        if (half <= 0 || (argb >>> 24) < 3) return;
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double step = (double) n / cut;
        for (int i = 0; i < cut; i++) {
            for (int j = 0; j < cut; j++) {
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double u = (i + (k == 1 || k == 2 ? 1 : 0)) * 2.0 / cut - 1;
                    double v = (j + (k < 2 ? 1 : 0)) * 2.0 / cut - 1;
                    q[k * 3] = at[0] + (u * c - v * s) * half;
                    q[k * 3 + 1] = at[1];
                    q[k * 3 + 2] = at[2] + (u * s + v * c) * half;
                }
                p.piece(q, x + i * step, y + j * step, x + (i + 1) * step, y + (j + 1) * step, argb, false);
            }
        }
    }

    static void tube(Painter p, double[][] at, double[] w, double[] run, double fat, int y, int loop, double slide, int argb) {
        int n = at.length - 1;
        double[][][] rim = new double[n + 1][9][];
        for (int i = 0; i <= n; i++) {
            double[] d = norm(sub(at[Math.min(n, i + 1)], at[Math.max(0, i - 1)]));
            double[] eye = sub(p.eye, at[i]);
            double[] front = norm(sub(eye, mul(d, dot(eye, d))));
            double[] across = cross(d, front);
            for (int k = 0; k <= 8; k++) {
                double a = Math.PI * k / 8;
                rim[i][k] = add(at[i], add(mul(across, -Math.cos(a) * w[i] * fat), mul(front, Math.sin(a) * w[i] * fat)));
            }
        }
        for (int i = 0; i < n; i++) {
            double x0 = Math.floor(run[i] - slide);
            double x1 = Math.min(x0 + 16, Math.max(x0 + 1, Math.floor(run[i + 1] - slide)));
            double x = x0 - Math.floor(x0 / loop) * loop;
            int c = MaxMoveFx.fade(argb, quarter((len(sub(at[i], p.eye)) - w[i] - 0.8) / 0.8));
            for (int k = 0; k < 8; k++) {
                p.piece(corners(rim[i][k], rim[i + 1][k], rim[i + 1][k + 1], rim[i][k + 1]), x, y + 4 * k, x + (x1 - x0), y + 4 * k + 4, c,
                        false);
            }
        }
    }

    static void bowl(Painter p, double[] middle, double[] axis, double[][] prof, double turn, int around, int x, int y, int w, int h,
            int argb) {
        double[] a = norm(Math.abs(axis[1]) > 0.95 ? new double[]{1, 0, 0} : cross(axis, new double[]{0, 1, 0}));
        double[] b = cross(a, axis);
        int n = prof.length - 1;
        double wide = (double) w / around;
        double tall = (double) h / n;
        for (int i = 0; i < around; i++) {
            double t0 = turn + 2 * Math.PI * i / around;
            double t1 = t0 + 2 * Math.PI / around;
            double[] d0 = add(mul(a, Math.cos(t0)), mul(b, Math.sin(t0)));
            double[] d1 = add(mul(a, Math.cos(t1)), mul(b, Math.sin(t1)));
            for (int j = 0; j < n; j++) {
                double[] top = add(middle, mul(axis, prof[j][1]));
                double[] low = add(middle, mul(axis, prof[j + 1][1]));
                double[] q = corners(add(low, mul(d0, prof[j + 1][0])), add(low, mul(d1, prof[j + 1][0])), add(top, mul(d1, prof[j][0])),
                        add(top, mul(d0, prof[j][0])));
                double[] mid = {(q[0] + q[6]) / 2, (q[1] + q[7]) / 2, (q[2] + q[8]) / 2};
                p.piece(q, x + i * wide, y + j * tall, x + (i + 1) * wide, y + (j + 1) * tall, MaxMoveFx.fade(argb, near(p, mid)), false);
            }
        }
    }

    static void field(Painter p, Body b, double kt, double u, int gx, int gy, int n, int sx, int sy, int sh, int frames, double tall) {
        double gone = quarter((1.2 - u) / 0.3);
        if (u < 0 || gone <= 0) return;
        double wide = Math.max(1, b.w() * 0.55 / (kt * 0.5));
        double half = kt * wide * (1.3 + 3.9 * outCubic(u / 0.6));
        double lift = 0.014 + kt * 0.0015;
        double[] feet = {b.x(), b.y() + 0.03, b.z()};
        ground(p, feet, half, 0.9, gx, gy, n, argb(0xFFFFFF, gone));
        ground(p, new double[]{feet[0], feet[1] + lift, feet[2]}, half * 0.6, 2.8, gx, gy, n, argb(0xFFFFFF, gone));
        double r = kt * wide * (0.9 + 3.3 * outCubic(u / 0.9));
        double h = kt * tall * (1 - 0.45 * Math.min(1, u));
        wall(p, feet, new double[][]{{r * 1.14, h}, {r, 0}}, 1.3, sx, sy + sh * Math.min(frames - 1, (int) (u / 1.1 * frames)), 256, sh,
                argb(0xFFFFFF, gone), false, BOTH);
    }

    static void sprite(Painter p, double[] at, double halfW, double halfH, double ang, double x, double y, double w, double h, int argb,
            boolean add) {
        if (halfW <= 0 || halfH <= 0) return;
        double c = Math.cos(ang);
        double s = Math.sin(ang);
        plane(p, at, add(mul(p.right, c * halfW), mul(p.up, s * halfW)), add(mul(p.right, -s * halfH), mul(p.up, c * halfH)), x, y, w, h,
                MaxMoveFx.fade(argb, near(p, at)), add);
    }

    static void stand(Painter p, double[] base, double halfW, double tall, double x, double y, double w, double h, int argb, boolean add) {
        if (halfW <= 0 || tall <= 0) return;
        double dx = p.eye[0] - base[0];
        double dz = p.eye[2] - base[2];
        double n = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        double[] mid = {base[0], base[1] + tall / 2, base[2]};
        plane(p, mid, new double[]{dz / n * halfW, 0, -dx / n * halfW}, new double[]{0, tall / 2, 0}, x, y, w, h,
                MaxMoveFx.fade(argb, near(p, mid)), add);
    }

    static void plane(Painter p, double[] at, double[] a, double[] b, double x, double y, double w, double h, int argb, boolean add) {
        p.piece(new double[]{at[0] - a[0] - b[0], at[1] - a[1] - b[1], at[2] - a[2] - b[2], at[0] + a[0] - b[0], at[1] + a[1] - b[1],
                at[2] + a[2] - b[2], at[0] + a[0] + b[0], at[1] + a[1] + b[1], at[2] + a[2] + b[2], at[0] - a[0] + b[0],
                at[1] - a[1] + b[1], at[2] - a[2] + b[2]}, x, y, x + w, y + h, argb, add);
    }

    static double[] across(MaxMoveCam.Shot[] shots, Scene s, Body b, double t) {
        MaxMoveCam.View v = MaxMoveCam.view(shots, s, t);
        double dx = b.x() - v.eye()[0];
        double dz = b.z() - v.eye()[2];
        double n = Math.sqrt(dx * dx + dz * dz);
        return n < 1e-3 ? s.side : new double[]{-dz / n, 0, dx / n};
    }

    static double aged(double t, double born, double life) {
        double u = (t - born) / life;
        return u < 0 || u >= 1 ? -1 : u;
    }
}
