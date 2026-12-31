package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Body;

import static dev.raiddenplus.maxmove.MaxMoveFx.FADE_LENGTH;
import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.toQuarters;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

// Tubes and the wake behind something moving
final class TubePieces {
    private static final int WAKE_POINTS = 24;
    private static final int WAKE_STEP_PIXELS = 4;
    private static final int HALF_CIRCLE_PARTS = 8;
    private static final MutableVec[] WAKE_PATH = newVectors(WAKE_POINTS + 1);
    private static final MutableVec[] WAKE_BASES = newVectors(WAKE_POINTS + 1);

    private TubePieces() {}

    static void drawWake(FxScript fx, Layer layer, Piece picture, int frame, double maxLength, double pixelSize, double age,
            int argb) {
        Layer sourceLayer = placedLayer;
        int sourceIndex = placedIndex;
        int pointCount = 1;
        double sourceBornAt = placedBornAt;
        double sourceAge = placedAge;
        double currentTime = now;
        double span = Math.min(layer.wakeSeconds, sourceAge);
        HandFx.Shot shot = placedShot;
        double[] hit = placedHit;
        if (span < 1e-3) return;
        WAKE_PATH[0].set(piecePos);
        WAKE_BASES[0].set(basePos);
        for (; pointCount <= WAKE_POINTS; pointCount++) {
            double secondsAgo = span * pointCount / WAKE_POINTS;
            now = currentTime - secondsAgo;
            double bornAt = sourceLayer.staysUntilEnd ? sourceBornAt - secondsAgo : sourceBornAt;
            if (!fx.place(sourceLayer, sourceIndex, bornAt, sourceAge - secondsAgo, shot, hit)) {
                break;
            }
            WAKE_PATH[pointCount].set(piecePos);
            WAKE_BASES[pointCount].set(basePos);
        }

        now = currentTime;
        double totalLength = 0;
        for (int point = 1; point < pointCount; point++) totalLength += getWakeLegLength(point);
        totalLength = Math.min(totalLength, maxLength);
        int rows = (int) (totalLength / pixelSize);
        int flowedRows = (int) Math.floor(layer.flowSpeed * age / pixelSize);
        int pictureHeight = picture.heights[0], pictureWidth = picture.widths[0];
        int leg = 1;
        int previousRow = 0;
        if (rows < 1) return;
        double pastLength = 0;
        double legLength = getWakeLegLength(1);
        double u0 = picture.sheetX[0] + frame % picture.columns[0] * picture.frameSpacing[0] + pictureWidth * 0.5;
        double v0 = picture.sheetY[0] + (double) (frame / picture.columns[0]) * pictureHeight;
        double fadeDistance = layer.joinsUserToTarget ? FADE_LENGTH : PASS_FADE_DISTANCE;
        MutableVec lastSide = lane.set(right);
        MutableVec[] previousEdge = EDGE_A;
        MutableVec[] currentEdge = EDGE_B;
        atlas = picture.atlasIndex;
        for (int row = 0, step = 0;; step++) {
            while (leg < pointCount - 1 && (pastLength + legLength < row * pixelSize
                    || (layer.homing != null || layer.staysUntilEnd && layer.fadeSeconds > 0) && legLength < 1e-9)) {
                pastLength += legLength;
                legLength = getWakeLegLength(++leg);
            }
            double length = top.sub(WAKE_PATH[leg - 1], WAKE_PATH[leg]).length();
            if (length < 1e-9) return;
            centre.set(WAKE_PATH[leg - 1]).add(top, -(legLength < 1e-9 ? 0 : clamp01((row * pixelSize - pastLength) / legLength)));
            top.div(length);
            if (layer.wakeFacing >= WAKE_TO_CAMERA) {
                side.cross(out.sub(layer.wakeFacing == WAKE_TO_CENTRE ? WAKE_BASES[leg] : eye, centre), top);
            } else if (layer.wakeFacing == WAKE_FLAT) side.set(-top.z, 0, top.x);
            else side.set(-top.x * top.y, 1 - top.y * top.y, -top.z * top.y);
            length = side.length();
            if (length < 0.05) side.set(lastSide);
            else side.div(length);
            face.set(side);
            boolean flips = step > 0 && side.dot(lastSide) < 0;
            if (flips) side.mul(-1);
            if (step > 0) side.add(lastSide, 1.5).div(Math.max(1e-6, side.length()));
            lastSide.set(side);
            int widthPixels = (int) Math.max(1, Math.min(pictureWidth,
                    Math.round(pieceWidth * keyframeValue(layer.shape, 1 - (double) row / rows, 1) / pixelSize)));
            double halfWidth = widthPixels * pixelSize * 0.5;
            currentEdge[0].set(centre).add(side, -halfWidth);
            currentEdge[1].set(centre).add(side, halfWidth);
            if (step > 0) {
                int colour = fadeNearCamera(layer.endAlphas == null ? argb
                        : fadeAlongEnds(layer, argb, 1 - (previousRow + row) * 0.5 / rows), centre, fadeDistance);
                if (colour >>> 24 != 0) {
                    double v = v0 + Math.floorMod(previousRow + flowedRows, pictureHeight);
                    double currentHalf = out.sub(currentEdge[1], currentEdge[0]).length() / pixelSize * 0.5;
                    double previousHalf = out.sub(previousEdge[1], previousEdge[0]).length() / pixelSize * 0.5;
                    setUvs(picture, u0 - currentHalf + 0.01, u0 + currentHalf - 0.01, u0 + previousHalf - 0.01, u0 - previousHalf + 0.01,
                            v + row - previousRow - 0.01, v + 0.01);
                    drawQuad(currentEdge[0], currentEdge[1], previousEdge[1], previousEdge[0], colour, layer.isGlowing);
                }
            }
            if (flips && layer.joinsUserToTarget && layer.wakeFacing == WAKE_TO_CAMERA && row < rows) {
                drawWakeFlip(layer, picture, fadeNearCamera(argb, centre, fadeDistance), halfWidth, u0, widthPixels,
                        v0 + Math.floorMod(row + flowedRows, pictureHeight) + 0.5);
                currentEdge[0].set(centre).add(face, -halfWidth);
                currentEdge[1].set(centre).add(face, halfWidth);
                lastSide.set(face);
            }
            if (row >= rows) return;
            previousRow = row;
            row = Math.min(rows, row + Math.min(WAKE_STEP_PIXELS, pictureHeight - Math.floorMod(row + flowedRows, pictureHeight)));
            MutableVec[] swapped = previousEdge;
            previousEdge = currentEdge;
            currentEdge = swapped;
        }
    }

