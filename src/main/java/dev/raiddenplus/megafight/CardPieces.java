package dev.raiddenplus.megafight;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

// Flat pieces that can bend, tumble or get held
final class CardPieces {
    private static final double MIN_HELD_FLATNESS = 0.8;
    private static final int CURL_STRIPS = 8;
    private static final int BOWL_CELLS = 6;
    private static final int RIBBON_STEP_PIXELS = 4;
    private static final int[] NO_EDGES = {};

    private CardPieces() {}

    // Where a flat piece has moved to by now. 1 to 3 are right, up, forward and 4 to 6 are pitch, yaw, roll
    static double poseValue(Layer layer, double progress, int column) {
        if (layer.poseKeys == null) return 0;
        return keyframeValue(layer.poseKeys, progress, column);
    }

    private static void applyPose(Layer layer, double progress) { applyPose(layer, progress, 0, 0); }

    private static void applyPose(Layer layer, double progress, double pitch, double yaw) {
        boolean isMirrored = layer.mirrorsForCamera && (layer.drawStyle == PLANE || layer.drawStyle == HELD && layer.standMode == 1)
                && SpritePieces.sideOnScreen() < 0;
        double roll = Math.toRadians(poseValue(layer, progress, 6));
        shiftPiece(poseValue(layer, progress, 1) * scale * (isMirrored ? -1 : 1), poseValue(layer, progress, 2) * scale,
                poseValue(layer, progress, 3) * scale);
        pitch += Math.toRadians(poseValue(layer, progress, 4));
        yaw += Math.toRadians(poseValue(layer, progress, 5));
        side.combine(right, Math.cos(yaw), forward, -Math.sin(yaw));
        top.combine(forward, Math.cos(yaw), right, Math.sin(yaw));
        scratch.combine(up, Math.cos(pitch), top, -Math.sin(pitch));
        top.combine(top, Math.cos(pitch), up, Math.sin(pitch));
        side.combine(side, Math.cos(roll), scratch, -Math.sin(roll));
        if (!isMirrored) return;
        side.add(right, -2 * side.dot(right));
        top.add(right, -2 * top.dot(right));
    }

    static void drawRibbon(Layer layer, Piece picture, int frame, int i, double progress, double pixelSize, double age, int argb) {
        double openness = keyframeValue(layer.ribbonKeys, progress, 1);
        double size = layer.ribbonShape[2] * scale;
        double direction = layer.orbitSpeed < 0 ? -1 : 1;
        double ease = layer.ribbonShape[4];
        double totalHeight = size + (layer.ribbonShape[5] > 0 && use.target != null
                ? Math.max(0, use.target.height() - layer.ribbonShape[5]) : 0);
        double bottomRadius = layer.ribbonShape[0] * scale * openness * getGirthScale(layer);
        double topRadius = layer.ribbonShape[1] * scale * openness * getGirthScale(layer);
        double slope = Math.min(0.9, Math.sin(Math.toRadians(layer.ribbonShape[3])) * totalHeight / Math.max(1e-6, size));
        int sizeIndex = picture.closestSize(pieceHeight / pixelSize);
        int widthPixels = picture.widths[sizeIndex];
        int shownPixels = Math.min(widthPixels, (int) Math.round(widthPixels * keyframeValue(layer.ribbonKeys, progress, 3)));
        double halfHeight = picture.heights[sizeIndex] * pixelSize * 0.5;
        double height = keyframeValue(layer.ribbonKeys, progress, 2) * totalHeight;
        double angle = 2 * Math.PI * (layer.phase + (layer.spawnInterval > 0 ? i * 0.382 : (double) i / Math.max(1, layer.count)))
                + layer.orbitSpeed * age;
        MutableVec[] previousEdge = EDGE_A;
        MutableVec[] currentEdge = EDGE_B;
        for (int from = widthPixels, step = 0;; step++) {
            double heightFraction = clamp01(height / totalHeight);
            double radius = bottomRadius + (topRadius - bottomRadius) * Math.pow(heightFraction, ease);
            double widening = (topRadius - bottomRadius) * ease * Math.pow(Math.max(0.02, heightFraction), ease - 1) / totalHeight;
            double slopeLength = Math.sqrt(1 + widening * widening);
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double tilt = slope * clamp01((height - halfHeight * 0.5) / (3 * halfHeight));
            double tiltCos = Math.sqrt(1 - tilt * tilt);
            top.set(cos * widening / slopeLength * tiltCos + sin * direction * tilt, 1 / slopeLength * tiltCos,
                    sin * widening / slopeLength * tiltCos - cos * direction * tilt);
            centre.set(piecePos.x + cos * radius, piecePos.y + Math.max(halfHeight * 0.5, height), piecePos.z + sin * radius);
            currentEdge[0].set(centre).add(top, -halfHeight);
            currentEdge[1].set(centre).add(top, halfHeight);
            if (step > 0) {
                int end = from;
                from = Math.max(widthPixels - shownPixels, from - RIBBON_STEP_PIXELS);
                int colour = fadeNearCamera(argb, centre);
                if (end > from && colour >>> 24 != 0) {
                    if (!layer.isEvenlyLit && cos * (eye.x - centre.x) + sin * (eye.z - centre.z) < 0) colour = darken(colour, 0.2);
                    double stretched = (end - from) / (double) RIBBON_STEP_PIXELS;
                    setPicture(picture, sizeIndex, frame, from, 0, end, picture.heights[sizeIndex]);
                    out.set(previousEdge[0]).add(scratch.sub(currentEdge[0], previousEdge[0]), stretched);
                    drawQuad(out, previousEdge[0], previousEdge[1],
                            to.set(previousEdge[1]).add(scratch.sub(currentEdge[1], previousEdge[1]), stretched), colour, layer.isGlowing);
                }
                if (from <= widthPixels - shownPixels) return;
            }
            MutableVec[] swapped = previousEdge;
            previousEdge = currentEdge;
            currentEdge = swapped;
            angle -= direction * (RIBBON_STEP_PIXELS * pixelSize) * tiltCos / Math.max(0.2, radius);
            height -= RIBBON_STEP_PIXELS * pixelSize * tilt / slopeLength;
        }
    }

