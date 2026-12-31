package dev.raiddenplus.megafight;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

// Rocks, spikes and waves
final class SolidPieces {
    private static final double BOULDER_ROLLS = 1.25;
    private static final int CREST_PANELS = 6;
    private static final int CREST_ROWS = 6;
    private static final double[][] CREST_BENDS = {{-10, -7, -2, 4, 10, 16}, {-28, -15, 2, 34, 86, 146}, {-6, 20, 54, 90, 124, 155}};
    private static final double[] CREST_ROW_HEIGHTS = {0, 0.18, 0.35, 0.52, 0.67, 0.80, 1};
    private static final double[] SPIKE_TIER_WIDTHS = {1, 0.74, 0.48, 0.24};
    private static final double[] SPIKE_TIER_HEIGHTS = {0.36, 0.28, 0.21, 0.15};
    private static final MutableVec[] BOX_AXES = newVectors(3);
    private static final int[] BOX_SIZE = new int[3];
    private static final double[] CREST_UP = new double[CREST_ROWS + 1];
    private static final double[] CREST_FORWARD = new double[CREST_ROWS + 1];

    private SolidPieces() {}

    static void drawCrest(Script script, Layer layer, int frame, double pixelSize, double progress, double age, int argb,
            HandFx.Shot shot) {
        double length = Math.max(1e-6, Math.hypot(forward.x, forward.z));
        double shownHeight = layer.heightKeys == null ? 1 : keyframeValue(layer.heightKeys, progress, 1);
        double bend = layer.bendKeys == null ? 0 : keyframeValue(layer.bendKeys, progress, 1);
        int sizeIndex = layer.picture.closestSize(pieceWidth / pixelSize);
        int columns = layer.picture.widths[sizeIndex];
        int heightPixels = layer.picture.heights[sizeIndex];
        top.set(forward.x / length, 0, forward.z / length);
        if (script.isRolling && layer.trigger == SPENT && shot != null) {
            for (Layer other : script.layers) {
                if (other.drawStyle != CREST || other.trigger != SHOT) continue;
                double flyingBend = keyframeValue(other.bendKeys, Math.min(1, (shot.getEndTime() - shot.startTime) / other.life), 1);
                bend = flyingBend + (bend - flyingBend) * progress * (2 - progress);
            }
        }

        double blend = bend < 1 ? bend : bend - 1;
        double[] fromBend = CREST_BENDS[bend < 1 ? 0 : 1];
        double[] toBend = CREST_BENDS[bend < 1 ? 1 : 2];
        CREST_UP[0] = 0;
        CREST_FORWARD[0] = 0.08 * Math.min(1, bend);
        int highestRow = 0;
        for (int row = 0; row < CREST_ROWS; row++) {
            double lean = Math.toRadians(fromBend[row] + (toBend[row] - fromBend[row]) * blend);
            double rowHeight = CREST_ROW_HEIGHTS[row + 1] - CREST_ROW_HEIGHTS[row];
            CREST_UP[row + 1] = CREST_UP[row] + Math.cos(lean) * rowHeight;
            CREST_FORWARD[row + 1] = CREST_FORWARD[row] + Math.sin(lean) * rowHeight;
            if (CREST_UP[row + 1] > CREST_UP[highestRow] + 1e-3) highestRow = row + 1;
        }

        for (int direction = -1; direction <= 1; direction += 2) {
            double across = 0, back = 0;
            for (int i = 0; i < CREST_PANELS; i++) {
                int fromColumn = columns * i / (2 * CREST_PANELS);
                int toColumn = columns * (i + 1) / (2 * CREST_PANELS);
                int halfColumns = columns / 2;
                double angle = 0.6 * (i + 0.5) / CREST_PANELS;
                double nextAcross = across + Math.cos(angle) * (toColumn - fromColumn) * pixelSize;
                double nextBack = back + Math.sin(angle) * (toColumn - fromColumn) * pixelSize;
                boolean isRight = direction > 0;
                double leftX = across;
                double rightX = nextAcross;
                if (!isRight) {
                    leftX = -nextAcross;
                    rightX = -across;
                }
                double leftBack = 0.3 - (isRight ? back : nextBack);
                double rightBack = 0.3 - (isRight ? nextBack : back);
                int textureX;
                int skyIndex;
                if (isRight) {
                    textureX = halfColumns + fromColumn;
                    skyIndex = CREST_PANELS + i;
                } else {
                    textureX = halfColumns - toColumn;
                    skyIndex = CREST_PANELS - 1 - i;
                }
                double leftHeight = (layer.skyline == null ? 1 : layer.skyline[skyIndex]) * heightPixels;
                double rightHeight = (layer.skyline == null ? 1 : layer.skyline[skyIndex + 1]) * heightPixels;
                for (int row = 0; row < CREST_ROWS; row++) {
                    putCrestCorner(0, leftX, leftBack, leftHeight * shownHeight * pixelSize, row);
                    putCrestCorner(1, rightX, rightBack, rightHeight * shownHeight * pixelSize, row);
                    putCrestCorner(2, rightX, rightBack, rightHeight * shownHeight * pixelSize, row + 1);
                    putCrestCorner(3, leftX, leftBack, leftHeight * shownHeight * pixelSize, row + 1);
                    setPicture(isFacingCamera() && layer.secondPicture != null ? layer.secondPicture : layer.picture, sizeIndex, frame,
                            textureX, 0, textureX + toColumn - fromColumn, heightPixels);
                    double bottomV = UV[1];
                    double topV = UV[5];
                    for (int corner = 0; corner < 4; corner++) {
                        double rowUp = (1 - shownHeight) * 0.35 + CREST_ROW_HEIGHTS[corner < 2 ? row : row + 1] * shownHeight;
                        double cornerHeight = leftHeight;
                        if (corner == 1 || corner == 2) cornerHeight = rightHeight;
                        UV[corner * 2 + 1] = (float) (bottomV + (topV - bottomV) * cornerHeight / heightPixels * rowUp);
                    }
                    sink.quad(CORNERS, UV, argb, layer.isGlowing);
                }
                for (int j = 0; j < 2 && layer.puffPicture != null; j++) {
                    int puffId = skyIndex * 2 + j;
                    double between = (j + 0.2 + 0.6 * random(layer, puffId, 1)) / 2;
                    double puffHeight = (leftHeight + (rightHeight - leftHeight) * between) * shownHeight * pixelSize;
                    double minSize = layer.puffPicture.heights[0];
                    double size = minSize + (layer.puffPicture.heights[layer.puffPicture.heights.length - 1] - minSize)
                            * random(layer, puffId, 2) * Math.min(1, puffHeight / (heightPixels * pixelSize * 0.8));
                    putCrestCorner(0, leftX + (rightX - leftX) * between, leftBack + (rightBack - leftBack) * between, puffHeight,
                            highestRow);
                    scratch.set(CORNERS).add(eye, -1);
                    side.set(eye).add(scratch, 1 - 0.12 / Math.max(0.5, scratch.length()));
                    int puffFrame = (int) (age * (script.isRolling ? 5 : 8) + 8 * random(layer, puffId, 3)) % layer.puffPicture.frameCount;
                    SpritePieces.drawCard(layer.puffPicture, layer.puffPicture.closestSize(size), puffFrame, 0, pixelSize, side, 0, argb,
                            layer.isGlowing);
                }
                across = nextAcross;
                back = nextBack;
            }
        }
    }

