package dev.raiddenplus.megafight;

import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

// Flat pictures that turn to face you
final class SpritePieces {
    private static final int STAND_ACROSS = 1;
    private static final double MIN_RING_FACING = 0.55;
    private static final double MAX_OWN_TURN = Math.toRadians(35);
    private static boolean isBehind;

    private SpritePieces() {}

    static void drawSprite(Layer layer, Piece picture, int i, int frame, double size, double pixelSize, int step, int argb) {
        if (layer.standMode == STAND_OWN_WAY) {
            faceStanding(layer, i, 0);
            mirrorFace = isBehind ? -1 : 1;
            if (layer.mirrorsForCamera && sideOnScreen() > 0) mirrorAcross = -1;
            else mirrorAcross = 1;
            CardPieces.drawBent(layer, picture, frame, size, pixelSize, COS16[step & 15], COS16[step + 12 & 15], argb);
            mirrorFace = mirrorAcross = 1;
        } else if (layer.standMode > 0) {
            for (int k = 0; k < (layer.standMode == STAND_CROSSED ? 2 : 1); k++) {
                faceStanding(layer, i, k);
                drawCard(picture, picture.closestSize(size / pixelSize), frame, step & 15, pixelSize, piecePos, 0, side, top, argb,
                        layer.isGlowing);
            }
        } else {
            if (layer.mirrorsForCamera && sideOnScreen() > 0) mirrorAcross = -1;
            else mirrorAcross = 1;
            drawCard(picture, picture.closestSize(size / pixelSize), frame, step & 15, pixelSize, piecePos, 0, argb, layer.isGlowing);
            mirrorAcross = 1;
        }
    }

    static void drawStreak(Layer layer, Piece picture, int frame, double pixelSize, int argb) {
        if (layer.standMode > 0 || use.isBoss && layer.trigger == DASH && layer.anchor == TRAIL) {
            drawCrossedStreak(layer, picture, frame, pixelSize, argb);
            return;
        }

        double toRight = moveDirection.dot(eyeRight);
        double toUp = moveDirection.dot(eyeUp);
        double flatLength = Math.hypot(toRight, toUp);
        int step;
        if (flatLength < (layer.isCentred ? 0.05 : 0.15)) step = 0;
        else step = Math.floorMod((int) Math.round(Math.atan2(toRight, toUp) / TURN_STEP), 16);
        if (layer.isCentred) {
            if (use.isBoss && (layer.trigger == DASH || layer.trigger == SHOT && layer.anchor == FRONT)
                    && flatLength < 0.6 * moveDirection.length()) {
                return;
            }
            drawCard(picture, picture.closestSize(Math.max(pieceWidth, pieceHeight) / pixelSize), frame, step, pixelSize, piecePos, 0, argb,
                    layer.isGlowing);
        } else {
            double shownLength = Math.max(Math.min(pieceWidth, pieceHeight), pieceHeight * Math.max(0.35, flatLength));
            drawCard(picture, picture.closestSize(shownLength / pixelSize), frame, step, pixelSize, piecePos, flatLength < 0.15 ? 0 : 0.5,
                    argb, layer.isGlowing);
        }
    }

    private static void drawCrossedStreak(Layer layer, Piece picture, int frame, double pixelSize, int argb) {
        double length = moveDirection.length();
        if (length < 1e-4) top.set(0, 1, 0);
        else top.set(moveDirection).div(length);
        double sideLength = side.cross(top, forward).length();
        if (sideLength < 0.1) {
            side.set(-top.z, 0, top.x);
            sideLength = Math.hypot(side.x, side.z);
            if (sideLength < 1e-4) side.x = sideLength = 1;
        }
        face.cross(top, side.div(sideLength));
        int sizeIndex = picture.closestSize(pieceHeight / pixelSize);
        centre.set(piecePos).add(top, layer.isCentred ? 0 : picture.heights[sizeIndex] * pixelSize * 0.5);
        drawWhole(picture, sizeIndex, frame, pixelSize, centre, side, top, argb, layer.isGlowing);
        drawWhole(picture, sizeIndex, frame, pixelSize, centre, face, top, argb, layer.isGlowing);
    }