    static void drawHeld(Layer layer, Piece picture, int frame, double progress, double pixelSize, int argb) {
        int sizeIndex = picture.closestSize(pieceHeight / pixelSize);
        double gripOffset = (1 - 2 * layer.gripPoint) * (picture.heights[sizeIndex] * pixelSize * 0.5);
        if (layer.standMode > 0) {
            applyPose(layer, progress);
            if (layer.standMode == STAND_OWN_WAY) SpritePieces.turnToFirstSeen(layer);
            centre.set(piecePos).add(top, gripOffset);
            drawWhole(picture, sizeIndex, frame, pixelSize, centre, side, top, argb, layer.isGlowing);
            if (layer.standMode == STAND_CROSSED) {
                drawWhole(picture, sizeIndex, frame, pixelSize, centre, face.cross(side, top), top, argb, layer.isGlowing);
            }
            return;
        }

        if (layer.mirrorsForCamera) {
            double mirror = SpritePieces.sideOnScreen() / Math.max(1e-6, Math.hypot(eyeRight.x, eyeRight.z));
            forward.set(eyeRight.x * mirror, 0, eyeRight.z * mirror);
            right.set(-forward.z, 0, forward.x);
            up.set(0, 1, 0);
        }

        applyPose(layer, progress);
        double distance = out.sub(eye, piecePos).length();
        if (distance < 1e-3) return;
        double facing = top.dot(out.div(distance));
        double length = to.set(top).add(out, -facing).length();
        if (length < 1e-3) {
            to.set(eyeUp);
            length = facing = 1;
        }

        double flatness = Math.max(layer.gripPoint > 0.3 ? 1 : MIN_HELD_FLATNESS, Math.min(1, length));
        face.cross(to.div(length), out);
        if (face.dot(side) < 0) face.mul(-1);
        to.combine(to, flatness, out, Math.signum(facing) * Math.sqrt(1 - flatness * flatness));
        drawWhole(picture, sizeIndex, frame, pixelSize, centre.set(piecePos).add(to, gripOffset), face, to, argb, layer.isGlowing);
    }

    static void drawPlane(Layer layer, Piece picture, int frame, int i, double progress, double size, double pixelSize, double angle,
            int argb) {
        applyTumblingPose(layer, i, progress);
        if (layer.homing != null && layer.aimTimes != null) {
            aimAtTarget(smooth(clamp01((progress - layer.aimTimes[0]) / Math.max(1e-3, layer.aimTimes[1] - layer.aimTimes[0]))));
        }
        if (layer.facesCamera) {
            double length = out.cross(top, scratch.sub(eye, piecePos)).length();
            if (length >= 1e-3) side.set(out).div(length);
        }
        drawBent(layer, picture, frame, size, pixelSize, Math.cos(angle), Math.sin(angle), argb);
    }

