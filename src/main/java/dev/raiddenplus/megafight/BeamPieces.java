package dev.raiddenplus.megafight;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.hash;
import static dev.raiddenplus.megafight.FxScript.*;
import static dev.raiddenplus.megafight.FxScripts.*;
import static dev.raiddenplus.megafight.PieceQuads.*;
import static dev.raiddenplus.megafight.ScriptRenderer.*;

final class BeamPieces {
    private static final double END_ON = 0.25;
    private static final double BOSS_END_ON = 0.5;
    private static final double PIPE_DISTANCE = 6;
    private static final double PIPE_STREAK_SPACING = 2.6;
    private static final double PIPE_SPEED = 30;
    private static final double PIPE_SHORTEN_DISTANCE = 4;
    private static final double PIPE_FLECK_DISTANCE = 5.5;
    private static final int BEAM_STEP_PIXELS = 3;
    private static final double[] BEAM_END_INSETS = {0.3, 0.15, 0.05};

    private BeamPieces() {}

    static void drawBeam(FxScript fx, Layer layer, Piece picture, int frame, int i, double pixelSize, double age, int argb,
            HandFx.Shot shot) {
        if (shot == null) return;

        fx.followShot(shot, now - shot.startTime);
        start.set(shot.from);
        if (layer.beamSpacing != 0) {
            out.set(right.x, 0, right.z).mul(layer.beamSpacing * scale * (i - (layer.count - 1) * 0.5));
            out.y = layer.beamSpacing * scale * 0.5 * (i % 2 - 0.5);
            start.add(out, 1);
            basePos.add(out, 1);
        }

        double length = top.sub(basePos, start).length();
        if (length < pixelSize) return;
        top.div(length);
        int widthPixels = Math.max(1, Math.min(picture.widths[0], (int) Math.round(pieceWidth / pixelSize)));
        int lengthPixels = (int) (length / pixelSize);
        int pictureHeight = picture.heights[0];
        out.set(eye.x - (start.x + basePos.x) / 2, eye.y - (start.y + basePos.y) / 2, eye.z - (start.z + basePos.z) / 2);
        double sideLength = side.cross(top, out).length();
        double eyeDistance = out.length();
        boolean isFromBehind = out.dot(top) < 0;
        if (sideLength < 1e-6) return;
        side.div(sideLength);
        if (use.isBoss) {
            double pipeShare = shot.getGrownShare(sideLength < Math.max(PIPE_DISTANCE, BOSS_END_ON * eyeDistance), now);
            if (pipeShare > 0) drawPipe(layer, picture, frame, widthPixels, lengthPixels, pixelSize, age, scaleAlpha(argb, pipeShare));
            if (pipeShare >= 1) return;
            argb = scaleAlpha(argb, 1 - pipeShare);
        }

        if (layer.secondPicture != null && sideLength < END_ON * eyeDistance) {
            int gap = Math.max(1, widthPixels / 4);
            int first = ballFrame(layer.secondPicture, age);
            for (int alongPixels = layer.isGlowing ? lengthPixels - 1 : 0; alongPixels < lengthPixels; alongPixels += gap) {
                double distanceShare = 1;
                if (lengthPixels > 1) {
                    distanceShare = (isFromBehind ? alongPixels : lengthPixels - 1 - alongPixels) / (double) (lengthPixels - 1);
                }
                int sizeIndex = layer.secondPicture.closestSize(Math.max(3, (int) Math.round(widthPixels * (0.3 + 0.3 * distanceShare))));
                out.set(start).add(scratch.set(top).mul(alongPixels), pixelSize);
                if (fadeNearCamera(argb, out) == argb) {
                    SpritePieces.drawCard(layer.secondPicture, sizeIndex, (first + alongPixels / gap) % layer.secondPicture.frameCount, 0,
                            pixelSize, out, 0, argb, layer.isGlowing);
                }
            }
            return;
        }

        face.cross(side, top).mul(widthPixels * pixelSize * 0.12);
        int turnedPixels;
        if (layer.usesPictureMiddle) turnedPixels = (picture.widths[0] - widthPixels) / 2;
        else if (layer.isPlainBeam) turnedPixels = 0;
        else turnedPixels = Math.floorMod((int) Math.floor(layer.spinSpeed * age * widthPixels * 0.5), picture.widths[0]);
        int flowSteps = (int) Math.floor(age * 20);
        for (int alongPixels = 0, pixelCount; alongPixels < lengthPixels; alongPixels += pixelCount) {
            pixelCount = Math.min(BEAM_STEP_PIXELS, lengthPixels - alongPixels);
            int stepsFromEnd = Math.min(alongPixels, lengthPixels - alongPixels - pixelCount) / BEAM_STEP_PIXELS;
            int v = pictureHeight - alongPixels % pictureHeight;
            pixelCount = Math.min(pixelCount, v);
            centre.set(start).add(top, (alongPixels + pixelCount * 0.5) * pixelSize).add(face, 1);
            int colour = fadeNearCamera(argb, centre);
            if (colour >>> 24 == 0) continue;
            int left = (int) Math.round(widthPixels * (stepsFromEnd < 3 ? BEAM_END_INSETS[stepsFromEnd] : 0));
            int right = left;
            if (widthPixels > 6 && !layer.isPlainBeam) {
                left += (int) (hash(layer.seed, (alongPixels / BEAM_STEP_PIXELS - flowSteps) * 2L) * 3);
                right += (int) (hash(layer.seed, (alongPixels / BEAM_STEP_PIXELS - flowSteps) * 2L + 1) * 3);
            }
            if (left + right >= widthPixels) left = right = (widthPixels - 1) / 2;
            setPicture(picture, 0, frame, turnedPixels + left, v - pixelCount, turnedPixels + widthPixels - right, v);
            drawQuad(centre.add(side, (left - right) * pixelSize * 0.5), side, (widthPixels - left - right) * pixelSize * 0.5, top,
                    pixelCount * pixelSize * 0.5, colour, layer.isGlowing);
        }
    }