    private static void drawWakeFlip(Layer layer, Piece picture, int colour, double halfWidth, double u0, int widthPixels, double v) {
        if (colour >>> 24 == 0) return;
        out.sub(eye, centre).div(out.length());
        to.cross(face, out);
        double fromAngle = Math.atan2(side.dot(to), -side.dot(face));
        double u1 = u0 + widthPixels * 0.5 - 0.01;
        setUvs(picture, u1, u1, u0, u0, v, v);
        for (int j = 0; j < HALF_CIRCLE_PARTS; j++) {
            double angle0 = fromAngle + (Math.PI - fromAngle) * j / HALF_CIRCLE_PARTS;
            double angle1 = fromAngle + (Math.PI - fromAngle) * (j + 1) / HALF_CIRCLE_PARTS;
            scratch.set(centre).add(face, -Math.cos(angle0) * halfWidth).add(to, Math.sin(angle0) * halfWidth);
            edge.set(centre).add(face, -Math.cos(angle1) * halfWidth).add(to, Math.sin(angle1) * halfWidth);
            drawQuad(scratch, edge, centre, centre, colour, layer.isGlowing);
        }
    }

    private static double getWakeLegLength(int point) {
        return scratch.sub(WAKE_PATH[point], WAKE_PATH[point - 1]).length();
    }

    private static int fadeAlongEnds(Layer layer, int argb, double along) {
        return scaleAlpha(argb, toQuarters(layer.endAlphas[0] + (layer.endAlphas[1] - layer.endAlphas[0]) * along - 0.02));
    }