    private static void putCrestCorner(int i, double sideways, double back, double height, int row) {
        double forwards = back + CREST_FORWARD[row] * height;
        putCorner(i, piecePos.x - top.z * sideways + top.x * forwards, piecePos.y + CREST_UP[row] * height,
                piecePos.z + top.x * sideways + top.z * forwards);
    }

    private static boolean isFacingCamera() {
        side.set(CORNERS[9] - CORNERS[0] + CORNERS[6] - CORNERS[3], CORNERS[10] - CORNERS[1] + CORNERS[7] - CORNERS[4],
                CORNERS[11] - CORNERS[2] + CORNERS[8] - CORNERS[5]);
        out.set(CORNERS[3] - CORNERS[0] + CORNERS[6] - CORNERS[9], CORNERS[4] - CORNERS[1] + CORNERS[7] - CORNERS[10],
                CORNERS[5] - CORNERS[2] + CORNERS[8] - CORNERS[11]);
        scratch.set(eye.x - (CORNERS[0] + CORNERS[6]) * 0.5, eye.y - (CORNERS[1] + CORNERS[7]) * 0.5,
                eye.z - (CORNERS[2] + CORNERS[8]) * 0.5);
        return face.cross(side, out).dot(scratch) > 0;
    }

    static void setBoxAxes(double yaw, double pitch) {
        double cosYaw = Math.cos(yaw), sinYaw = Math.sin(yaw);
        double cosPitch = Math.cos(pitch), sinPitch = Math.sin(pitch);
        BOX_AXES[0].set(cosYaw, 0, sinYaw);
        BOX_AXES[1].set(-sinYaw * sinPitch, cosPitch, cosYaw * sinPitch);
        BOX_AXES[2].set(-sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch);
    }