    private static int ballFrame(Piece ball, double age) {
        if (ball.frameCount <= 1) return 0;
        return Math.floorMod((int) Math.floor(age * ball.fps), ball.frameCount);
    }

    private static void drawPipe(Layer layer, Piece picture, int frame, int widthPixels, int lengthPixels, double pixelSize, double age,
            int argb) {
        double flatLength = Math.hypot(top.x, top.z);
        double radius = widthPixels * pixelSize * 0.5;
        double length = lengthPixels * pixelSize;
        double laneX;
        double laneZ;
        if (flatLength < 1e-6) {
            laneX = 1;
            laneZ = 0;
        } else {
            laneX = -top.z / flatLength;
            laneZ = top.x / flatLength;
        }

        lane.set(laneX, 0, laneZ);
        edge.cross(lane, top);
        int pictureHeight = picture.heights[0];
        int laneCount = (int) Math.max(24, Math.min(layer.isGlowing ? 44 : 96, 2 * Math.PI * radius / 0.09));
        for (int j = 0; j < laneCount; j++) {
            double angle = 2 * Math.PI * (j + 0.8 * hash(layer.seed, j)) / laneCount;
            double cos = Math.cos(angle), sin = Math.sin(angle);
            out.combine(lane, cos, edge, sin);
            double laneRadius = radius * (0.12 + 0.88 * Math.pow(hash(layer.seed, j + 100), 1.3));
            double travelled = age * PIPE_SPEED * (0.85 + 0.3 * hash(layer.seed, j + 200))
                    + PIPE_STREAK_SPACING * hash(layer.seed, j + 300);
            for (int k = (int) Math.floor(-travelled / PIPE_STREAK_SPACING); k * PIPE_STREAK_SPACING + travelled < length; k++) {
                long id = j * 1009L + k * 7L;
                double from = k * PIPE_STREAK_SPACING + travelled;
                double end = Math.min(length, from + PIPE_STREAK_SPACING * (0.5 + 0.5 * hash(layer.seed, id)));
                from = Math.max(0, from);
                if (end - from < pixelSize) continue;
                double middle = (from + end) * 0.5;
                double eyeDistance = scratch.sub(face.set(start).add(top, middle).add(out, laneRadius), eye).length();
                if (eyeDistance < PIPE_SHORTEN_DISTANCE - 1 || hash(layer.seed, id + 3) > 0.2 + 0.7 * clamp01((eyeDistance - 2.5) / 6)) {
                    continue;
                }
                if (eyeDistance < PIPE_SHORTEN_DISTANCE + 1 && end - from > 1) {
                    end = Math.min(end, middle + 0.5);
                    from = Math.max(from, middle - 0.5);
                }
                int colour = fadeNearCamera(argb, face);
                if (colour >>> 24 == 0) continue;
                boolean isClose = eyeDistance < PIPE_FLECK_DISTANCE;
                if (layer.secondPicture != null && !layer.isGlowing && (isClose || hash(layer.seed, id + 4) < 0.16)) {
                    int size;
                    if (isClose) size = 3 + (int) (hash(layer.seed, id + 5) * 4);
                    else size = 2 + (int) (hash(layer.seed, id + 5) * 3);
                    SpritePieces.drawCard(layer.secondPicture, layer.secondPicture.closestSize(size), 0,
                            (int) (hash(layer.seed, id + 10) * 16), pixelSize * 0.75, face, 0, colour, false);
                    continue;
                }
                if (isClose && layer.isGlowing) continue;
                int streakWidth = Math.min(picture.widths[0], 3 + (int) (hash(layer.seed, id + 6) * 3));
                int spareWidth = picture.widths[0] - streakWidth;
                double pick = hash(layer.seed, id + 7);
                int left = (int) (layer.usesPictureMiddle && hash(layer.seed, id + 9) > 0.16 ? spareWidth * (0.25 + 0.5 * pick)
                        : pick * (spareWidth + 1));
                int streakLength = Math.max(1, Math.min(pictureHeight, (int) Math.round((end - from) / pixelSize)));
                int tipLength = eyeDistance > 14 ? 0 : Math.min(2, streakLength / 3);
                int v = (int) (hash(layer.seed, id + 8) * (pictureHeight - streakLength + 1));
                to.combine(edge, cos, lane, -sin);
                for (int part = 0; part < 5; part++) {
                    int inset = Math.abs(part - 2);
                    int partWidth = streakWidth - inset;
                    int rows = tipLength;
                    if (part == 2) rows = streakLength - 4 * tipLength;
                    int fromTop = part < 3 ? part * tipLength : streakLength - (5 - part) * tipLength;
                    int x = left + (inset + part % 2) / 2;
                    if (rows <= 0 || partWidth <= 0) continue;
                    setPicture(picture, 0, frame, x, v + fromTop, x + partWidth, v + fromTop + rows);
                    centre.set(start).add(top, from + (fromTop + rows * 0.5) * pixelSize).add(out, laneRadius);
                    drawQuad(centre, to, partWidth * pixelSize * 0.5, top, rows * pixelSize * 0.5, colour, layer.isGlowing);
                }
            }
        }

        face.set(start).add(top, length);
        int colour = fadeNearCamera(argb, face);
        if (layer.secondPicture != null && scratch.sub(eye, face).dot(top) >= 0 && colour >>> 24 != 0) {
            SpritePieces.drawCard(layer.secondPicture, layer.secondPicture.closestSize(widthPixels), ballFrame(layer.secondPicture, age), 0,
                    pixelSize, face, 0, colour, layer.isGlowing);
        }
    }
}
