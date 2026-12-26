package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

/** Draws the effects of moves without a look of their own. */
final class PixelPainter extends MaxMoveFx.Painter {
    static final int[] SIZES = {3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32, 48};
    static final int WIDE = 2048;
    static final int HIGH = 1024;
    private static final int CELLS = 256;
    private static final int WHOLE = 10;
    private static final double TURN = Math.PI / 8;
    private static final int[] TOP = new int[SIZES.length];
    private static final int ACROSS = 8;
    private static final int CELL = 32;
    private static final int ATLAS_W = 256;
    private static final int ATLAS_H = 1024;

    static {
        for (int i = 1; i < SIZES.length; i++) {
            int cols = WIDE / SIZES[i - 1];
            TOP[i] = TOP[i - 1] + (CELLS + cols - 1) / cols * SIZES[i - 1];
        }
    }

    private final MaxMoveFx.Sink cells;
    private final double[] p = new double[12];
    private final float[] uv = new float[8];

    PixelPainter(MaxMoveFx.Sink out, MaxMoveFx.Sink cells, double[] eye, double[] right, double[] up) {
        super(out, eye, right, up);
        this.cells = cells;
    }

    private static int nearest(double texels) {
        int best = 0;
        for (int i = 1; i < SIZES.length; i++) {
            if (Math.abs(SIZES[i] - texels) < Math.abs(SIZES[best] - texels)) best = i;
        }
        return best;
    }

    private static double step(double ang) {
        return Math.round(ang / TURN) * TURN;
    }

    @Override
    public void spin(int cell, double[] at, double half, double ang, int argb, boolean add) {
        super.spin(cell, at, half, step(ang), argb, add);
    }

    @Override
    public void flat(int cell, double[] at, double half, double ang, int argb, boolean add) {
        FxScripts.Piece ring = cell == MaxMoveFx.RING ? FxScripts.piece("ring") : null;
        if (ring == null || FxScript.sink == null) {
            super.flat(cell, at, half, step(ang), argb, add);
            return;
        }
        if (half <= 0 || argb >>> 24 < 3) return;
        double px = 2 * half / FxScript.TEXEL > ring.largest * 1.1 ? 2 * FxScript.TEXEL : FxScript.TEXEL;
        int k = ring.pick(2 * half / px);
        double h = ring.w[k] * px * 0.5;
        put(at, h, 0, 0, 0, 0, h);
        piece(ring, k, 0);
        FxScript.sink.quad(p, uv, argb, add);
    }

    @Override
    public void pillar(int cell, double[] base, double halfW, double height, int argb, boolean add) {
        if (halfW <= 0 || height <= 0 || argb >>> 24 < 3) return;
        int i = nearest(height / FxScript.TEXEL);
        double half = SIZES[i] * FxScript.TEXEL * 0.5;
        super.pillar(cell, base, half, half * 2, argb, add);
    }

    @Override
    public void ribbon(int cell, double[] a, double[] b, double halfW, int argb, boolean add) {
        FxScripts.Piece bolt = (cell & ~MaxMoveFx.STILL) == MaxMoveFx.BOLT ? FxScripts.piece("bolt") : null;
        if (bolt == null || FxScript.sink == null) {
            super.ribbon(cell, a, b, halfW, argb, add);
            return;
        }
        if (halfW <= 0 || argb >>> 24 < 3) return;
        double dx = b[0] - a[0];
        double dy = b[1] - a[1];
        double dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double px = FxScript.TEXEL;
        if (len < px) return;
        double mx = (a[0] + b[0]) / 2 - eye[0];
        double my = (a[1] + b[1]) / 2 - eye[1];
        double mz = (a[2] + b[2]) / 2 - eye[2];
        double cx = dy * mz - dz * my;
        double cy = dz * mx - dx * mz;
        double cz = dx * my - dy * mx;
        double n = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (n < 1e-6) return;
        int k = bolt.pick(Math.min(len, 3) / px);
        int pieces = Math.max(1, (int) Math.round(len / (bolt.h[k] * px)));
        double hw = bolt.w[k] * px * 0.5 / n;
        double hl = bolt.h[k] * px * 0.5 / len;
        double[] mid = new double[3];
        for (int i = 0; i < pieces; i++) {
            double f = (i + 0.5) / pieces;
            mid[0] = a[0] + dx * f;
            mid[1] = a[1] + dy * f;
            mid[2] = a[2] + dz * f;
            put(mid, cx * hw, cy * hw, cz * hw, dx * hl, dy * hl, dz * hl);
            piece(bolt, k, Math.floorMod((int) Math.floor(clock * 20 + phase * 4) + i, bolt.n));
            FxScript.sink.quad(p, uv, argb, add);
        }
    }