    private static void applyTumblingPose(Layer layer, int i, double progress) {
        if (layer.hasRandomTumble) applyPose(layer, progress, 2 * Math.PI * random(layer, i, 13), 2 * Math.PI * random(layer, i, 14));
        else applyPose(layer, progress);
    }

    static void drawBent(Layer layer, Piece picture, int frame, double size, double pixelSize, double cos, double sin, int argb) {
        out.combine(side, cos, top, -sin);
        to.combine(top, cos, side, sin);
        face.cross(out, to).mul(mirrorFace);
        int sizeIndex = picture.closestSize(size / pixelSize);
        int widthPixels = picture.widths[sizeIndex];
        int heightPixels = picture.heights[sizeIndex];
        if (layer.bowlDepth != 0) {
            drawBowl(picture, sizeIndex, frame, layer.bowlDepth * size, pixelSize, argb, layer.isGlowing);
            return;
        }
        int strips = 1;
        if (layer.curlAngle != 0) strips = Math.min(CURL_STRIPS, widthPixels);
        else if (layer.wingAngle != 0) strips = 4;
        else if (layer.foldAngle != 0) strips = 2;
        double totalWidth = 0;
        double totalDepth = 0;
        double middleDepth = 0;
        for (int pass = 0; pass < 2; pass++) {
            double startAcross = -totalWidth / 2;
            double startDepth = -middleDepth;
            totalWidth = totalDepth = 0;
            for (int strip = 0; strip < strips; strip++) {
                int x0 = widthPixels * strip / strips;
                int x1 = widthPixels * (strip + 1) / strips;
                double bend = 0;
                double halfStrip = (x1 - x0) * pixelSize * 0.5;
                if (layer.curlAngle != 0) bend = layer.curlAngle * ((strip + 0.5) / strips - 0.5);
                else if (strips > 1) {
                    int foldSide = strip < strips / 2 ? -1 : 1;
                    double angle;
                    if (strips == 4 && (strip == 0 || strip == 3)) angle = layer.wingAngle;
                    else angle = layer.foldAngle;
                    bend = foldSide * angle;
                }
                double halfAcross = Math.cos(bend) * halfStrip;
                double halfDepth = Math.sin(bend) * halfStrip;
                if (pass == 1) {
                    if (mirrorAcross < 0) {
                        setPicture(picture, sizeIndex, frame, widthPixels - x0 - 0.02, 0, widthPixels - x1 + 0.02, heightPixels);
                    } else {
                        setPicture(picture, sizeIndex, frame, x0, 0, x1, heightPixels);
                    }
                    centre.set(piecePos).add(out, startAcross + totalWidth + halfAcross).add(face, startDepth + totalDepth + halfDepth);
                    drawQuad(centre, scratch.combine(out, halfAcross, face, halfDepth), 1, to, heightPixels * pixelSize * 0.5, argb,
                            layer.isGlowing);
                }
                totalWidth += 2 * halfAcross;
                totalDepth += 2 * halfDepth;
                if (strip == strips / 2 - 1) middleDepth = totalDepth;
            }
        }
    }

    private static void drawBowl(Piece picture, int sizeIndex, int frame, double depth, double pixelSize, int argb, boolean add) {
        int widthPixels = picture.widths[sizeIndex];
        int heightPixels = picture.heights[sizeIndex];
        double halfSize = Math.max(widthPixels, heightPixels) * pixelSize * 0.5;
        for (int row = 0; row < BOWL_CELLS; row++) {
            for (int column = 0; column < BOWL_CELLS; column++) {
                int x0 = widthPixels * column / BOWL_CELLS;
                int x1 = widthPixels * (column + 1) / BOWL_CELLS;
                int y0 = heightPixels * row / BOWL_CELLS;
                int y1 = heightPixels * (row + 1) / BOWL_CELLS;
                if (x1 == x0 || y1 == y0) continue;
                for (int i = 0; i < 4; i++) {
                    double sideways = ((i == 1 || i == 2 ? x1 : x0) - widthPixels * 0.5) * pixelSize;
                    double upwards = (heightPixels * 0.5 - (i < 2 ? y1 : y0)) * pixelSize;
                    putCorner(i, centre.set(piecePos).add(out, sideways).add(to, upwards)
                            .add(face, depth * Math.max(0, 1 - (sideways * sideways + upwards * upwards) / (halfSize * halfSize))));
                }
                setPicture(picture, sizeIndex, frame, x0, y0, x1, y1);
                sink.quad(CORNERS, UV, argb, add);
            }
        }
    }

