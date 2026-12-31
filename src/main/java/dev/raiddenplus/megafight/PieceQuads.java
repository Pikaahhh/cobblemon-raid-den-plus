package dev.raiddenplus.megafight;

import static dev.raiddenplus.maxmove.MaxMoveFx.HIDDEN_DISTANCE;
import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.mixRgb;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

// What all the pieces of an effect end up getting drawn with
final class PieceQuads {
    static final double[] CORNERS = new double[12];
    static final float[] UV = new float[8];
    static boolean isSolid;

    private PieceQuads() {}

    static int fadeNearCamera(int argb, MutableVec point) {
        return fadeNearCamera(argb, point, PASS_FADE_DISTANCE);
    }

    // Fades anything that's about to go through the camera, in steps of a quarter
    static int fadeNearCamera(int argb, MutableVec point, double fadeDistance) {
        double dx = point.x - eye.x, dy = point.y - eye.y, dz = point.z - eye.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return scaleAlpha(argb, Math.ceil(clamp01(isSolid ? (distance - 0.8) / 0.8 : (distance - HIDDEN_DISTANCE) / fadeDistance) * 4) / 4);
    }

    static int scaleAlpha(int argb, double amount) {
        return (int) ((argb >>> 24) * amount) << 24 | argb & 0xFFFFFF;
    }

    static int darken(int argb, double amount) {
        return argb & 0xFF000000 | mixRgb(argb & 0xFFFFFF, 0, amount);
    }

    static int shade(int argb, double brightness) {
        return argb & 0xFF000000
                | (int) ((argb >> 16 & 255) * brightness) << 16
                | (int) ((argb >> 8 & 255) * brightness) << 8
                | (int) ((argb & 255) * brightness);
    }

    static int shadeByDirection(int argb, MutableVec direction, double brightness) {
        double sideShade = 0.94;
        if (direction.y > 0.5) sideShade = 1;
        else if (direction.y < -0.5) sideShade = 0.7;
        else if (Math.abs(direction.x) > Math.abs(direction.z)) sideShade = 0.85;
        return shade(argb, brightness * sideShade);
    }

    static void setPicture(Piece picture, int sizeIndex, int frame) {
        setPicture(picture, sizeIndex, frame, 0, 0, picture.widths[sizeIndex], picture.heights[sizeIndex]);
    }

    static void setPicture(Piece picture, int sizeIndex, int frame, double x0, double y0, double x1, double y1) {
        float inset = 0.01f;
        float progress = picture.sheetX[sizeIndex] + frame % picture.columns[sizeIndex] * picture.frameSpacing[sizeIndex];
        float v = picture.sheetY[sizeIndex] + frame / picture.columns[sizeIndex] * picture.heights[sizeIndex];
        setUvs(picture, progress + x0 + inset, progress + x1 - inset, progress + x1 - inset, progress + x0 + inset, v + y1 - inset,
                v + y0 + inset);
    }

    static void setUvs(Piece picture, double u0, double u1, double u2, double u3, double lowV, double highV) {
        atlas = picture.atlasIndex;
        UV[0] = (float) u0 * picture.pixelU;
        UV[2] = (float) u1 * picture.pixelU;
        UV[4] = (float) u2 * picture.pixelU;
        UV[6] = (float) u3 * picture.pixelU;
        UV[1] = UV[3] = (float) lowV * picture.pixelV;
        UV[5] = UV[7] = (float) highV * picture.pixelV;
    }

    static void drawWhole(Piece picture, int sizeIndex, int frame, double pixelSize, MutableVec middle, MutableVec widthAxis,
            MutableVec heightAxis, int argb, boolean add) {
        setPicture(picture, sizeIndex, frame);
        drawQuad(middle, widthAxis, picture.widths[sizeIndex] * pixelSize * 0.5, heightAxis, picture.heights[sizeIndex] * pixelSize * 0.5,
                argb, add);
    }

    static void drawQuad(MutableVec c, MutableVec a, double halfWidth, MutableVec b, double halfHeight, int argb, boolean add) {
        setCorners(c, a, halfWidth, b, halfHeight);
        sink.quad(CORNERS, UV, argb, add);
    }

    static void setCorners(MutableVec middle, MutableVec widthAxis, double halfWidth, MutableVec heightAxis, double halfHeight) {
        for (int i = 0; i < 4; i++) {
            double sideways;
            if (i == 1 || i == 2) sideways = halfWidth;
            else sideways = -halfWidth;
            double upwards = i < 2 ? -halfHeight : halfHeight;
            putCorner(i, middle.x + widthAxis.x * sideways + heightAxis.x * upwards,
                    middle.y + widthAxis.y * sideways + heightAxis.y * upwards, middle.z + widthAxis.z * sideways + heightAxis.z * upwards);
        }
    }

    static void drawQuad(MutableVec a, MutableVec b, MutableVec c, MutableVec d, int argb, boolean add) {
        putCorner(0, a);
        putCorner(1, b);
        putCorner(2, c);
        putCorner(3, d);
        sink.quad(CORNERS, UV, argb, add);
    }

    static void putCorner(int i, MutableVec point) { putCorner(i, point.x, point.y, point.z); }

    static void putCorner(int i, double x, double y, double z) {
        CORNERS[i * 3] = x;
        CORNERS[i * 3 + 1] = y;
        CORNERS[i * 3 + 2] = z;
    }
}
