package dev.raiddenplus.megafight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A fighter's shadow on the arena floor in square pixels, as the arena's one high light throws it. */
public final class ArenaShadow {
    public static final float PIXEL = 1 / 16f;
    static final int CELLS = 320;
    public static final double LIGHT_FALL = 0.613;

    private static final byte[] lit = new byte[CELLS * CELLS];
    private final List<int[]> parts = new ArrayList<>();
    private float floor, lx, lz;
    private int baseX, baseZ, loX, hiX, loZ, hiZ;

    public void begin(double x, double floor, double z, double lx, double lz) {
        Arrays.fill(lit, (byte) 0);
        this.floor = (float) floor;
        this.lx = (float) lx;
        this.lz = (float) lz;
        baseX = (int) Math.floor(x / PIXEL) - CELLS / 2;
        baseZ = (int) Math.floor(z / PIXEL) - CELLS / 2;
        loX = loZ = CELLS;
        hiX = hiZ = -1;
    }

    public void face(double[] p) {
        if (Math.max(Math.max(p[1], p[4]), Math.max(p[7], p[10])) < floor - 0.25) return;
        float[] a = new float[4];
        float[] b = new float[4];
        for (int i = 0; i < 4; i++) {
            double up = Math.max(0, p[i * 3 + 1] - floor);
            a[i] = (float) ((p[i * 3] + up * lx) / PIXEL - baseX);
            b[i] = (float) ((p[i * 3 + 2] + up * lz) / PIXEL - baseZ);
        }
        half(a[0], b[0], a[1], b[1], a[2], b[2]);
        half(a[0], b[0], a[2], b[2], a[3], b[3]);
    }

    private void half(float ax, float ay, float bx, float by, float cx, float cy) {
        float den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy);
        if (Math.abs(den) < 1e-6f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx))));
        int x1 = Math.min(CELLS - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy))));
        int y1 = Math.min(CELLS - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
        float step0 = (by - cy) / den;
        float step1 = (cy - ay) / den;
        float step2 = -step0 - step1;
        for (int y = y0; y <= y1; y++) {
            float at0 = (step0 * (x0 + 0.5f - cx)) + (cx - bx) * (y + 0.5f - cy) / den;
            float at1 = (step1 * (x0 + 0.5f - cx)) + (ax - cx) * (y + 0.5f - cy) / den;
            float at2 = 1 - at0 - at1;
            float from = Math.max(0, Math.max(enters(at0, step0), Math.max(enters(at1, step1), enters(at2, step2))));
            float to = Math.min(x1 - x0, Math.min(leaves(at0, step0), Math.min(leaves(at1, step1), leaves(at2, step2))));
            int first = x0 + (int) Math.ceil(from);
            int last = x0 + (int) Math.floor(to);
            if (from > to || first > last) continue;
            Arrays.fill(lit, y * CELLS + first, y * CELLS + last + 1, (byte) 1);
            loX = Math.min(loX, first);
            hiX = Math.max(hiX, last);
            loZ = Math.min(loZ, y);
            hiZ = Math.max(hiZ, y);
        }
    }

    private static final float EDGE = -0.001f;
    private static final float NEVER = 1e9f;

    private static float enters(float at, float step) {
        if (step > 1e-9f) return (EDGE - at) / step;
        return step < -1e-9f || at >= EDGE ? 0 : NEVER;
    }

    private static float leaves(float at, float step) {
        if (step < -1e-9f) return (EDGE - at) / step;
        return NEVER;
    }

    public void end() {
        parts.clear();
        for (int z = loZ; z <= hiZ; z++) {
            for (int x = loX; x <= hiX; x++) {
                if (lit[z * CELLS + x] != 1) continue;
                int to = x;
                while (to + 1 <= hiX && lit[z * CELLS + to + 1] == 1) {
                    to++;
                }
                int down = z;
                while (down + 1 <= hiZ && run(x, to, down + 1)) {
                    down++;
                }
                for (int k = z; k <= down; k++) {
                    Arrays.fill(lit, k * CELLS + x, k * CELLS + to + 1, (byte) 2);
                }
                parts.add(new int[]{baseX + x, baseZ + z, baseX + to + 1, baseZ + down + 1});
            }
        }
    }

    public void draw(ArenaMesh.Sink out, double cx, double cy, double cz, double strength) {
        int c = ArenaMesh.colour(ArenaMesh.SHADOW, strength, 0);
        float y = (float) (floor - cy) + 0.012f;
        for (int[] p : parts) {
            float x0 = (float) (p[0] * (double) PIXEL - cx);
            float z0 = (float) (p[1] * (double) PIXEL - cz);
            float x1 = (float) (p[2] * (double) PIXEL - cx);
            float z1 = (float) (p[3] * (double) PIXEL - cz);
            out.corner(x0, y, z0, 0, 0, c);
            out.corner(x0, y, z1, 0, 0, c);
            out.corner(x1, y, z1, 0, 0, c);
            out.corner(x1, y, z0, 0, 0, c);
        }
    }

    private boolean run(int x, int to, int z) {
        for (int k = x; k <= to; k++) {
            if (lit[z * CELLS + k] != 1) return false;
        }
        return (x == 0 || lit[z * CELLS + x - 1] != 1) && (to == CELLS - 1 || lit[z * CELLS + to + 1] != 1);
    }
}
