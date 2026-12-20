package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

/**
 * Shapes several Max Moves are built from, using their bigger pieces of the atlas (Painter.piece): cards facing the camera, pieces
 * lying on the ground, low walls, a half sphere and models made of boxes. Every piece is given by its texels x, y (from the top of
 * the atlas) and its size.
 */
final class MoveSheets {
    /** The atlas's texel row these pieces start at. */
    static final int TOP = 380 * CELL;
    static final int NEAR = 1, FAR = 2, BOTH = 3;

    private MoveSheets() {
    }

    /** How much a solid thing half blocks across shows near the camera. It may come closer than light does (Painter.nearFade). */
    static double near(Painter p, double[] at, double half) {
        return quarter((len(sub(at, p.eye)) - half - 0.6) / 0.5);
    }

    /** A piece facing the camera, halfW by halfH blocks, turned ang on screen. */
    static void card(Painter p, double[] at, double halfW, double halfH, double ang, int x, int y, int w, int h, int argb, boolean add) {
        if (halfW <= 0 || halfH <= 0) return;
        double c = Math.cos(ang), s = Math.sin(ang);
        plane(p, at, add(mul(p.right, c * halfW), mul(p.up, s * halfW)), add(mul(p.right, -s * halfH), mul(p.up, c * halfH)), x, y, w, h, argb, add);
    }

    /** A square piece facing the camera. */
    static void card(Painter p, double[] at, double half, double ang, int x, int y, int n, int argb, boolean add) {
        card(p, at, half, half, ang, x, y, n, n, argb, add);
    }

    /** A piece over the parallelogram at ± a ± b. */
    static void plane(Painter p, double[] at, double[] a, double[] b, int x, int y, int w, int h, int argb, boolean add) {
        double[] q = new double[12];
        for (int k = 0; k < 4; k++) {
            double i = k == 1 || k == 2 ? 1 : -1, j = k >= 2 ? 1 : -1;
            for (int d = 0; d < 3; d++) q[k * 3 + d] = at[d] + a[d] * i + b[d] * j;
        }
        p.piece(q, x, y, x + w, y + h, argb, add);
    }

    /** A piece standing up from base, turned to the camera about the vertical. */
    static void pillar(Painter p, double[] base, double halfW, double height, int x, int y, int w, int h, int argb, boolean add) {
        if (halfW <= 0 || height <= 0) return;
        double dx = p.eye[0] - base[0], dz = p.eye[2] - base[2], n = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        plane(p, new double[]{base[0], base[1] + height / 2, base[2]}, new double[]{dz / n * halfW, 0, -dx / n * halfW}, new double[]{0, height / 2, 0}, x, y, w, h, argb, add);
    }

    /** A piece stretched from a to b (its top at b), halfW wide, turned to the camera about its length. */
    static void ribbon(Painter p, double[] a, double[] b, double halfW, int x, int y, int w, int h, int argb, boolean add) {
        double[] d = sub(b, a), mid = mul(add(a, b), 0.5), across = cross(d, sub(p.eye, mid));
        double n = len(across);
        if (halfW <= 0 || len(d) < 1e-6 || n < 1e-9) return;
        plane(p, mid, mul(across, -halfW / n), mul(d, 0.5), x, y, w, h, argb, add);
    }

    /** A square piece lying level round at, in small parts so it sorts behind what stands on it. */
    static void flat(Painter p, double[] at, double half, double turn, int x, int y, int n, int argb, boolean add) {
        flat(p, at, half, turn, 0, 0, x, y, n, argb, add);
    }