    static void drawBoulder(Piece picture, double radius, double pixelSize, MutableVec middle, int argb, long seed) {
        double spacing = radius * 0.42;
        drawBox(picture, pixelSize, middle, radius * 0.8, radius * 0.72, radius * 0.8, argb, seed);
        out.set(middle).add(scratch.sub(BOX_AXES[0], BOX_AXES[2]), spacing).add(BOX_AXES[1], spacing);
        drawBox(picture, pixelSize, out, radius * 0.52, radius * 0.46, radius * 0.5, argb, seed + 1);
        out.set(middle).add(scratch.set(BOX_AXES[0]).mul(spacing), -1.2).add(BOX_AXES[2], spacing)
                .add(scratch.set(BOX_AXES[1]).mul(spacing), -0.6);
        drawBox(picture, pixelSize, out, radius * 0.5, radius * 0.5, radius * 0.46, argb, seed + 2);
    }

    // Draws a boulder rolling to where it lands. A solid one takes over there and they have to face the same way
    static void drawLandingBoulder(Piece picture, double sizeScale, HandFx.Shot shot, int argb) {
        double[] rotation = BoulderShape.getRotation(use.seed);
        setBoxAxes(rotation[0], rotation[1]);
        boolean isFlying = shot != null && shot.isMoving();
        if (isFlying) {
            double length = Math.hypot(shot.velocity[0], shot.velocity[2]);
            double angle = -2 * Math.PI * BOULDER_ROLLS * (1 - clamp01((now - shot.startTime) / shot.life));
            double sideX;
            double sideZ;
            if (length < 1e-6) {
                sideX = 1;
                sideZ = 0;
            } else {
                sideX = shot.velocity[2] / length;
                sideZ = -shot.velocity[0] / length;
            }
            scratch.set(sideX, 0, sideZ);
            for (MutableVec axis : BOX_AXES) axis.rotate(scratch, angle);
        }

        isOpaque = argb >>> 24 == 255;
        to.set(piecePos.x, isFlying ? piecePos.y : piecePos.y + BoulderShape.MIDDLE_HEIGHT * sizeScale, piecePos.z);
        drawBoulder(picture, BoulderShape.WIDTH / 2 * sizeScale, TEXEL * sizeScale, to, argb, BoulderShape.getRotationIndex(use.seed) * 8L);
        isOpaque = false;
    }

