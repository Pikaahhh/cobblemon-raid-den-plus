package dev.raiddenplus.megafight;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.util.BitSet;

public final class ArenaShadow {
    public static final float PIXEL = 1 / 16f;
    static final int CELLS = 320;
    public static final double LIGHT_SLOPE = 0.613;
    // Every row of the shadow has an extra cell that stays empty, or checking one row would run into the next
    private static final int ROW_LENGTH = CELLS + 1;
    private static final float EDGE_TOLERANCE = -0.001f;
    private static final float NEVER = 1e9f;

    private static final BitSet filled = new BitSet(ROW_LENGTH * CELLS + 1);
    private static final float[] cornerX = new float[4];
    private static final float[] cornerZ = new float[4];
    private final IntArrayList rectangles = new IntArrayList();
    private float floorY;
    private float lightX, lightZ;
    private int baseX, baseZ;

    private static int getCell(int x, int z) { return z * ROW_LENGTH + x + 1; }

    public void begin(double x, double floorY, double z, double lightX, double lightZ) {
        filled.clear();
        this.floorY = (float) floorY;
        this.lightX = (float) lightX;
        this.lightZ = (float) lightZ;
        baseX = (int) Math.floor(x / PIXEL) - CELLS / 2;
        baseZ = (int) Math.floor(z / PIXEL) - CELLS / 2;
    }

    public void addFace(double[] corners) {
        if (Math.max(Math.max(corners[1], corners[4]), Math.max(corners[7], corners[10])) < floorY - 0.25) return;
        for (int i = 0; i < 4; i++) {
            double height = Math.max(0, corners[i * 3 + 1] - floorY);
            cornerX[i] = (float) ((corners[i * 3] + height * lightX) / PIXEL - baseX);
            cornerZ[i] = (float) ((corners[i * 3 + 2] + height * lightZ) / PIXEL - baseZ);
        }
        fillTriangle(cornerX[0], cornerZ[0], cornerX[1], cornerZ[1], cornerX[2], cornerZ[2]);
        fillTriangle(cornerX[0], cornerZ[0], cornerX[2], cornerZ[2], cornerX[3], cornerZ[3]);
    }

    private void fillTriangle(float ax, float ay, float bx, float by, float cx, float cy) {
        float determinant = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy);
        if (Math.abs(determinant) < 1e-6f) return;

        int x0 = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx))));
        int x1 = Math.min(CELLS - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy))));
        int y1 = Math.min(CELLS - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
        if (x0 > x1) return;
        float step0 = (by - cy) / determinant;
        float step1 = (cy - ay) / determinant;
        float step2 = -step0 - step1;
        float start0 = step0 * (x0 + 0.5f - cx);
        float start1 = step1 * (x0 + 0.5f - cx);
        for (int y = y0; y <= y1; y++) {
            int row = getCell(0, y);
            // Skip this row if another part of the Pokemon already has its shadow there
            if (filled.nextClearBit(row + x0) > row + x1) continue;
            float weight0 = start0 + (cx - bx) * (y + 0.5f - cy) / determinant;
            float weight1 = start1 + (ax - cx) * (y + 0.5f - cy) / determinant;
            float weight2 = 1 - weight0 - weight1;
            float entry = Math.max(0, Math.max(getEntry(weight0, step0), Math.max(getEntry(weight1, step1), getEntry(weight2, step2))));
            float exit = Math.min(x1 - x0, Math.min(getExit(weight0, step0), Math.min(getExit(weight1, step1), getExit(weight2, step2))));
            int first = x0 + (int) Math.ceil(entry);
            int last = x0 + (int) Math.floor(exit);
            if (entry > exit || first > last) continue;
            filled.set(row + first, row + last + 1);
        }
    }

    private static float getEntry(float weight, float step) {
        if (step > 1e-9f) return (EDGE_TOLERANCE - weight) / step;
        if (step < -1e-9f || weight >= EDGE_TOLERANCE) return 0;
        return NEVER;
    }

    private static float getExit(float weight, float step) {
        if (step < -1e-9f) return (EDGE_TOLERANCE - weight) / step;
        return NEVER;
    }

    public void finish() {
        rectangles.clear();
        for (int cell = filled.nextSetBit(0); cell >= 0; cell = filled.nextSetBit(cell)) {
            int width = filled.nextClearBit(cell) - cell;
            int depth = 1;
            while (isSameRun(cell + depth * ROW_LENGTH, width)) depth++;
            for (int row = 0; row < depth; row++) filled.clear(cell + row * ROW_LENGTH, cell + row * ROW_LENGTH + width);
            int x = baseX + cell % ROW_LENGTH - 1, z = baseZ + cell / ROW_LENGTH;
            rectangles.add(x);
            rectangles.add(z);
            rectangles.add(x + width);
            rectangles.add(z + depth);
        }
    }

    private static boolean isSameRun(int cell, int width) {
        return !filled.get(cell - 1) && filled.nextClearBit(cell) == cell + width;
    }

    public void draw(ArenaMesh.Sink sink, double strength) {
        int colour = ArenaMesh.packColour(ArenaMesh.SHADOW, strength, 0);
        float y = floorY + 0.012f;
        for (int i = 0; i < rectangles.size(); i += 4) {
            float x0 = rectangles.getInt(i) * PIXEL, z0 = rectangles.getInt(i + 1) * PIXEL;
            float x1 = rectangles.getInt(i + 2) * PIXEL, z1 = rectangles.getInt(i + 3) * PIXEL;
            sink.corner(x0, y, z0, 0, 0, colour);
            sink.corner(x0, y, z1, 0, 0, colour);
            sink.corner(x1, y, z1, 0, 0, colour);
            sink.corner(x1, y, z0, 0, 0, colour);
        }
    }
}