    /** The same, its rim raised by lift and tipped by lean. */
    static void flat(Painter p, double[] at, double half, double turn, double lift, double lean, int x, int y, int n, int argb, boolean add) {
        if (half <= 0 || (argb >>> 24) < 3) return;
        double c = Math.cos(turn), s = Math.sin(turn);
        int parts = 8, step = n / parts;
        for (int i = 0; i < parts; i++) {
            for (int j = 0; j < parts; j++) {
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double u = 2.0 * (i + (k == 1 || k == 2 ? 1 : 0)) / parts - 1, v = 2.0 * (j + (k < 2 ? 1 : 0)) / parts - 1;
                    double ox = u * c - v * s, oz = u * s + v * c;
                    q[k * 3] = at[0] + ox * half;
                    q[k * 3 + 1] = at[1] + lift * Math.min(2, ox * ox + oz * oz) + lean * ox * half;
                    q[k * 3 + 2] = at[2] + oz * half;
                }
                p.piece(q, x + i * step, y + j * step, x + (i + 1) * step, y + (j + 1) * step, argb, add);
            }
        }
    }

    /**
     * A low wall round foot, r wide at its foot, r * flare at its top and h high, with the 256 x 32 strip at row y times round it.
     * It thins out near the camera.
     */
    static void wall(Painter p, double[] foot, double r, double flare, double h, double turn, int times, int y, int argb, boolean add, int show) {
        if (r <= 0 || h <= 0 || (argb >>> 24) < 3) return;
        int parts = 32 * times;
        for (int i = 0; i < parts; i++) {
            double a0 = turn + 2 * Math.PI * i / parts, a1 = turn + 2 * Math.PI * (i + 1) / parts, am = (a0 + a1) / 2, top = r * flare;
            double[] mid = {foot[0] + Math.cos(am) * (r + top) / 2, foot[1] + h / 2, foot[2] + Math.sin(am) * (r + top) / 2};
            double[] way = {Math.cos(am) * h, r - top, Math.sin(am) * h};
            if (show != BOTH && dot(way, sub(p.eye, mid)) > 0 != (show == NEAR)) continue;
            double[] q = {foot[0] + Math.cos(a0) * r, foot[1], foot[2] + Math.sin(a0) * r, foot[0] + Math.cos(a1) * r, foot[1], foot[2] + Math.sin(a1) * r,
                    foot[0] + Math.cos(a1) * top, foot[1] + h, foot[2] + Math.sin(a1) * top, foot[0] + Math.cos(a0) * top, foot[1] + h, foot[2] + Math.sin(a0) * top};
            int x = 8 * (i % 32);
            p.piece(q, x, y, x + 8, y + 32, MaxMoveFx.fade(argb, quarter(Math.min(p.nearFade(mid), (len(sub(mid, p.eye)) / h - 1.2) / 0.6))), add);
        }
    }

    /**
     * A half sphere over foot, r wide and h high, in parts of 8 x 8 texels. It's a cube's four sides (a 256 x 32 strip at sides)
     * and top (64 x 64 at topX, topY) blown out round.
     */
    static void shell(Painter p, double[] foot, double r, double h, double turn, int sides, int topX, int topY, int argb, boolean add, int show) {
        if (r <= 0 || h <= 0 || (argb >>> 24) < 3) return;
        for (int face = 0; face < 5; face++) {
            for (int i = 0; i < 8; i++) {
                for (int j = 0; j < (face < 4 ? 4 : 8); j++) {
                    double[] c = new double[12], out = round(face, i + 0.5, j + 0.5, turn);
                    double[][] q = {round(face, i, j + 1, turn), round(face, i + 1, j + 1, turn), round(face, i + 1, j, turn), round(face, i, j, turn)};
                    for (int k = 0; k < 4; k++) {
                        c[k * 3] = foot[0] + q[k][0] * r;
                        c[k * 3 + 1] = foot[1] + q[k][1] * h;
                        c[k * 3 + 2] = foot[2] + q[k][2] * r;
                    }
                    double[] mid = {foot[0] + out[0] * r, foot[1] + out[1] * h, foot[2] + out[2] * r}, way = {out[0] / r, out[1] / h, out[2] / r};
                    if (show != BOTH && dot(way, sub(p.eye, mid)) > 0 != (show == NEAR)) continue;
                    double x = face < 4 ? 64 * face + 8 * i : topX + 8 * i, y = (face < 4 ? sides : topY) + 8 * j;
                    p.piece(c, x, y, x + 8, y + 8, argb, add);
                }
            }
        }
    }

    private static double[] round(int face, double i, double j, double turn) {
        double a = Math.toRadians(i / 8 * 90 - 45), c = Math.cos(turn), s = Math.sin(turn);
        double[] d;
        if (face == 4) d = norm(new double[]{Math.tan(a), 1, Math.tan(Math.toRadians(j / 8 * 90 - 45))});
        else {
            double y = Math.tan(Math.toRadians(45 * (1 - j / 4))) * Math.cos(a), lon = face * Math.PI / 2 + a;
            d = norm(new double[]{Math.cos(lon), y, Math.sin(lon)});
        }
        return new double[]{d[0] * c - d[2] * s, d[1], d[0] * s + d[2] * c};
    }

    /** A box model's skin: the parts of the atlas {x, y, w, h} its sides, tops and undersides are cut from. */
    record Skin(int[] side, int[] top, int[] under) {
        Skin(int[] side, int[] top) {
            this(side, top, side);
        }
    }

    /** The directions right, up and out for a thing turned by yaw, then pitch and roll. */
    static double[][] turned(double yaw, double pitch, double roll) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch), cr = Math.cos(roll), sr = Math.sin(roll);
        double[] x = {cy, 0, sy}, y = {0, 1, 0}, z = {-sy, 0, cy};
        double[] y1 = add(mul(y, cp), mul(z, sp)), z1 = add(mul(z, cp), mul(y, -sp));
        return new double[][]{add(mul(x, cr), mul(y1, sr)), add(mul(y1, cr), mul(x, -sr)), z1};
    }

    /**
     * A model made of boxes, {x0, y0, z0, x1, y1, z1} each in texels of size blocks, placed at at and turned to the directions in
     * way. The texture is laid on by position in the model. Faces are shaded by direction and each box a little differently, so the
     * steps show. Faces hidden inside another box are left out.
     */
    static void model(Painter p, double[] at, double[][] way, double size, int[][] boxes, Skin skin, int high, int argb) {
        if (size <= 0 || (argb >>> 24) < 3) return;
        for (int face = 0; face < 6; face++) {
            int d = face / 2, u = d == 0 ? 2 : 0, v = d == 1 ? 2 : 1, sign = face % 2 == 0 ? 1 : -1;
            double[] out = norm(mul(way[d], sign));
            int[] cut = d != 1 ? skin.side() : sign > 0 ? skin.top() : skin.under();
            double shade = Math.round(16 * (out[1] * out[1] * (out[1] > 0 ? 1 : 0.55) + 0.88 * out[2] * out[2] + 0.72 * out[0] * out[0])) / 16.0;
            for (int n = 0; n < boxes.length; n++) {
                int[] b = boxes[n];
                int colour = MaxMoveFx.shade(argb, Math.min(1, shade) * (1 - 0.07 * (n % 3)));
                int plane = sign > 0 ? b[3 + d] : b[d];
                double[] mid = new double[3];
                mid[d] = plane;
                mid[u] = (b[u] + b[u + 3]) / 2.0;
                mid[v] = (b[v] + b[v + 3]) / 2.0;
                if (dot(out, sub(p.eye, place(at, way, size, mid))) <= 0) continue;
                // in parts of at most 16 texels that start and end where the texture does
                for (int i = b[u]; i < b[u + 3]; ) {
                    int tu = Math.floorMod(i + (d == 1 ? cut[2] / 2 : 37 * face), cut[2]), ni = Math.min(b[u + 3], i + 16 - tu % 16);
                    for (int j = b[v]; j < b[v + 3]; ) {
                        // a side reads down from the model's top, a top along z
                        int nj = d == 1 ? Math.min(b[v + 3], j + 16 - Math.floorMod(j + cut[3] / 2, 16)) : Math.min(b[v + 3], j + 16 - Math.floorMod(j - high, 16));
                        int tv = d == 1 ? Math.floorMod(j + cut[3] / 2, cut[3]) : Math.floorMod(high - nj, cut[3]);
                        mid[u] = (i + ni) / 2.0;
                        mid[v] = (j + nj) / 2.0;
                        if (!inside(boxes, b, d, plane + sign * 0.5, u, i, ni, v, j, nj)) {
                            double[] q = new double[12], c = new double[3];
                            c[d] = plane;
                            for (int k = 0; k < 4; k++) {
                                c[u] = k == 1 || k == 2 ? ni : i;
                                c[v] = k >= 2 == (d != 1) ? nj : j;
                                System.arraycopy(place(at, way, size, c), 0, q, 3 * k, 3);
                            }
                            p.piece(q, cut[0] + tu, cut[1] + tv, cut[0] + tu + ni - i, cut[1] + tv + nj - j, MaxMoveFx.fade(colour, near(p, place(at, way, size, mid), size * 8)), false);
                        }
                        j = nj;
                    }
                    i = ni;
                }
            }
        }
    }

    private static double[] place(double[] at, double[][] way, double size, double[] q) {
        double[] out = new double[3];
        for (int d = 0; d < 3; d++) out[d] = at[d] + size * (way[0][d] * q[0] + way[1][d] * q[1] + way[2][d] * q[2]);
        return out;
    }

    /** Whether another box fully covers this part of a face: at at along axis d, from u0 to u1 and v0 to v1 across it. */
    private static boolean inside(int[][] boxes, int[] but, int d, double at, int u, int u0, int u1, int v, int v0, int v1) {
        for (int[] b : boxes) if (b != but && at > b[d] && at < b[d + 3] && u0 >= b[u] && u1 <= b[u + 3] && v0 >= b[v] && v1 <= b[v + 3]) return true;
        return false;
    }

    /** n tumbling cubes of rock or ice thrown out of a point since seconds ago, up to size across (half). */
    static void chunks(Scene s, Painter p, double[] from, double out, double up, double g, int n, double size, double since, double life, int cell, int[] colours, long salt) {
        if (since < 0 || since > life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + 0.6 * hash(s.seed + salt, i)) / n, v = out * (0.45 + 0.55 * hash(s.seed + salt + 1, i)), rise = up * (0.5 + 0.5 * hash(s.seed + salt + 2, i));
            double y = rise * since - 0.5 * g * since * since, h = size * (0.45 + 0.55 * hash(s.seed + salt + 3, i));
            if (since > 0.2 && from[1] + y < from[1] - size) continue;
            h *= Math.min(1, (life - since) / (life * 0.25));
            double[] at = {from[0] + Math.cos(az) * v * since, from[1] + y, from[2] + Math.sin(az) * v * since};
            if (p.nearFade(at) < 1) continue;
            p.block(cell, at, h, h * 0.75, h * 0.9, i + since * (2 + 3 * hash(s.seed + salt + 4, i)), since * (2 + 3 * hash(s.seed + salt + 5, i)), argb(colours[i % colours.length], 1));
        }
    }
}