    static void drawTube(FxScript fx, Layer layer, Piece picture, int frame, int i, double progress, double pixelSize, double angle,
            double age, int argb, HandFx.Shot shot) {
        CardPieces.orient(layer, i, progress);
        if (layer.reachesTarget && !stretchToTarget(fx, layer, progress, pixelSize, shot)) return;

        if (layer.stopsAtMouth && layer.gripPoint > 0 && (use.mouthPos != null || shot != null)) {
            double roomBehind = out.set(piecePos).add(use.mouthPos != null ? use.mouthPos : shot.from, -1).dot(top) - 0.25;
            pieceHeight = Math.min(pieceHeight, roomBehind / layer.gripPoint);
            if (pieceHeight < pixelSize) return;
        }
        int sideCount = layer.sideCount;
        if (layer.sideCount <= 0) {
            sideCount = 2 * (int) Math.max(4,
                Math.min(8, Math.round(Math.PI * layer.width * layer.widestScale * fullScale * getGirthScale(layer) / (10 * pixelSize))));
        }

        double sideTan = Math.tan(Math.PI / sideCount);
        double widestShape = 0;
        double halfWidth = pieceWidth * 0.5;
        for (double[] keyframe : layer.shape) widestShape = Math.max(widestShape, keyframe[1]);
        if (layer.fadeSeconds > 0 && progress > 0.5 && widestShape > 0) {
            halfWidth = Math.max(halfWidth, pixelSize / (4 * widestShape * sideTan) * 1.001);
        }
        int sidePixels = Math.max(1, (int) Math.round(2 * halfWidth * widestShape * sideTan / pixelSize));
        int pictureWidth = picture.widths[0], pictureHeight = picture.heights[0];
        int pixelsAround = pictureWidth * Math.max(1, Math.round((float) sideCount * sidePixels / pictureWidth));
        int turnedPixels = (int) Math.floor(angle * halfWidth / pixelSize);
        int flowedPixels = (int) Math.floor(layer.flowSpeed * age / pixelSize);
        int parts = layer.endAlphas == null ? 1 : Math.max(1, 4 / (layer.shape.length - 1));
        int rowsDone = 0;
        double height = -layer.gripPoint * pieceHeight;
        double endRadius = 0;
        for (int k = 0; k + 1 < layer.shape.length; k++) {
            double[] startKey = layer.shape[k];
            double[] endKey = layer.shape[k + 1];
            double bottomRadius = Math.round(2 * halfWidth * startKey[1] * sideTan / pixelSize) * pixelSize * 0.5 / sideTan;
            double topRadius = Math.round(2 * halfWidth * endKey[1] * sideTan / pixelSize) * pixelSize * 0.5 / sideTan;
            double slope = topRadius - bottomRadius;
            int rows = Math.max((int) Math.ceil(Math.abs(slope) / pixelSize),
                    (int) Math.round(Math.hypot((endKey[0] - startKey[0]) * pieceHeight, slope) / pixelSize));
            if (rows < 1) continue;
            double sectionHeight = 0;
            if (endKey[0] != startKey[0]) {
                sectionHeight = Math.sqrt(Math.max(0, rows * pixelSize * rows * pixelSize - slope * slope));
            }
            if (k == 0 && layer.secondPicture != null && (layer.closedEnds & NEAR_END) != 0) {
                drawLid(layer, bottomRadius, height, pixelSize, argb, -1);
            }
            face.cross(side, top);
            for (int fromRow = 0, nextRow; fromRow < rows; fromRow = nextRow) {
                int textureRow = Math.floorMod(rowsDone + fromRow - flowedPixels, pictureHeight);
                nextRow = Math.min(rows, fromRow + pictureHeight - textureRow);
                for (int part = parts - 1; part > 0; part--) {
                    if (rows * part / parts > fromRow) nextRow = Math.min(nextRow, rows * part / parts);
                }
                double fromFraction = (double) fromRow / rows;
                double toFraction = (double) nextRow / rows;
                double fromRadius = bottomRadius + slope * fromFraction;
                double toRadius = bottomRadius + slope * toFraction;
                int colour = argb;
                if (layer.endAlphas != null) {
                    colour = fadeAlongEnds(layer, argb, startKey[0] + (endKey[0] - startKey[0]) * (fromFraction + toFraction) * 0.5);
                }
                double v0 = picture.sheetY[0] + (double) (frame / picture.columns[0]) * pictureHeight + pictureHeight - textureRow;
                for (int j = 0; j < sideCount; j++) {
                    double cos = Math.cos(2 * Math.PI * j / sideCount), sin = Math.sin(2 * Math.PI * j / sideCount);
                    out.combine(side, cos, face, sin);
                    edge.combine(face, cos, side, -sin);
                    start.set(piecePos).add(top, height + sectionHeight * fromFraction).add(out, fromRadius);
                    lane.set(piecePos).add(top, height + sectionHeight * toFraction).add(out, toRadius);
                    int sideColour = getTubeSideColour(layer, fadeNearCamera(colour,
                            centre.set((start.x + lane.x) * 0.5, (start.y + lane.y) * 0.5, (start.z + lane.z) * 0.5)),
                            sectionHeight, slope);
                    if (sideColour >>> 24 == 0) continue;
                    double u0 = picture.sheetX[0] + frame % picture.columns[0] * picture.frameSpacing[0]
                            + (Math.floorMod(pixelsAround * j / sideCount - turnedPixels, pictureWidth) + sidePixels * 0.5);
                    for (double left = -sidePixels * 0.5; left < sidePixels * 0.5; left += pictureWidth) {
                        double pictureEnd = Math.min(left + pictureWidth, sidePixels * 0.5) * pixelSize;
                        double wrap = 0;
                        if (left > -sidePixels * 0.5 + 1e-9) wrap = -left - sidePixels * 0.5;
                        double fromLeft = Math.max(left * pixelSize, -fromRadius * sideTan);
                        double fromRight = Math.min(pictureEnd, fromRadius * sideTan);
                        double toLeft = Math.max(left * pixelSize, -toRadius * sideTan), toRight = Math.min(pictureEnd, toRadius * sideTan);
                        if (fromRight <= fromLeft && toRight <= toLeft) continue;
                        fromRight = Math.max(fromLeft, fromRight);
                        toRight = Math.max(toLeft, toRight);
                        double x = u0 + wrap;
                        setUvs(picture, x + fromLeft / pixelSize + 0.01, x + fromRight / pixelSize - 0.01, x + toRight / pixelSize - 0.01,
                                x + toLeft / pixelSize + 0.01, v0 - 0.01, v0 - (nextRow - fromRow) + 0.01);
                        drawQuad(EDGE_A[0].set(start).add(edge, fromLeft), EDGE_A[1].set(start).add(edge, fromRight),
                                EDGE_B[1].set(lane).add(edge, toRight), EDGE_B[0].set(lane).add(edge, toLeft), sideColour, layer.isGlowing);
                    }
                }
            }
            rowsDone += rows;
            height += sectionHeight;
            endRadius = topRadius;
        }
        if (layer.secondPicture != null && (layer.closedEnds & FAR_END) != 0) drawLid(layer, endRadius, height, pixelSize, argb, 1);
    }