    static void drawUpright(Layer layer, Piece picture, int i, int frame, double pixelSize, double dx, double dz, int argb) {
        double distance = Math.hypot(dx, dz);
        if (distance < 1e-6) return;

        int sizeIndex = picture.closestSize(pieceHeight / pixelSize);
        double halfHeight = picture.heights[sizeIndex] * pixelSize * 0.5;
        if (layer.standMode > 0) {
            for (int k = 0; k < 2; k++) {
                faceStanding(layer, i, k);
                side.y = 0;
                drawWhole(picture, sizeIndex, frame, pixelSize, centre.set(piecePos.x, piecePos.y + halfHeight, piecePos.z), side,
                        top.set(0, 1, 0), argb, layer.isGlowing);
            }
        }

        if (layer.standMode > 0) return;
        double lean = layer.lean * (2 * random(layer, i, 16) - 1);
        double cos = Math.cos(lean), sin = Math.sin(lean);
        double x = -dz / distance, z = dx / distance;
        setPicture(picture, sizeIndex, frame);
        if (layer.flipsRandomly && random(layer, i, 15) < 0.5) {
            setPicture(picture, sizeIndex, frame, picture.widths[sizeIndex] - 0.02, 0, 0.02, picture.heights[sizeIndex]);
        }
        top.set(x * sin, cos, z * sin);
        drawQuad(centre.set(piecePos).add(top, halfHeight), side.set(x * cos, -sin, z * cos), picture.widths[sizeIndex] * pixelSize * 0.5,
                top, halfHeight, argb, layer.isGlowing);
    }

    static int sideOnScreen() {
        if (use.cameraSide == 0) {
            use.cameraSide = forward.dot(eyeRight) > 0 ? 1 : -1;
        }
        return use.cameraSide;
    }

    private static void faceStanding(Layer layer, int i, int which) {
        double flatLength = Math.hypot(forward.x, forward.z);
        if (layer.standMode == STAND_ACROSS) face.set(forward);
        else {
            double x;
            double z;
            if (flatLength < 0.05) {
                x = 0;
                z = 1;
            } else {
                x = forward.x / flatLength;
                z = forward.z / flatLength;
            }
            if (layer.standMode == STAND_OWN_WAY) {
                double[] seen = firstSeenFrom(layer, x, z);
                x = seen[0];
                z = seen[1];
                double sideOffset = forward.x * z - forward.z * x < 0 ? -layer.offsetAside : layer.offsetAside;
                piecePos.x += (x * layer.offsetToCamera + z * sideOffset) * scale * getGirthScale(layer);
                piecePos.z += (z * layer.offsetToCamera - x * sideOffset) * scale * getGirthScale(layer);
            }
            double angle;
            if (layer.standMode == STAND_CROSSED) angle = which * Math.PI / 2;
            else if (layer.count == 1 && layer.spawnInterval == 0) angle = 0;
            else angle = MAX_OWN_TURN * (2 * random(layer, i, 13) - 1);
            face.set(x * Math.cos(angle) - z * Math.sin(angle), 0, x * Math.sin(angle) + z * Math.cos(angle));
        }

        isBehind = scratch.sub(eye, piecePos).dot(face) < 0;
        if (isBehind) face.mul(-1);
        standOnFace();
    }

    private static void standOnFace() {
        top.set(-face.x * face.y, 1 - face.y * face.y, -face.z * face.y);
        double length = top.length();
        if (length < 0.05) top.set(1, 0, 0);
        else top.div(length);
        side.cross(top, face);
    }

    private static double[] firstSeenFrom(Layer layer, double x, double z) {
        if (use.lastDirections[layer.anchor] == null) {
            double dx = eye.x - piecePos.x, dz = eye.z - piecePos.z;
            double length = Math.hypot(dx, dz);
            use.lastDirections[layer.anchor] = length < 0.1 ? new double[]{x, z} : new double[]{dx / length, dz / length};
        }
        return use.lastDirections[layer.anchor];
    }

    static void turnToFirstSeen(Layer layer) {
        double x = side.y * top.z - side.z * top.y, z = side.x * top.y - side.y * top.x;
        if (Math.hypot(x, z) < 0.1) return;
        double[] seen = firstSeenFrom(layer, x, z);
        double angle = Math.atan2(z * seen[0] - x * seen[1], x * seen[0] + z * seen[1]);
        if (Math.abs(angle) > Math.PI / 2) angle -= Math.signum(angle) * Math.PI;
        CardPieces.rotateAxes(scratch.set(0, 1, 0), Math.max(-layer.maxTurnToCamera, Math.min(layer.maxTurnToCamera, angle)));
    }