    static void rotateAxes(MutableVec axis, double angle) {
        scratch.set(axis);
        side.rotate(scratch, angle);
        top.rotate(scratch, angle);
    }

    static void orient(Layer layer, int i, double progress) {
        if (!layer.pointsAlongPath) {
            applyTumblingPose(layer, i, progress);
            return;
        }

        applyPose(layer, progress);
        double flatLength = Math.hypot(moveDirection.x, moveDirection.z);
        double sideX;
        double sideZ;
        if (flatLength < 0.05) {
            sideX = right.x;
            sideZ = right.z;
        } else {
            sideX = -moveDirection.z / flatLength;
            sideZ = moveDirection.x / flatLength;
        }

        side.set(sideX, 0, sideZ);
        top.set(moveDirection);
        double pitch = Math.toRadians(poseValue(layer, progress, 4));
        double yaw = Math.toRadians(poseValue(layer, progress, 5));
        double roll = Math.toRadians(poseValue(layer, progress, 6));
        if (yaw != 0) rotateAxes(face.cross(side, top), -yaw);
        if (pitch != 0) rotateAxes(side, pitch);
        if (roll != 0) rotateAxes(top, roll);
    }

    private static void spinAxes(Layer layer, int i, double angle) {
        if (angle == 0) return;
        switch (layer.spinAxis) {
            case BY_WIDTH -> rotateAxes(side, angle);
            case BY_LENGTH -> rotateAxes(top, angle);
            case BY_UP -> rotateAxes(scratch.set(0, 1, 0), angle);
            case BY_PATH -> rotateAxes(forward, angle);
            case BY_ANY -> {
                double axisY = random(layer, i, 15) * 2 - 1;
                double axisRadius = Math.sqrt(1 - axisY * axisY);
                double axisAngle = 2 * Math.PI * random(layer, i, 7);
                rotateAxes(scratch.set(axisRadius * Math.cos(axisAngle), axisY, axisRadius * Math.sin(axisAngle)), angle);
            }
            default -> rotateAxes(face.cross(side, top), -angle);
        }
    }

    static void drawLooseCard(Layer layer, Piece picture, int frame, int i, double progress, double size, double pixelSize,
            double angle, int argb) {
        settle(layer, i, progress, size, angle, 0);
        if (face.cross(side, top).dot(scratch.sub(eye, piecePos)) <= 0) {
            if (layer.secondPicture != null) {
                picture = layer.secondPicture;
                side.mul(-1);
                mirrorFace = -1;
            } else if (!layer.isGlowing && !layer.isEvenlyLit) argb = darken(argb, 0.25);
        }
        if (layer.edgePicture != null && turnToEdge(layer.edgePicture, picture, size, pixelSize)) {
            picture = layer.edgePicture;
            mirrorFace = 1;
        }
        drawBent(layer, picture, picture.frameCount <= 1 ? 0 : frame % picture.frameCount, size, pixelSize, 1, 0, argb);
        mirrorFace = 1;
    }

    private static boolean turnToEdge(Piece edge, Piece picture, double size, double pixelSize) {
        out.sub(eye, piecePos).div(Math.max(1e-6, out.length()));
        face.cross(side, top);
        int sizeIndex = picture.closestSize(size / pixelSize);
        int longestSide = Math.max(picture.widths[sizeIndex], picture.heights[sizeIndex]);
        if (Math.abs(face.dot(out)) * longestSide > edge.heights[edge.closestSize(size / pixelSize)]) return false;
        side.cross(face, out).div(side.length());
        top.cross(out, side);
        return true;
    }

    private static void settle(Layer layer, int i, double progress, double size, double angle, double halfThickness) {
        orient(layer, i, progress);
        if (layer.stopsAtFloor && piecePos.y <= floorY + 0.081 * scale) {
            double flatAngle = 2 * Math.PI * random(layer, i, 13);
            piecePos.y = floorY + halfThickness + 0.004 * (i % 8);
            side.set(-Math.cos(flatAngle), 0, -Math.sin(flatAngle));
            top.set(-Math.sin(flatAngle), 0, Math.cos(flatAngle));
        } else {
            spinAxes(layer, i, angle);
        }
        if (layer.gripPoint != 0.5) piecePos.add(top, (0.5 - layer.gripPoint) * size);
    }

