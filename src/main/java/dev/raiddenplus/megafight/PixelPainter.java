package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.megafight.FxScript.TEXEL;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

final class PixelPainter extends MaxMoveFx.Painter {
    private static final int[] SIZES = {3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32, 48};
    private static final int[] ROW_TOPS = new int[SIZES.length];
    private static final int SHEET_WIDTH = 2048;
    private static final int SHEET_HEIGHT = 1024;
    private static final int CELL_COUNT = 256;
    private static final int MAX_SIZE = 48;
    private static final double TURN_STEP = Math.PI / 8;

    static {
        for (int i = 1; i < SIZES.length; i++) {
            int columns = SHEET_WIDTH / SIZES[i - 1];
            ROW_TOPS[i] = ROW_TOPS[i - 1] + (CELL_COUNT + columns - 1) / columns * SIZES[i - 1];
        }
    }

    private final MaxMoveFx.Sink pixelSink;

    PixelPainter(MaxMoveFx.Sink out, MaxMoveFx.Sink pixelSink, double[] eye, double[] right, double[] up) {
        super(out, eye, right, up);
        this.pixelSink = pixelSink;
    }

    private static int findNearestSize(double texels) {
        int best = 0;
        for (int i = 1; i < SIZES.length; i++) if (Math.abs(SIZES[i] - texels) < Math.abs(SIZES[best] - texels)) best = i;
        return best;
    }

    private static double roundAngle(double angle) { return Math.round(angle / TURN_STEP) * TURN_STEP; }

    @Override
    public void drawTurned(int cell, double[] centre, double halfSize, double angle, int argb, boolean add) {
        super.drawTurned(cell, centre, halfSize, roundAngle(angle), argb, add);
    }

    @Override
    public void drawFlat(int cell, double[] position, double halfSize, double angle, int argb, boolean add) {
        FxScripts.Piece ring = null;
        if (cell == MaxMoveFx.RING) ring = FxScripts.getPiece("ring");
        if (ring == null || FxScript.sink == null) {
            super.drawFlat(cell, position, halfSize, roundAngle(angle), argb, add);
            return;
        }
        if (halfSize <= 0 || argb >>> 24 < 3) return;
        double pixelSize = TEXEL;
        if (2 * halfSize / TEXEL > ring.largestSize * 1.1) pixelSize = 2 * TEXEL;
        int sizeIndex = ring.closestSize(2 * halfSize / pixelSize);
        double halfWidth = ring.widths[sizeIndex] * pixelSize * 0.5;
        setPicture(ring, sizeIndex, 0);
        PieceQuads.drawQuad(centre.set(position), side.set(1, 0, 0), halfWidth, top.set(0, 0, 1), halfWidth, argb, add);
    }

    @Override
    public void drawPillar(int cell, double[] base, double halfWidth, double height, int argb, boolean add) {
        if (halfWidth <= 0 || height <= 0 || argb >>> 24 < 3) return;
        double drawnHeight = SIZES[findNearestSize(height / TEXEL)] * TEXEL;
        super.drawPillar(cell, base, drawnHeight * 0.5, drawnHeight, argb, add);
    }

    @Override
    public void drawRibbon(int cell, double[] a, double[] b, double halfWidth, int argb, boolean add) {
        FxScripts.Piece bolt = null;
        if ((cell & ~MaxMoveFx.STILL) == MaxMoveFx.BOLT) bolt = FxScripts.getPiece("bolt");
        if (bolt == null || FxScript.sink == null) {
            super.drawRibbon(cell, a, b, halfWidth, argb, add);
            return;
        }

        double length = top.set(b).add(a, -1).length();
        if (halfWidth <= 0 || argb >>> 24 < 3 || length < TEXEL) return;
        centre.set((a[0] + b[0]) / 2 - cameraPos[0], (a[1] + b[1]) / 2 - cameraPos[1], (a[2] + b[2]) / 2 - cameraPos[2]);
        double sideLength = side.cross(top, centre).length();
        if (sideLength < 1e-6) return;
        int sizeIndex = bolt.closestSize(Math.min(length, 3) / TEXEL);
        int pieces = Math.max(1, (int) Math.round(length / (bolt.heights[sizeIndex] * TEXEL)));
        for (int i = 0; i < pieces; i++) {
            setPicture(bolt, sizeIndex, Math.floorMod((int) Math.floor(clock * 20 + phase * 4) + i, bolt.frameCount));
            centre.set(a).add(top, (i + 0.5) / pieces);
            PieceQuads.drawQuad(centre, side, bolt.widths[sizeIndex] * TEXEL * 0.5 / sideLength, top,
                    bolt.heights[sizeIndex] * TEXEL * 0.5 / length, argb, add);
        }
    }

    @Override
    public void drawQuad(int cell, double[] position, double[] a, double[] b, int argb, boolean add) {
        double halfLengthA = MaxMoveFx.lengthOf(a);
        double halfLengthB = MaxMoveFx.lengthOf(b);
        double longest = 2 * Math.max(halfLengthA, halfLengthB);
        if (halfLengthA < 1e-6 || halfLengthB < 1e-6) return;

        int frame = getAnimatedCell(cell) & ~MaxMoveFx.STILL;
        double pixelSize = longest / TEXEL <= MAX_SIZE * 1.15 ? TEXEL : 2 * TEXEL;
        boolean isSquare = Math.max(halfLengthA, halfLengthB) / Math.min(halfLengthA, halfLengthB) < 1.15;
        centre.set(position);
        side.set(a);
        top.set(b);
        if (longest / pixelSize > (isSquare ? MAX_SIZE * 1.15 : 32.5)) {
            setCorners(centre, side, 1, top, 1);
            setUvs(frame % 8 * 32, frame / 8 * 32, 32, 32, 256, 1024);
            sink.quad(CORNERS, UV, argb, add);
            return;
        }

        int sizeIndex = isSquare ? findNearestSize(longest / pixelSize) : 10;
        int size = SIZES[sizeIndex];
        int columns = SHEET_WIDTH / size;
        int pixelsWide = size;
        int pixelsHigh = size;
        if (!isSquare) {
            pixelsWide = Math.max(1, (int) Math.round(2 * halfLengthA / pixelSize));
            pixelsHigh = Math.max(1, (int) Math.round(2 * halfLengthB / pixelSize));
        }

        setCorners(centre, side, pixelsWide * pixelSize * 0.5 / halfLengthA, top, pixelsHigh * pixelSize * 0.5 / halfLengthB);
        setUvs(frame % columns * size + (size - pixelsWide) / 2, ROW_TOPS[sizeIndex] + frame / columns * size + (size - pixelsHigh) / 2,
                pixelsWide, pixelsHigh, SHEET_WIDTH, SHEET_HEIGHT);
        pixelSink.quad(CORNERS, UV, argb, add);
    }

    private static void setUvs(int x, int y, int width, int height, int sheetWidth, int sheetHeight) {
        float inset = 0.01f;
        float scaleU = 1f / sheetWidth, scaleV = 1f / sheetHeight;
        UV[0] = UV[6] = (x + inset) * scaleU;
        UV[2] = UV[4] = (x + width - inset) * scaleU;
        UV[1] = UV[3] = (y + height - inset) * scaleV;
        UV[5] = UV[7] = (y + inset) * scaleV;
    }
}