    static void drawSpike(Layer layer, Piece picture, int i, double pixelSize, double rise, int argb) {
        double x = piecePos.x - basePos.x, z = piecePos.z - basePos.z;
        double length = Math.hypot(x, z);
        if (length < 1e-3) {
            x = forward.x;
            z = forward.z;
        } else {
            x /= length;
            z /= length;
        }
        double lean = layer.lean * (0.7 + 0.6 * random(layer, i, 13));
        double cos = layer.pointsDown ? -Math.cos(lean) : Math.cos(lean);
        double sin = Math.sin(lean);
        double twist = 0.6 * (random(layer, i, 14) - 0.5);
        double twistCos = Math.cos(twist), twistSin = Math.sin(twist);
        double bottom = -pieceHeight * (1 - rise);
        side.set(-z, 0, x);
        face.set(x * cos, -sin, z * cos);
        BOX_AXES[0].combine(side, twistCos, face, twistSin);
        BOX_AXES[1].set(x * sin, cos, z * sin);
        BOX_AXES[2].combine(face, twistCos, side, -twistSin);
        int tiers = 4;
        if (layer.tiers > 0) tiers = layer.tiers;
        for (int j = 0; j < tiers; j++) {
            double halfHeight = Math.max(1, Math.round((layer.tiers > 0 ? pieceHeight / tiers : pieceHeight * SPIKE_TIER_HEIGHTS[j])
                    / pixelSize)) * pixelSize * 0.5;
            double middle = bottom + halfHeight;
            double halfWidth = pieceWidth * 0.5 * (layer.tiers > 0 ? 1 - j / (tiers + 0.35) : SPIKE_TIER_WIDTHS[j]);
            bottom += 2 * halfHeight;
            if (piecePos.y + (middle + halfHeight) * BOX_AXES[1].y < floorY - 0.1) continue;
            out.set(piecePos).add(BOX_AXES[1], middle)
                    .add(BOX_AXES[0], pieceWidth * 0.5 * 0.22 * (random(layer, i, 15) - 0.5) * j * 4 / tiers);
            drawBox(picture, pixelSize, out, halfWidth, halfHeight, halfWidth * 0.86, argb, i * 8L + j + layer.seed);
        }
    }

    private static void drawBox(Piece picture, double pixelSize, MutableVec middle, double halfWidth, double halfHeight, double halfDepth,
            int argb, long seed) {
        BOX_SIZE[0] = Math.max(1, Math.min(picture.widths[0], (int) Math.round(2 * halfWidth / pixelSize)));
        BOX_SIZE[1] = Math.max(1, Math.min(picture.heights[0], (int) Math.round(2 * halfHeight / pixelSize)));
        BOX_SIZE[2] = Math.max(1, Math.min(picture.widths[0], (int) Math.round(2 * halfDepth / pixelSize)));
        for (int faceIndex = 0; faceIndex < 6; faceIndex++) {
            int axis = faceIndex / 2;
            int widthAxis = axis == 0 ? 2 : 0;
            int heightAxis = axis == 1 ? 2 : 1;
            face.set(BOX_AXES[axis]).mul(faceIndex % 2 == 0 ? 1 : -1);
            centre.set(middle).add(face, BOX_SIZE[axis] * pixelSize * 0.5);
            if (face.dot(scratch.sub(eye, centre)) <= 0) continue;
            int x = (int) (hash(seed, faceIndex * 2L) * (picture.widths[0] - BOX_SIZE[widthAxis] + 1));
            int y = (int) (hash(seed, faceIndex * 2L + 1) * (picture.heights[0] - BOX_SIZE[heightAxis] + 1));
            setPicture(picture, 0, 0, x, y, x + BOX_SIZE[widthAxis], y + BOX_SIZE[heightAxis]);
            double light = 0.82;
            if (face.y > 0.5) light = 1;
            else if (face.y < -0.5) light = 0.5;
            else if (Math.abs(face.x) > Math.abs(face.z)) light = 0.65;
            drawQuad(centre, BOX_AXES[widthAxis], BOX_SIZE[widthAxis] * pixelSize * 0.5, BOX_AXES[heightAxis],
                    BOX_SIZE[heightAxis] * pixelSize * 0.5, shade(argb, light), false);
        }
    }
}