    private static boolean stretchToTarget(FxScript fx, Layer layer, double progress, double pixelSize, HandFx.Shot shot) {
        Body target = use.target;
        if (shot != null && fx.script.isLine) {
            fx.followShot(shot, now - shot.startTime);
            top.sub(basePos, piecePos);
        } else if (target != null) {
            top.set(target.x() - piecePos.x, target.y() + target.height() * 0.5 - piecePos.y, target.z() - piecePos.z);
        } else {
            return false;
        }
        double flatLength = Math.hypot(top.x, top.z);
        double distance = top.length();
        pieceHeight = distance * (layer.scaleKeys == null ? 1 : keyframeValue(layer.scaleKeys, progress, 2));
        if (pieceHeight < pixelSize || flatLength < 1e-6) return false;
        side.set(-top.z / flatLength, 0, top.x / flatLength);
        top.div(distance);
        return true;
    }

    private static int getTubeSideColour(Layer layer, int argb, double sectionHeight, double slope) {
        to.combine(out, sectionHeight, top, -slope);
        double facing = to.dot(scratch.sub(eye, start));
        if (layer.showsOnlyInside && facing > 0) return 0;
        if (!layer.isGlowing && !layer.isEvenlyLit && facing < 0) argb = darken(argb, 0.25);
        if (!layer.hasBrightRim) return argb;
        scratch.sub(eye, centre);
        double facingShare = Math.abs(to.dot(scratch)) / Math.max(1e-6, Math.sqrt(to.dot(to) * scratch.dot(scratch)));
        double amount = 0.4;
        if (facingShare < 0.3) amount = 1;
        else if (facingShare < 0.55) amount = 0.65;
        return scaleAlpha(argb, amount);
    }

    private static void drawLid(Layer layer, double radius, double height, double pixelSize, int argb, int direction) {
        if (radius < pixelSize) return;
        centre.set(piecePos).add(top, height);
        drawWhole(layer.secondPicture, layer.secondPicture.closestSize(2 * radius / pixelSize), 0, pixelSize, centre,
                to.set(side).mul(direction), face.cross(side, top).mul(-1), fadeNearCamera(argb, centre), layer.isGlowing);
    }
}
