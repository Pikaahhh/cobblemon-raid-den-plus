package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class GuardPen {
    interface Out {
        void quad(String sheet, double[] corners, float[] uv, int argb, boolean isAdditive);

        default void solid(String sheet, double[] corners, float[] uv, int argb) {
            quad(sheet, corners, uv, argb, false);
        }
    }

    interface Hole {
        boolean findSpan(double z, double[] span);
    }

    record Strip(String texture, int sheetWidth, int sheetHeight, int frameWidth, int frameHeight) {
        Strip { texture = "cobblemon:textures/particle/generic/" + texture + ".png"; }
        int getFrameCount() { return sheetWidth / frameWidth * (sheetHeight / frameHeight); }
    }

    static final double TEXEL = 1 / 16.0;
    static final double TAU = 2 * Math.PI;
    static final double GOLDEN_ANGLE = 2.39996; // Turning by this much each time spreads things out evenly

    static final int WHITE = 0xFFFFFF;
    static final String GROUND_SHEET = "ground";
    static final String GEM_SHEET = "guard_gem";

    private static final double FLOOR_HEIGHT = 0.05;
    private static final double LAYER_HEIGHT = 0.012;
    private static final double FADE_START_DISTANCE = 1.4;
    private static final double FADE_LENGTH = 1.6;

    private static final int GEM_SHEET_WIDTH = 64;
    private static final int GEM_SHEET_HEIGHT = 32;
    private static final int FACET_PIXELS = 14;
    private static final double[] QUARTER_COSINES = {1, 0, -1, 0};
    private static final Hole[] NO_HOLES = {};

    final double[] eye;
    final double[] right, up;
    boolean isGroundHidden;
    private final Out out;
    private final double[] corners = new double[12];
    private final double[] holeSpan = new double[2];
    private final double[] rowSpans = new double[128];
    private final float[] uv = new float[8];
    private Vec3 origin = Vec3.ZERO;
    private double x, y, z;
    private double halfWidth, halfHeight;

    GuardPen(Out out, double[] eye, double[] right, double[] up) {
        this.out = out;
        this.eye = eye;
        this.right = right;
        this.up = up;
    }

    static double getLoopProgress(double time, double period, double offset) {
        double loops = time / period + offset;
        return loops - Math.floor(loops);
    }

    static long getLoopCount(double time, double period, double offset) {
        return (long) Math.floor(time / period + offset);
    }

    static double popIn(double progress) {
        progress = clamp01(progress);
        if (progress < 0.6) return 1.12 * smooth(progress / 0.6);
        return 1.12 - 0.12 * (progress - 0.6) / 0.4;
    }

    GuardPen startFrom(Vec3 pos) {
        origin = pos;
        return at(0, 0, 0);
    }

    GuardPen at(double dx, double dy, double dz) {
        x = origin.x + dx;
        y = origin.y + dy;
        z = origin.z + dz;
        return this;
    }

    GuardPen up(double dy) { return at(0, dy, 0); }
    // Each layer sits a bit higher to stop them flickering
    GuardPen onFloor(double layer) { return up(FLOOR_HEIGHT + LAYER_HEIGHT * layer); }

    GuardPen around(double angle, double distance, double dy) {
        return at(Math.cos(angle) * distance, dy, Math.sin(angle) * distance);
    }

    GuardPen along(double directionX, double directionZ, double forwards, double sideways, double dy) {
        return at(directionX * forwards - directionZ * sideways, dy, directionZ * forwards + directionX * sideways);
    }

    GuardPen moveBy(double dx, double dz) {
        x += dx;
        z += dz;
        return this;
    }

    GuardPen aroundFacingCamera(double angle, double distance) {
        double offsetX = Math.cos(angle) * distance, offsetY = Math.sin(angle) * distance;
        return at(right[0] * offsetX + up[0] * offsetY, right[1] * offsetX + up[1] * offsetY, right[2] * offsetX + up[2] * offsetY);
    }

    GuardPen aroundUpright(double angle, double distance) { return aroundUpright(angle, distance, 0); }

    GuardPen aroundUpright(double angle, double distance, double dy) {
        double offsetX = Math.cos(angle) * distance;
        return at(right[0] * offsetX, Math.sin(angle) * distance + dy, right[2] * offsetX);
    }

    private double distanceToCamera(double dy) {
        double fromCameraX = x - eye[0], fromCameraY = y + dy - eye[1], fromCameraZ = z - eye[2];
        return Math.sqrt(fromCameraX * fromCameraX + fromCameraY * fromCameraY + fromCameraZ * fromCameraZ);
    }

    boolean isCameraWithin(double blocks) { return distanceToCamera(0) < blocks; }

    boolean isCameraAhead(double directionX, double directionZ) {
        return (eye[0] - x) * directionX + (eye[2] - z) * directionZ > 0;
    }

    private double fadeNearCamera(double a) { return fadeNearCamera(0, a); }

    private double fadeNearCamera(double dy, double a) {
        return toQuarters(a * clamp01((distanceToCamera(dy) - FADE_START_DISTANCE) / FADE_LENGTH));
    }

    private void setCorners(double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz) {
        corners[0] = x - ax - bx;
        corners[1] = y - ay - by;
        corners[2] = z - az - bz;
        corners[3] = x + ax - bx;
        corners[4] = y + ay - by;
        corners[5] = z + az - bz;
        corners[6] = x + ax + bx;
        corners[7] = y + ay + by;
        corners[8] = z + az + bz;
        corners[9] = x - ax + bx;
        corners[10] = y - ay + by;
        corners[11] = z - az + bz;
    }

    private void draw(String sheet, int rgb, double a, boolean isAdditive) {
        out.quad(sheet, corners, uv, argb(rgb, a), isAdditive);
    }

    private void drawPlain(String sheet, int rgb, double a, boolean isAdditive) {
        // Fills a shape with one colour. There's a white pixel in the corner of the texture for this
        Arrays.fill(uv, 0.5f / 64);
        draw(sheet, rgb, a, isAdditive);
    }

    void drawDot(double pixels, int rgb, double a) { drawDot(pixels, rgb, a, false); }
    void drawSpark(double pixels, int rgb, double a) { drawDot(pixels, rgb, a, true); }

    private void drawDot(double pixels, int rgb, double a, boolean isAdditive) {
        double halfSize = TEXEL * pixels / 2;
        drawTile(right[0] * halfSize, right[1] * halfSize, right[2] * halfSize, up[0] * halfSize, up[1] * halfSize, up[2] * halfSize, rgb, a,
                isAdditive);
    }

    void drawPlate(double halfSize, int rgb, double a) {
        drawTile(halfSize, 0, 0, 0, 0, halfSize, rgb, a, false);
    }

    void drawTile(double ax, double ay, double az, double bx, double by, double bz, int rgb, double a, boolean isAdditive) {
        if ((a = fadeNearCamera(a)) <= 0) return;
        setCorners(x, y, z, ax, ay, az, bx, by, bz);
        drawPlain("", rgb, a, isAdditive);
    }

    void drawDisc(double radius, double pixelSize, int rgb, double a, boolean isAdditive) {
        int halfRows = (int) Math.round(radius / pixelSize);
        for (int row = -halfRows; row < halfRows; row++) {
            double unitHeight = (row + 0.5) / halfRows;
            double rowOffset = (row + 0.5) * pixelSize;
            double halfRowWidth = Math.round(Math.sqrt(1 - unitHeight * unitHeight) * halfRows) * pixelSize;
            if (halfRowWidth <= 0) continue;
            setCorners(x + up[0] * rowOffset, y + up[1] * rowOffset, z + up[2] * rowOffset, right[0] * halfRowWidth, right[1] * halfRowWidth,
                    right[2] * halfRowWidth, up[0] * pixelSize / 2, up[1] * pixelSize / 2, up[2] * pixelSize / 2);
            drawPlain("", rgb, a, isAdditive);
        }
    }

    void drawStreak(double directionX, double directionY, double directionZ, double length, double width, int rgb, double a) {
        double fromCameraX = x - eye[0], fromCameraY = y - eye[1], fromCameraZ = z - eye[2];
        double crossX = directionY * fromCameraZ - directionZ * fromCameraY;
        double crossY = directionZ * fromCameraX - directionX * fromCameraZ;
        double crossZ = directionX * fromCameraY - directionY * fromCameraX;
        double crossLength = Math.sqrt(crossX * crossX + crossY * crossY + crossZ * crossZ);
        if (crossLength < 1e-6) return;
        double segmentLength = Math.max(TEXEL, Math.round(length / 4 / TEXEL) * TEXEL);
        double headX = x, headY = y, headZ = z;
        int widthInPixels = Math.max(1, (int) Math.round(width / TEXEL));
        for (int i = 0; i < 4; i++) {
            double distanceBack = (i + 0.5) * segmentLength;
            double widthScale = Math.max(1, widthInPixels - i) * TEXEL / 2 / crossLength;
            x = headX - directionX * distanceBack;
            y = headY - directionY * distanceBack;
            z = headZ - directionZ * distanceBack;
            double fadedAlpha = fadeNearCamera(a) * (i < 3 ? 1 : 0.5);
            if (fadedAlpha <= 0) continue;
            setCorners(x, y, z, directionX * segmentLength / 2, directionY * segmentLength / 2, directionZ * segmentLength / 2,
                    crossX * widthScale, crossY * widthScale, crossZ * widthScale);
            drawPlain("", rgb, fadedAlpha, false);
        }
    }

    void drawPanel(double x0, double z0, double x1, double z1, double dy, double height, int rgb, double a) {
        at((x0 + x1) / 2, dy + height / 2, (z0 + z1) / 2);
        if (height > 0) drawTile((x1 - x0) / 2, 0, (z1 - z0) / 2, 0, height / 2, 0, rgb, a, false);
    }

    void drawArc(double startAngle, double endAngle, double radius, double dy, double height, int rgb, double a) {
        drawPanel(Math.cos(startAngle) * radius, Math.sin(startAngle) * radius, Math.cos(endAngle) * radius, Math.sin(endAngle) * radius, dy,
                height, rgb, a);
    }

    void drawHoop(double radius, double dy, double height, int rgb, double a) {
        if (radius < 0.1 || a < 0.02) return;
        int sides = Math.max(12, (int) Math.round(TAU * radius / 0.35));
        for (int i = 0; i < sides; i++) drawArc(TAU * i / sides, TAU * (i + 1) / sides, radius, dy, height, rgb, a);
    }

    static Hole createDiscHole(double x, double z, double radius) {
        return (rowZ, span) -> {
            double offsetZ = rowZ - z;
            double halfRowWidth = Math.sqrt(radius * radius - offsetZ * offsetZ);
            span[0] = x - halfRowWidth;
            span[1] = x + halfRowWidth;
            return Math.abs(offsetZ) < radius;
        };
    }

    // Cuts a hole in a shape on the ground. Each line is the direction it faces (x and z) and how far along it starts
    private static Hole createLinesHole(double x, double z, double... lines) {
        return (rowZ, span) -> {
            span[0] = -1e9;
            span[1] = 1e9;
            for (int i = 0; i < lines.length; i += 3) {
                double normalX = lines[i];
                double distanceLeft = lines[i + 2] - (rowZ - z) * lines[i + 1];
                if (Math.abs(normalX) < 1e-6) {
                    if (distanceLeft > 0) return false;
                } else if (normalX > 0) span[0] = Math.max(span[0], x + distanceLeft / normalX);
                else span[1] = Math.min(span[1], x + distanceLeft / normalX);
            }
            return true;
        };
    }

    static Hole createPatchHole(double... outline) {
        double minZ = Math.min(Math.min(outline[1], outline[3]), Math.min(outline[5], outline[7]));
        double maxZ = Math.max(Math.max(outline[1], outline[3]), Math.max(outline[5], outline[7]));
        return (rowZ, span) -> {
            if (rowZ < minZ || rowZ >= maxZ) return false;
            span[0] = 1e9;
            span[1] = -1e9;
            for (int i = 0, length = outline.length; i < length; i += 2) {
                double x0 = outline[i], z0 = outline[i + 1];
                double x1 = outline[(i + 2) % length], z1 = outline[(i + 3) % length];
                if ((z0 <= rowZ) == (z1 <= rowZ)) continue;
                double x = x0 + (x1 - x0) * (rowZ - z0) / (z1 - z0);
                span[0] = Math.min(span[0], x);
                span[1] = Math.max(span[1], x);
            }
            return span[1] > span[0];
        };
    }

    static Hole createStripHole(double x0, double z0, double x1, double z1, double width) {
        double length = Math.max(1e-6, Math.hypot(x1 - x0, z1 - z0));
        double sideX = -(z1 - z0) / length * width / 2, sideZ = (x1 - x0) / length * width / 2;
        return createPatchHole(x0 + sideX, z0 + sideZ, x1 + sideX, z1 + sideZ, x1 - sideX, z1 - sideZ, x0 - sideX, z0 - sideZ);
    }

    void drawRing(double inner, double outer, int rgb, double a) {
        drawGround(inner, outer, NO_HOLES, false, rgb, a);
    }

    void drawArea(double inner, double outer, double directionX, double directionZ, double startDistance, double endDistance, int rgb,
            double a) {
        drawGround(inner, outer, new Hole[]{createLinesHole(x, z, directionX, directionZ, startDistance, -directionX, -directionZ,
                -endDistance)}, true, rgb, a);
    }

    void drawWedge(double inner, double outer, double directionX, double directionZ, double halfAngle, int rgb, double a) {
        double cos = Math.cos(halfAngle), sin = Math.sin(halfAngle);
        drawGround(inner, outer, new Hole[]{createLinesHole(x, z, directionX * sin - directionZ * cos, directionZ * sin + directionX * cos,
                0, directionX * sin + directionZ * cos, directionZ * sin - directionX * cos, 0)}, true, rgb, a);
    }

    void drawGround(double inner, double outer, Hole[] holes, boolean drawsInside, int rgb, double a) {
        if (outer <= 0 || a < 0.02 || isGroundHidden) return;

        double pixelSize = outer > 3.2 ? 2 * TEXEL : TEXEL;
        int colour = argb(rgb, a);
        for (int rowIndex = (int) Math.floor((z - outer) / pixelSize); rowIndex <= (int) Math.floor((z + outer) / pixelSize); rowIndex++) {
            double rowZ = (rowIndex + 0.5) * pixelSize;
            double rowOffset = rowZ - z;
            if (Math.abs(rowOffset) >= outer) continue;
            double outerHalfWidth = Math.sqrt(outer * outer - rowOffset * rowOffset);
            double innerHalfWidth = 0;
            if (Math.abs(rowOffset) < inner) innerHalfWidth = Math.sqrt(inner * inner - rowOffset * rowOffset);
            int count = 0;
            rowSpans[count++] = x - outerHalfWidth;
            if (innerHalfWidth > 0) {
                innerHalfWidth = Math.max(-outerHalfWidth, Math.min(innerHalfWidth, outerHalfWidth - pixelSize));
                rowSpans[count++] = x - innerHalfWidth;
                rowSpans[count++] = x + innerHalfWidth;
            }
            rowSpans[count++] = x + outerHalfWidth;
            for (Hole hole : holes) {
                if (!hole.findSpan(rowZ, holeSpan)) continue;
                for (int i = 0, countBefore = count; i < countBefore; i += 2) {
                    double spanStart = rowSpans[i];
                    double spanEnd = rowSpans[i + 1];
                    if (drawsInside) drawSpan(Math.max(spanStart, holeSpan[0]), Math.min(spanEnd, holeSpan[1]), rowZ, pixelSize, colour);
                    if (drawsInside || holeSpan[1] <= spanStart || holeSpan[0] >= spanEnd) continue;
                    rowSpans[i + 1] = Math.max(spanStart, holeSpan[0]);
                    if (holeSpan[1] < spanEnd && count < rowSpans.length) {
                        rowSpans[count++] = holeSpan[1];
                        rowSpans[count++] = spanEnd;
                    }
                }
            }
            if (!drawsInside) {
                for (int i = 0; i < count; i += 2) drawSpan(rowSpans[i], rowSpans[i + 1], rowZ, pixelSize, colour);
            }
        }
    }

    private void drawSpan(double x0, double x1, double rowZ, double pixelSize, int colour) {
        x0 = Math.round(x0 / pixelSize) * pixelSize;
        x1 = Math.round(x1 / pixelSize) * pixelSize;
        if (x1 - x0 < pixelSize * 0.5) return;
        setCorners((x0 + x1) / 2, y, rowZ, (x1 - x0) / 2, 0, 0, 0, 0, pixelSize / 2);
        Arrays.fill(uv, 0.5f / 64);
        out.quad(GROUND_SHEET, corners, uv, colour, false);
    }

    private double pickPicture(String sheet, String name, double size, int direction, int frame, double a) {
        FxScripts.Piece picture = a < 0.02 ? null : FxScripts.getPiece(sheet, name);
        if (picture == null) return 0;
        double pixelSize = size / TEXEL > picture.largestSize * 1.15 ? 2 * TEXEL : TEXEL;
        int sizeIndex = picture.closestSize(size / pixelSize);
        halfWidth = picture.widths[sizeIndex] * pixelSize / 2;
        halfHeight = picture.heights[sizeIndex] * pixelSize / 2;
        setUv(picture, sizeIndex, (picture.turnCount == 4 ? direction * picture.frameCount : 0) + Math.floorMod(frame, picture.frameCount));
        return pixelSize;
    }

    private void setUv(FxScripts.Piece picture, int sizeIndex, int frame) {
        setUv(picture.sheetX[sizeIndex] + frame % picture.columns[sizeIndex] * picture.frameSpacing[sizeIndex],
                picture.sheetY[sizeIndex] + frame / picture.columns[sizeIndex] * picture.heights[sizeIndex], picture.widths[sizeIndex],
                picture.heights[sizeIndex], picture.pixelU, picture.pixelV);
    }

    private void setUv(float u, float v, int width, int height, float uPerPixel, float vPerPixel) {
        float inset = 0.01f;
        uv[0] = uv[6] = (u + inset) * uPerPixel;
        uv[2] = uv[4] = (u + width - inset) * uPerPixel;
        uv[1] = uv[3] = (v + height - inset) * vPerPixel;
        uv[5] = uv[7] = (v + inset) * vPerPixel;
    }

    void drawSprite(String sheet, String name, double size, double a) {
        drawSprite(sheet, name, size, 0, 0, WHITE, a, false);
    }

    void drawSprite(String sheet, String name, double size, int turnStep, int frame, double a) {
        drawSprite(sheet, name, size, turnStep, frame, WHITE, a, false);
    }

    void drawGlow(String name, double size, int rgb, double a) {
        drawSprite("moves", name, size, 0, 0, rgb, a, true);
    }

    // Draws a picture that can be turned. 16 turnSteps is all the way around
    void drawSprite(String sheet, String name, double size, int turnStep, int frame, int rgb, double a, boolean isAdditive) {
        size = Math.min(size, (isAdditive ? 0.5 : 0.65) * distanceToCamera(0));
        if (pickPicture(sheet, name, size, turnStep & 3, frame, a = fadeNearCamera(a)) > 0) {
            drawTurned(sheet, turnStep >> 2, rgb, a, isAdditive);
        }
    }

    void drawStrip(Strip strip, double size, int quarters, int frame, int rgb, double a, boolean isAdditive) {
        if ((a = fadeNearCamera(a)) <= 0) return;
        halfWidth = Math.min(size, (isAdditive ? 0.6 : 0.75) * distanceToCamera(0)) / 2;
        halfHeight = halfWidth * strip.frameHeight / strip.frameWidth;
        int columns = strip.sheetWidth / strip.frameWidth;
        int frameIndex = Math.floorMod(frame, strip.getFrameCount());
        setUv(frameIndex % columns * strip.frameWidth, frameIndex / columns * strip.frameHeight, strip.frameWidth, strip.frameHeight,
                1f / strip.sheetWidth, 1f / strip.sheetHeight);
        drawTurned(strip.texture, quarters, rgb, a, isAdditive);
    }

    private void drawTurned(String sheet, int quarters, int rgb, double a, boolean isAdditive) {
        double cos = QUARTER_COSINES[quarters & 3], sin = QUARTER_COSINES[quarters + 3 & 3];
        setCorners(x, y, z, (right[0] * cos - up[0] * sin) * halfWidth, (right[1] * cos - up[1] * sin) * halfWidth,
                (right[2] * cos - up[2] * sin) * halfWidth, (up[0] * cos + right[0] * sin) * halfHeight,
                (up[1] * cos + right[1] * sin) * halfHeight, (up[2] * cos + right[2] * sin) * halfHeight);
        draw(sheet, rgb, a, isAdditive);
    }

    void drawUpright(String sheet, String name, double height, int frame) {
        drawUpright(sheet, name, height, frame, WHITE, 1, false);
    }

    void drawUpright(String sheet, String name, double height, int frame, int rgb, double a) {
        drawUpright(sheet, name, height, frame, rgb, a, false);
    }

    void drawHanging(String sheet, String name, double height, int frame) {
        drawUpright(sheet, name, height, frame, WHITE, 1, true);
    }

    private void drawUpright(String sheet, String name, double height, int frame, int rgb, double a, boolean isHanging) {
        double fromCameraX = x - eye[0], fromCameraZ = z - eye[2];
        double distance = Math.hypot(fromCameraX, fromCameraZ);
        if (distance < 1e-6 || pickPicture(sheet, name, height, 0, frame, a = fadeNearCamera(height / 2, a)) == 0) return;
        setCorners(x, y + halfHeight, z, -fromCameraZ / distance * halfWidth, 0, fromCameraX / distance * halfWidth, 0,
                isHanging ? -halfHeight : halfHeight, 0);
        draw(sheet, rgb, a, false);
    }

    void drawAcross(String sheet, String name, double acrossX, double acrossZ, double startShare, double endShare, double height,
            int frame) {
        double a = fadeNearCamera(height / 2, 1);
        FxScripts.Piece picture = FxScripts.getPiece(sheet, name);
        if (picture == null || a <= 0) return;
        setUv(picture, 0, Math.floorMod(frame, picture.frameCount));
        float u = uv[0];
        float uWidth = uv[2] - u;
        uv[0] = uv[6] = u + uWidth * (float) startShare;
        uv[2] = uv[4] = u + uWidth * (float) endShare;
        setCorners(x, y + height / 2, z, acrossX, 0, acrossZ, 0, height / 2, 0);
        draw(sheet, WHITE, a, false);
    }

    void drawPlane(String sheet, String name, double directionX, double directionZ, double size, int frame) {
        double a = fadeNearCamera(1);
        if (pickPicture(sheet, name, size, 0, frame, a) == 0) return;
        setCorners(x, y, z, directionX * halfWidth, 0, directionZ * halfWidth, 0, halfHeight, 0);
        draw(sheet, WHITE, a, false);
    }

    void drawFlat(String sheet, String name, double size, int quarters, int frame, double a) {
        double pixelSize = pickPicture(sheet, name, size, 0, frame, a);
        double cos = QUARTER_COSINES[quarters & 3], sin = QUARTER_COSINES[quarters + 3 & 3];
        if (pixelSize == 0) return;
        setCorners(Math.round(x / pixelSize) * pixelSize, y, Math.round(z / pixelSize) * pixelSize, cos * halfWidth, 0, sin * halfWidth,
                -sin * halfHeight, 0, cos * halfHeight);
        draw(sheet, WHITE, a, false);
    }

    void drawQuarters(String sheet, String name, double radius, int frame, int rgb, double a) {
        double pixelSize = pickPicture(sheet, name, radius, 0, frame, a);
        if (pixelSize <= 0) return;
        for (int i = 0; i < 4; i++) {
            double cos = QUARTER_COSINES[i] * halfWidth, sin = QUARTER_COSINES[i + 3 & 3] * halfWidth;
            setCorners(Math.round(x / pixelSize) * pixelSize + cos - sin, y, Math.round(z / pixelSize) * pixelSize + sin + cos, cos, 0, sin,
                    sin, 0, -cos);
            draw(sheet, rgb, a, false);
        }
    }

    void drawCrossed(String sheet, String name, Vec3 direction, double size, double angle) {
        FxScripts.Piece picture = FxScripts.getPiece(sheet, name);
        double a = fadeNearCamera(1);
        double horizontalLength = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        double halfSize = size / 2;
        if (picture == null || a <= 0) return;
        double sideX;
        double sideZ;
        if (horizontalLength < 1e-3) {
            sideX = 1;
            sideZ = 0;
        } else {
            sideX = -direction.z / horizontalLength;
            sideZ = direction.x / horizontalLength;
        }

        double upX = -direction.y * sideZ, upY = direction.x * sideZ - direction.z * sideX, upZ = direction.y * sideX;
        setUv(picture, picture.closestSize(size / TEXEL), 0);
        for (int i = 0; i < 2; i++) {
            double cos = Math.cos(angle + i * Math.PI / 2) * halfSize, sin = Math.sin(angle + i * Math.PI / 2) * halfSize;
            setCorners(x, y, z, sideX * cos + upX * sin, upY * sin, sideZ * cos + upZ * sin, direction.x * halfSize, direction.y * halfSize,
                    direction.z * halfSize);
            draw(sheet, WHITE, a, false);
        }
    }

    void drawBox(String sheet, String name, double halfX, double halfY, double halfZ, double yaw, double lean, long seed, int rgb) {
        FxScripts.Piece picture = FxScripts.getPiece(sheet, name);
        double a = fadeNearCamera(1);
        if (picture == null || a <= 0) return;

        double pixelSize = TEXEL;
        if (Math.max(halfX, Math.max(halfY, halfZ)) * 2 / TEXEL > picture.widths[0]) pixelSize = 2 * TEXEL;
        double cosYaw = Math.cos(yaw), sinYaw = Math.sin(yaw);
        double cosLean = Math.cos(lean), sinLean = Math.sin(lean);
        double[][] axes = {{cosYaw * cosLean, sinLean, sinYaw * cosLean}, {-cosYaw * sinLean, cosLean, -sinYaw * sinLean},
                {-sinYaw, 0, cosYaw}};
        double[] halfSizes = {halfX, halfY, halfZ};
        for (int face = 0; face < 6; face++) {
            int axis = face >> 1;
            int widthAxis = axis == 0 ? 2 : 0;
            int heightAxis = axis == 1 ? 2 : 1;
            int faceSign = (face & 1) == 0 ? 1 : -1;
            double normalX = axes[axis][0] * faceSign;
            double normalY = axes[axis][1] * faceSign;
            double normalZ = axes[axis][2] * faceSign;
            double middleX = x + normalX * halfSizes[axis];
            double middleY = y + normalY * halfSizes[axis];
            double middleZ = z + normalZ * halfSizes[axis];
            if (normalX * (eye[0] - middleX) + normalY * (eye[1] - middleY) + normalZ * (eye[2] - middleZ) <= 0) continue;
            int textureWidth = Math.max(1, Math.min(picture.widths[0], (int) Math.round(2 * halfSizes[widthAxis] / pixelSize)));
            int textureHeight = Math.max(1, Math.min(picture.heights[0], (int) Math.round(2 * halfSizes[heightAxis] / pixelSize)));
            double[] acrossAxis = axes[widthAxis];
            double[] upAxis = axes[heightAxis];
            setCorners(middleX, middleY, middleZ, acrossAxis[0] * halfSizes[widthAxis], acrossAxis[1] * halfSizes[widthAxis],
                    acrossAxis[2] * halfSizes[widthAxis], upAxis[0] * halfSizes[heightAxis], upAxis[1] * halfSizes[heightAxis],
                    upAxis[2] * halfSizes[heightAxis]);
            setUv(picture.sheetX[0] + (int) (hash(seed, face * 2L) * (picture.widths[0] - textureWidth + 1)),
                    picture.sheetY[0] + (int) (hash(seed, face * 2L + 1) * (picture.heights[0] - textureHeight + 1)), textureWidth,
                    textureHeight, picture.pixelU, picture.pixelV);
            double brightness = Math.abs(normalX) > Math.abs(normalZ) ? 0.65 : 0.82;
            if (normalY > 0.5) brightness = 1;
            else if (normalY < -0.5) brightness = 0.5;

            int shadedColour = mixRgb(0, rgb, brightness);
            if (a < 1) draw(sheet, shadedColour, a, false);
            else out.solid(sheet, corners, uv, argb(shadedColour, 1));
        }
    }

    void drawFacet(double[][] triangle, double[] middle, double size, double radius, int crackStage, int rgb, double a) {
        for (int i = 0; i < 4; i++) {
            double[] corner = triangle[Math.min(i, 2)];
            corners[i * 3] = x + (middle[0] + (corner[0] - middle[0]) * size) * radius;
            corners[i * 3 + 1] = y + (middle[1] + (corner[1] - middle[1]) * size) * radius;
            corners[i * 3 + 2] = z + (middle[2] + (corner[2] - middle[2]) * size) * radius;
        }

        x = (corners[0] + corners[3] + corners[6]) / 3;
        y = (corners[1] + corners[4] + corners[7]) / 3;
        z = (corners[2] + corners[5] + corners[8]) / 3;
        double fadedAlpha = fadeNearCamera(1);
        if (fadedAlpha <= 0) return;
        float u = crackStage * (FACET_PIXELS + 1f);
        float inset = 0.3f;
        uv[0] = (u + inset) / GEM_SHEET_WIDTH;
        uv[1] = uv[3] = (FACET_PIXELS - inset) / GEM_SHEET_HEIGHT;
        uv[2] = (u + FACET_PIXELS - inset) / GEM_SHEET_WIDTH;
        uv[4] = uv[6] = (u + FACET_PIXELS / 2f) / GEM_SHEET_WIDTH;
        uv[5] = uv[7] = inset / GEM_SHEET_HEIGHT;
        draw(GEM_SHEET, rgb, a * fadedAlpha, false);
    }

    int getTurnStep(double directionX, double directionY, double directionZ) {
        return (int) Math.round(Math.atan2(directionX * right[0] + directionY * right[1] + directionZ * right[2],
                directionX * up[0] + directionY * up[1] + directionZ * up[2]) / (TAU / 16));
    }
}