    @Override
    public void quad(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
        double la = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        double lb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
        double side = 2 * Math.max(la, lb);
        if (la < 1e-6 || lb < 1e-6) return;
        int c = frame(cell) & ~MaxMoveFx.STILL;
        int most = SIZES[SIZES.length - 1];
        double px = side / FxScript.TEXEL <= most * 1.15 ? FxScript.TEXEL : 2 * FxScript.TEXEL;
        boolean square = Math.max(la, lb) / Math.min(la, lb) < 1.15;
        if (square && side / px > most * 1.15 || !square && side / px > 32.5) {
            whole(c, at, a, b, argb, add);
            return;
        }
        int i = square ? nearest(side / px) : WHOLE;
        int s = SIZES[i];
        int cols = WIDE / s;
        int nx = square ? s : Math.max(1, (int) Math.round(2 * la / px));
        int ny = square ? s : Math.max(1, (int) Math.round(2 * lb / px));
        double ka = nx * px * 0.5 / la;
        double kb = ny * px * 0.5 / lb;
        put(at, a[0] * ka, a[1] * ka, a[2] * ka, b[0] * kb, b[1] * kb, b[2] * kb);
        int x = c % cols * s + (s - nx) / 2;
        int y = TOP[i] + c / cols * s + (s - ny) / 2;
        uvs(x, y, nx, ny, 1f / WIDE, 1f / HIGH);
        cells.quad(p, uv, argb, add);
    }

    private void whole(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
        put(at, a[0], a[1], a[2], b[0], b[1], b[2]);
        uvs(cell % ACROSS * CELL, cell / ACROSS * CELL, CELL, CELL, 1f / ATLAS_W, 1f / ATLAS_H);
        out.quad(p, uv, argb, add);
    }

    private void put(double[] at, double ax, double ay, double az, double bx, double by, double bz) {
        p[0] = at[0] - ax - bx;
        p[1] = at[1] - ay - by;
        p[2] = at[2] - az - bz;
        p[3] = at[0] + ax - bx;
        p[4] = at[1] + ay - by;
        p[5] = at[2] + az - bz;
        p[6] = at[0] + ax + bx;
        p[7] = at[1] + ay + by;
        p[8] = at[2] + az + bz;
        p[9] = at[0] - ax + bx;
        p[10] = at[1] - ay + by;
        p[11] = at[2] - az + bz;
    }

    private void piece(FxScripts.Piece q, int k, int frame) {
        FxScript.atlas = q.atlas;
        uvs(q.x[k] + frame % q.cols[k] * q.stride[k], q.y[k] + frame / q.cols[k] * q.h[k], q.w[k], q.h[k], q.iw, q.ih);
    }

    private void uvs(int x, int y, int w, int h, float iw, float ih) {
        float e = 0.01f;
        uv[0] = uv[6] = (x + e) * iw;
        uv[2] = uv[4] = (x + w - e) * iw;
        uv[1] = uv[3] = (y + h - e) * ih;
        uv[5] = uv[7] = (y + e) * ih;
    }
}