    static void drawSolid(Layer layer, Piece picture, int frame, int i, double progress, double size, double pixelSize, double angle,
            int argb) {
        int depthPixels = Math.max(1, (int) Math.round(layer.thickness * size / Math.max(layer.width, layer.height) / pixelSize));
        int sizeIndex = picture.closestSize(size / pixelSize);
        double halfDepth = depthPixels * pixelSize * 0.5;
        double halfWidth = picture.widths[sizeIndex] * pixelSize * 0.5;
        double halfHeight = picture.heights[sizeIndex] * pixelSize * 0.5;
        settle(layer, i, progress, size, angle, halfDepth);
        face.cross(side, top);
        out.sub(eye, piecePos);
        double eyeDepth = out.dot(face);
        double eyeAcross = out.dot(side);
        double eyeHeight = out.dot(top);
        isOpaque = !layer.isGlowing && argb >>> 24 == 255;
        if (Math.abs(eyeDepth) > halfDepth) {
            scratch.set(face).mul(eyeDepth > 0 ? 1 : -1);
            drawWhole(picture, sizeIndex, frame, pixelSize, centre.set(piecePos).add(scratch, halfDepth), side, top,
                    shadeByDirection(argb, scratch, 1), layer.isGlowing);
        }

        int[] edges = NO_EDGES;
        if (picture.edges != null) edges = picture.edges[sizeIndex][frame % picture.edges[sizeIndex].length];
        double u0 = picture.sheetX[sizeIndex] + frame % picture.columns[sizeIndex] * picture.frameSpacing[sizeIndex];
        double v0 = picture.sheetY[sizeIndex] + frame / picture.columns[sizeIndex] * picture.heights[sizeIndex];
        atlas = picture.atlasIndex;
        for (int edgeIndex = 0; edgeIndex < edges.length; edgeIndex += 5) {
            int edgeSide = edges[edgeIndex];
            int line = edges[edgeIndex + 1];
            int from = edges[edgeIndex + 2];
            int end = edges[edgeIndex + 3];
            int inset = edges[edgeIndex + 4];
            boolean isVertical = edgeSide < 2;
            double outwards = -1;
            if (edgeSide == 1 || edgeSide == 2) outwards = 1;
            double edgeOffset = isVertical ? line * pixelSize - halfWidth : halfHeight - line * pixelSize;
            if (((isVertical ? eyeAcross : eyeHeight) - edgeOffset) * outwards <= 0) continue;
            int colour = shadeByDirection(argb, scratch.set(isVertical ? side : top).mul(outwards), 0.9);
            double borderDepth = depthPixels == 1 ? 1 : Math.min(inset, depthPixels * 0.5);
            double inwards = -1;
            if (edgeSide == 0 || edgeSide == 2) inwards = 1;
            for (int part = 0; part < 3; part++) {
                double fromDepth;
                if (part == 0) fromDepth = 0;
                else if (part == 1) fromDepth = borderDepth;
                else fromDepth = Math.max(borderDepth, depthPixels - borderDepth);
                double toDepth = depthPixels;
                if (part == 0) toDepth = borderDepth;
                else if (part == 1) toDepth = depthPixels - borderDepth;
                if (toDepth - fromDepth < 1e-6) continue;
                double middleInset = Math.max(borderDepth - 0.5, 0.25);
                double fromInset = borderDepth;
                if (part == 0) fromInset = 0;
                else if (part == 1) fromInset = middleInset;
                double toInset = 0;
                if (part == 0) toInset = borderDepth;
                else if (part == 1) toInset = middleInset;
                double nudge = Math.signum(toInset - fromInset) * 0.01;
                for (int corner = 0; corner < 4; corner++) {
                    boolean isNear = corner == 0 || corner == 3;
                    double along = corner < 2 ? end : from;
                    double sideways = edgeOffset;
                    if (!isVertical) sideways = along * pixelSize - halfWidth;
                    double upwards = edgeOffset;
                    if (isVertical) upwards = halfHeight - along * pixelSize;
                    putCorner(corner, centre.set(piecePos).add(side, sideways).add(top, upwards)
                            .add(face, halfDepth - (isNear ? fromDepth : toDepth) * pixelSize));
                    double acrossEdge = line + inwards * (isNear ? fromInset + nudge : toInset - nudge);
                    double alongEdge = along + (corner < 2 ? -0.01 : 0.01);
                    UV[corner * 2] = (float) (u0 + (isVertical ? acrossEdge : alongEdge)) * picture.pixelU;
                    UV[corner * 2 + 1] = (float) (v0 + (isVertical ? alongEdge : acrossEdge)) * picture.pixelV;
                }
                sink.quad(CORNERS, UV, colour, layer.isGlowing);
            }
        }
        isOpaque = false;
    }
}