    static void drawCard(Piece picture, int sizeIndex, int frame, int step, double pixelSize, MutableVec middle, double lift,
            int argb, boolean add) {
        drawCard(picture, sizeIndex, frame, step, pixelSize, middle, lift, eyeRight, eyeUp, argb, add);
    }

    private static void drawCard(Piece picture, int sizeIndex, int frame, int step, double pixelSize, MutableVec middle, double lift,
            MutableVec rightAxis, MutableVec upAxis, int argb, boolean add) {
        int quarterTurn = step >> 2 & 3;
        double cos = COS4[quarterTurn], sin = COS4[quarterTurn + 3 & 3];
        double halfHeight = picture.heights[sizeIndex] * pixelSize * 0.5;
        centre.set(middle);
        if (lift != 0) {
            centre.add(scratch.combine(upAxis, Math.cos(step * TURN_STEP) * 2 * lift * halfHeight, rightAxis,
                    Math.sin(step * TURN_STEP) * 2 * lift * halfHeight), 1);
        }
        to.combine(rightAxis, mirrorAcross * cos, upAxis, -sin);
        scratch.combine(upAxis, cos, rightAxis, mirrorAcross * sin);
        drawWhole(picture, sizeIndex, (picture.turnCount == 4 ? step & 3 : 0) * picture.frameCount + frame, pixelSize, centre, to, scratch,
                argb, add);
    }

    static void drawRing(Layer layer, Piece picture, int frame, double pixelSize, MutableVec lookDirection, double angle,
            int argb) {
        double facing = face.set(forward).dot(lookDirection);
        boolean isBackSide = facing < 0;
        if (isBackSide) face.mul(-1);
        facing = Math.abs(facing);
        if (facing < MIN_RING_FACING && layer.standMode == 0) face.add(lookDirection.mul(MIN_RING_FACING - facing), 1.5).div(face.length());
        standOnFace();
        int step = 0;
        if (layer.standMode != 0) step = Math.floorMod((int) Math.floor(angle / TURN_STEP) * (isBackSide ? -1 : 1), 16);
        int sizeIndex = picture.closestSize(pieceWidth / pixelSize);
        double halfSize = picture.widths[sizeIndex] * pixelSize * 0.5;
        double halfCos = COS16[step] * halfSize, halfSin = COS16[step + 12 & 15] * halfSize;
        setPicture(picture, sizeIndex, frame);
        drawQuad(piecePos, to.combine(side, halfCos, top, -halfSin), 1, scratch.combine(top, halfCos, side, halfSin), 1,
                fadeNearCamera(argb, piecePos), layer.isGlowing);
    }

    static void drawBand(Layer layer, Piece picture, int frame, double pixelSize, int argb) {
        int segments = layer.sideCount;
        int segmentPixels = Math.max(1, (int) Math.round(2 * pieceWidth * Math.tan(Math.PI / segments) / pixelSize));
        int heightPixels = Math.max(1, Math.min(picture.heights[0], (int) Math.round(pieceHeight / pixelSize)));
        double halfSegment = segmentPixels * pixelSize * 0.5;
        double distance = halfSegment / Math.tan(Math.PI / segments);
        for (int i = 0; i < segments; i++) {
            double cos = Math.cos(2 * Math.PI * i / segments), sin = Math.sin(2 * Math.PI * i / segments);
            to.set(piecePos.x + cos * distance, piecePos.y, piecePos.z + sin * distance);
            int colour = fadeNearCamera(argb, to);
            if (colour >>> 24 == 0) continue;
            for (int fromPixel = 0; fromPixel < segmentPixels; fromPixel += picture.widths[0]) {
                int pixelCount = Math.min(picture.widths[0], segmentPixels - fromPixel);
                int textureX = (i * segmentPixels + fromPixel) % picture.widths[0];
                double sideways = (fromPixel + pixelCount * 0.5) * pixelSize - halfSegment;
                setPicture(picture, 0, frame, textureX, 0, textureX + pixelCount, heightPixels);
                drawQuad(centre.set(to.x - sin * sideways, to.y, to.z + cos * sideways),
                        side.set(-sin * pixelCount * pixelSize * 0.5, 0, cos * pixelCount * pixelSize * 0.5), 1, top.set(0, 1, 0),
                        heightPixels * pixelSize * 0.5, colour, layer.isGlowing);
            }
        }
    }
}
