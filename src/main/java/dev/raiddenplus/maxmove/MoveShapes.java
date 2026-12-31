package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

// The shapes that Max Moves get drawn with. x, y, w and h are always pixels on the atlas
final class MoveShapes {
    static final int NEAR_SIDE = 1;
    static final int FAR_SIDE = 2;
    static final int BOTH_SIDES = 3;
    // The atlas is 256 wide and there has to be room for one more piece at the end
    static final int STRIP_LENGTH = 240;
    private static final int[] BALL_FACES = {0, 1, 2, 3, 4};

    // Where each corner goes when a picture gets bent. i is across the picture and j is down it
    interface Corner {
        double[] getPos(int i, int j);
    }

    // How solid each piece of a picture is, from 0 to 1. It can move the corners too
    interface Piece {
        double getOpacity(int i, int j, double[] corners);
    }

    private MoveShapes() {}

    // Split into small pieces so it can bend and only the ones close to the camera fade
    static void drawGrid(Painter painter, int columns, int rows, Corner corner, double x, double y, double cellWidth, double cellHeight,
            int argb, boolean glowing, Piece piece) {
        if (argb >>> 24 < 3) return;
        double[][][] points = new double[columns + 1][rows + 1][];
        for (int i = 0; i <= columns; i++) for (int j = 0; j <= rows; j++) points[i][j] = corner.getPos(i, j);
        for (int i = 0; i < columns; i++) {
            int pictureColumn = i % (int) Math.round(ATLAS_WIDTH / cellWidth);
            for (int j = 0; j < rows; j++) {
                double[] corners = createQuad(points[i][j + 1], points[i + 1][j + 1], points[i + 1][j], points[i][j]);
                painter.drawAtlasPart(corners, x + pictureColumn * cellWidth, y + j * cellHeight, x + (pictureColumn + 1) * cellWidth,
                        y + (j + 1) * cellHeight, multiplyAlpha(argb, piece.getOpacity(i, j, corners)), glowing);
            }
        }
    }

    static double[] createQuad(double[] bottomLeft, double[] bottomRight, double[] topRight, double[] topLeft) {
        return new double[]{bottomLeft[0], bottomLeft[1], bottomLeft[2], bottomRight[0], bottomRight[1], bottomRight[2], topRight[0],
                topRight[1], topRight[2], topLeft[0], topLeft[1], topLeft[2]};
    }

    static double[] getMiddle(double[] corners) {
        return new double[]{(corners[0] + corners[6]) / 2, (corners[1] + corners[7]) / 2, (corners[2] + corners[8]) / 2};
    }

    static double getNearFade(Painter painter, double[] pos) {
        return toQuarters((lengthOf(sub(pos, painter.cameraPos)) - 1.2) / 0.8);
    }

    static double getNearFade(Painter painter, double[] pos, double halfSize) {
        return toQuarters((lengthOf(sub(pos, painter.cameraPos)) - halfSize - 0.6) / 0.5);
    }

    static double getDistanceFade(double distance) { return toQuarters((distance - 0.7) / 0.6); }

    static double[] getDirectionToEye(Painter painter, double[] from) {
        return normalise(new double[]{painter.cameraPos[0] - from[0], 0, painter.cameraPos[2] - from[2]});
    }

    // How much that side faces the camera. 1 is straight at it and -1 is straight away
    static double getFacing(Painter painter, double[] from, double angle) {
        double[] toEye = {painter.cameraPos[0] - from[0], 0, painter.cameraPos[2] - from[2]};
        return (Math.cos(angle) * toEye[0] + Math.sin(angle) * toEye[2]) / Math.max(1e-6, lengthOf(toEye));
    }

    static boolean isSideVisible(Painter painter, double[] mid, double[] outward, int visibleSides) {
        return visibleSides == BOTH_SIDES || dot(outward, sub(painter.cameraPos, mid)) > 0 == (visibleSides == NEAR_SIDE);
    }

    static void drawPlane(Painter painter, double[] pos, double[] right, double[] up, double x, double y, double w, double h, int argb) {
        painter.drawAtlasPart(getCorners(pos, right, up), x, y, x + w, y + h, argb, false);
    }

    static void drawPlane(Painter painter, double[] pos, double[][] axes, int x, int y, int size, double alpha) {
        drawPlane(painter, pos, axes[0], axes[1], x, y, size, size, white(alpha));
    }

    static void drawCard(Painter painter, double[] pos, double halfWidth, double halfH, double angle, double x, double y, double w,
            double h, int argb) {
        if (halfWidth <= 0 || halfH <= 0) return;
        drawPlane(painter, pos, getTurnedAxes(painter.right, painter.up, halfWidth, angle)[0],
                getTurnedAxes(painter.right, painter.up, halfH, angle)[1], x, y, w, h, argb);
    }

    static void drawSolidCard(Painter painter, double[] pos, double halfSize, double angle, int x, int y, int size, double alpha) {
        drawCard(painter, pos, halfSize, halfSize, angle, x, y, size, size, white(alpha));
    }

    static void drawFadingCard(Painter painter, double[] pos, double halfSize, double angle, int x, int y, int size, double alpha) {
        drawSolidCard(painter, pos, halfSize, angle, x, y, size, alpha * getNearFade(painter, pos, halfSize));
    }

    static void drawSprite(Painter painter, double[] pos, double halfWidth, double halfH, double angle, int x, int y, int size, int argb) {
        drawCard(painter, pos, halfWidth, halfH, angle, x, y, size, size, multiplyAlpha(argb, getNearFade(painter, pos)));
    }

    static void drawSprite(Painter painter, double[] pos, double halfSize, double angle, int x, int y, int size, int argb) {
        drawSprite(painter, pos, halfSize, halfSize, angle, x, y, size, argb);
    }

    static void drawPillar(Painter painter, double[] base, double halfWidth, double height, double x, double y, double w, double h,
            int argb) {
        if (halfWidth <= 0 || height <= 0) return;
        double dx = painter.cameraPos[0] - base[0], dz = painter.cameraPos[2] - base[2];
        double distance = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
        drawPlane(painter, add(base, up(height / 2)), new double[]{dz / distance * halfWidth, 0, -dx / distance * halfWidth},
                up(height / 2), x, y, w, h, argb);
    }

    static void drawFadingPillar(Painter painter, double[] base, double halfWidth, double height, double x, double y, double w, double h,
            int argb) {
        drawPillar(painter, base, halfWidth, height, x, y, w, h, multiplyAlpha(argb, getNearFade(painter, add(base, up(height / 2)))));
    }

    static void drawRibbon(Painter painter, double[] start, double[] end, double halfWidth, int x, int y, int w, int h, double alpha) {
        double[] direction = sub(end, start);
        double[] mid = mul(add(start, end), 0.5);
        double[] across = cross(direction, sub(painter.cameraPos, mid));
        double acrossLength = lengthOf(across);
        if (halfWidth > 0 && lengthOf(direction) >= 1e-6 && acrossLength >= 1e-9) {
            drawPlane(painter, mid, mul(across, -halfWidth / acrossLength), mul(direction, 0.5), x, y, w, h, white(alpha));
        }
    }

    static void drawFlat(Painter painter, double[] pos, double halfSize, double turn, int x, int y, int size, double alpha) {
        drawFlat(painter, pos, halfSize, turn, 0, 0, x, y, size, 8, white(alpha));
    }

    static void drawGroundFrame(Painter painter, double[] pos, double halfSize, double turn, int sheetY, int frame, double alpha) {
        drawFlat(painter, pos, halfSize, turn, 128 * (frame % 2), sheetY + 128 * (frame / 2), 128, alpha);
    }

    // Draws a picture flat on the ground. lift curls the edges up like a bowl and lean tips the whole thing
    static void drawFlat(Painter painter, double[] pos, double halfSize, double turn, double lift, double lean, int x, int y, int size,
            int pieces, int argb) {
        if (halfSize <= 0) return;
        double cos = Math.cos(turn);
        double sin = Math.sin(turn);
        drawGrid(painter, pieces, pieces, (i, j) -> {
            double u = 2.0 * i / pieces - 1, v = 2.0 * j / pieces - 1;
            double offsetX = u * cos - v * sin, offsetZ = u * sin + v * cos;
            return new double[]{pos[0] + offsetX * halfSize,
                    pos[1] + lift * Math.min(2, offsetX * offsetX + offsetZ * offsetZ) + lean * offsetX * halfSize,
                    pos[2] + offsetZ * halfSize};
        }, x, y, (double) size / pieces, (double) size / pieces, argb, false, (i, j, corners) -> 1);
    }

    // Draws a wall all the way around something. Each step of the profile is how far out and how high, from the top down
    static void drawWall(Painter painter, double[] foot, double[][] profile, double turn, int segments, double leanX, double leanZ, int x,
            int y, int w, int h, int argb, int visibleSides) {
        drawGrid(painter, segments, profile.length - 1, (i, j) -> {
            double angle = turn + 2 * Math.PI * i / segments;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double radius = profile[j][0];
            return new double[]{foot[0] + cos * radius, foot[1] + profile[j][1] + (cos * leanX + sin * leanZ) * radius,
                    foot[2] + sin * radius};
        }, x, y, (double) w / segments, (double) h / (profile.length - 1), argb, false, (i, j, corners) -> {
            double angle = (turn + 2 * Math.PI * i / segments + (turn + 2 * Math.PI * (i + 1) / segments)) / 2;
            double pieceHeight = profile[j][1] - profile[j + 1][1];
            double[] mid = getMiddle(corners);
            double[] outward = {Math.cos(angle) * pieceHeight, profile[j + 1][0] - profile[j][0], Math.sin(angle) * pieceHeight};
            if (isSideVisible(painter, mid, outward, visibleSides)) return getNearFade(painter, mid);
            return 0;
        });
    }

    static void drawWall(Painter painter, double[] foot, double[][] profile, double turn, int y, int h, int argb, int visibleSides) {
        drawWall(painter, foot, profile, turn, 32, 0, 0, 0, y, ATLAS_WIDTH, h, argb, visibleSides);
    }

    static void drawWall(Painter painter, double[] foot, double[][] profile, double turn, int y, int h, double alpha) {
        drawWall(painter, foot, profile, turn, y, h, white(alpha), BOTH_SIDES);
    }

    static void drawWall(Painter painter, double[] foot, double radius, double flare, double height, double turn, int repeats, int y,
            int argb, int visibleSides) {
        if (radius <= 0 || height <= 0) return;

        int segments = 32 * repeats;
        double topRadius = radius * flare;
        drawGrid(painter, segments, 1, (i, j) -> pointAround(foot, turn + 2 * Math.PI * i / segments, j == 0 ? topRadius : radius,
                j == 0 ? foot[1] + height : foot[1]),
                0, y, 8, 32,
                argb, false, (i, j, corners) -> {
            double angle = (turn + 2 * Math.PI * i / segments + (turn + 2 * Math.PI * (i + 1) / segments)) / 2;
            double[] mid = {foot[0] + Math.cos(angle) * (radius + topRadius) / 2, foot[1] + height / 2,
                    foot[2] + Math.sin(angle) * (radius + topRadius) / 2};
            if (!isSideVisible(painter, mid, new double[]{Math.cos(angle) * height, radius - topRadius, Math.sin(angle) * height},
                    visibleSides)) {
                return 0;
            }
            return toQuarters(Math.min(painter.getNearFade(mid), (lengthOf(sub(mid, painter.cameraPos)) / height - 1.2) / 0.6));
        });
    }

    static void drawHoop(Painter painter, double[] middle, double radius, double height, double turn, double leanX, double leanZ, int y,
            double alpha) {
        drawWall(painter, middle, new double[][]{{radius * 1.03, height / 2}, {radius, -height / 2}}, turn, 32, leanX, leanZ, 0, y,
                ATLAS_WIDTH, 16, white(alpha), BOTH_SIDES);
    }

    // A round wall with a curved side. The profile is in shares of the radius and height to keep its shape as it grows
    static void drawCurvedWall(Painter painter, double[][] profile, double[] foot, double radius, double height, double turn, int y,
            int pictureHeight, int piecesPerPicture, int repeats, int argb) {
        if (radius <= 0) return;
        int rows = profile.length - 1;
        drawGrid(painter, piecesPerPicture * repeats, rows,
                (i, j) -> pointAround(foot, turn + 2 * Math.PI * i / (piecesPerPicture * repeats), radius * profile[j][0],
                foot[1] + height * profile[j][1]), 0,
                y, (double) ATLAS_WIDTH / piecesPerPicture, (double) pictureHeight / rows, argb, false, (i, j, corners) -> {
            double[] mid = {(corners[0] + corners[3] + corners[6] + corners[9]) / 4, (corners[1] + corners[7]) / 2,
                    (corners[2] + corners[5] + corners[8] + corners[11]) / 4};
            return getDistanceFade(lengthOf(sub(painter.cameraPos, mid)));
        });
    }

    // Draws a ball by puffing out a cube. A normal sphere squishes the picture at the top
    private static void drawBall(Painter painter, double[] foot, double radius, double height, double turn, int sidesY, int topX, int topY,
            int argb, BallPiece side) {
        if (radius <= 0 || height <= 0) return;
        for (int face : BALL_FACES) {
            boolean isTop = face == 4;
            int rows = isTop ? 8 : 4;
            int pictureX = isTop ? topX : 64 * face;
            int pictureY = isTop ? topY : sidesY;
            drawGrid(painter, 8, rows, (i, j) -> getBallPoint(foot, radius, height, turn, face, i, j), pictureX,
                    pictureY, 8, 8, argb, false, (i, j, corners) -> side.getOpacity(face, i, j, corners));
        }
    }

    private interface BallPiece {
        double getOpacity(int face, int i, int j, double[] corners);
    }

    private static double[] getBallPoint(double[] foot, double radius, double height, double turn, int face, double i, double j) {
        double[] unitPoint = getUnitBallPoint(face, i, j);
        double cos = Math.cos(turn);
        double sin = Math.sin(turn);
        return new double[]{foot[0] + (unitPoint[0] * cos - unitPoint[2] * sin) * radius, foot[1] + unitPoint[1] * height,
                foot[2] + (unitPoint[0] * sin + unitPoint[2] * cos) * radius};
    }

    private static double[] getUnitBallPoint(int face, double i, double j) {
        double angle = Math.toRadians(i / 8 * 90 - 45);
        if (face == 4) return normalise(new double[]{Math.tan(angle), 1, Math.tan(Math.toRadians(j / 8 * 90 - 45))});
        double longitude = face * Math.PI / 2 + angle;
        return normalise(new double[]{Math.cos(longitude), Math.tan(Math.toRadians(45 * (1 - j / 4))) * Math.cos(angle),
                Math.sin(longitude)});
    }

    static void drawShell(Painter painter, double[] foot, double radius, double height, double turn, int sidesY, int topX, int topY,
            int argb, int visibleSides) {
        drawBall(painter, foot, radius, height, turn, sidesY, topX, topY, argb, (face, i, j, corners) -> {
            double[] mid = getBallPoint(foot, radius, height, turn, face, i + 0.5, j + 0.5);
            double[] outward = sub(mid, foot);
            double[] facing = {outward[0] / radius / radius, outward[1] / height / height, outward[2] / radius / radius};
            if (isSideVisible(painter, mid, facing, visibleSides)) {
                return 1;
            }
            return 0;
        });
    }

    static void drawDome(Painter painter, double[] foot, double radius, double height, double turn, int sidesY, int topX, int topY, int argb,
            int visibleSides, double scatter, double fall) {
        drawBall(painter, foot, radius, height, turn, sidesY, topX, topY, argb, (face, i, j, corners) -> {
            double[] mid = getMiddle(corners);
            double[] outward = sub(mid, foot);
            double[] facing = {outward[0] / radius / radius, outward[1] / height / height, outward[2] / radius / radius};
            if (!isSideVisible(painter, mid, facing, visibleSides)) {
                return 0;
            }
            if (scatter > 0) {
                double[] offset = mul(normalise(outward), scatter * (0.35 + 0.65 * hash(face * 64L + i * 8L + j, 77)));
                for (int k = 0; k < 12; k++) corners[k] += offset[k % 3] - (k % 3 == 1 ? fall : 0);
            }
            return getNearFade(painter, mid);
        });
    }

    static void drawHalo(Painter painter, double[] foot, double radius, double height, int rgb, double alpha) {
        float[] uv = toCornerUvs(getUv(SOLID));
        for (int i = 0; i < 48; i++) {
            for (int j = 0; j < 12; j++) {
                double[] dir = getDirection(2 * Math.PI * (i + 0.5) / 48, Math.PI / 2 * (j + 0.5) / 12);
                double[] outward = normalise(new double[]{dir[0] / radius, dir[1] / height, dir[2] / radius});
                double facing = dot(outward, normalise(sub(painter.cameraPos, getDomePoint(foot, radius, height, i + 0.5, j + 0.5))));
                if (facing > 0) continue;
                painter.sink.quad(createQuad(getDomePoint(foot, radius, height, i, j), getDomePoint(foot, radius, height, i + 1, j),
                        getDomePoint(foot, radius, height, i + 1, j + 1), getDomePoint(foot, radius, height, i, j + 1)), uv,
                        argb(rgb, alpha * toQuarters(1 + facing)), false);
            }
        }
    }

    private static double[] getDomePoint(double[] foot, double radius, double height, double i, double j) {
        double[] dir = getDirection(2 * Math.PI * i / 48, Math.PI / 2 * j / 12);
        return new double[]{foot[0] + dir[0] * radius, foot[1] + dir[1] * height, foot[2] + dir[2] * radius};
    }

    static void drawHalfTube(Painter painter, double[][] points, double[] radii, double[] pixelsAlong, double scale, int y, double slide,
            boolean inSteps) {
        int last = points.length - 1;
        double[][][] rims = new double[last + 1][9][];
        for (int i = 0; i <= last; i++) {
            double[] direction = normalise(sub(points[Math.min(last, i + 1)], points[Math.max(0, i - 1)]));
            double[] toEye = sub(painter.cameraPos, points[i]);
            double[] front = normalise(sub(toEye, mul(direction, dot(toEye, direction))));
            double[] across = cross(direction, front);
            for (int k = 0; k <= 8; k++) {
                double angle = Math.PI * k / 8;
                rims[i][k] = add(points[i], add(mul(across, -Math.cos(angle) * radii[i] * scale),
                        mul(front, Math.sin(angle) * radii[i] * scale)));
            }
        }

        for (int i = 0; i < last; i++) {
            double startPixel = Math.floor(pixelsAlong[i] - slide);
            double pixelWidth = Math.max(1, Math.floor(pixelsAlong[i + 1] - slide) - startPixel);
            double x = wrapToStrip(startPixel);
            double nearFade = (lengthOf(sub(points[i], painter.cameraPos)) - radii[i] - 0.8) / 0.8;
            for (int k = 0; k < 8; k++) {
                double rightEdge = ATLAS_WIDTH;
                double alpha = nearFade;
                if (inSteps) {
                    rightEdge = x + 16;
                    alpha = toQuarters(nearFade);
                }
                painter.drawAtlasPart(createQuad(rims[i][k], rims[i + 1][k], rims[i + 1][k + 1], rims[i][k + 1]), x, y + 4 * k,
                        Math.min(rightEdge, x + pixelWidth), y + 4 * k + 4, white(alpha), false);
            }
        }
    }

    interface TubeRadius {
        double getRadius(int i, double texel, double around);
    }

    // Draws a tube that bends through all the points. Each gap between two points uses 8 pixels of the strip
    static void drawTube(Painter painter, double[][] points, TubeRadius thickness, int y, double slide, double turn, int argb) {
        if (argb >>> 24 < 3) return;

        int lastPoint = points.length - 1;
        int sides = 16;
        double[][] previousRing = null;
        for (int i = 0; i <= lastPoint; i++) {
            double[] direction = normalise(sub(points[Math.min(lastPoint, i + 1)], points[Math.max(0, i - 1)]));
            double[] side = normalise(cross(direction, Math.abs(direction[1]) > 0.95 ? new double[]{1, 0, 0} : up(1)));
            double[] up = cross(side, direction);
            double[][] ring = new double[sides + 1][];
            for (int j = 0; j <= sides; j++) {
                double angle = turn + 2 * Math.PI * j / sides;
                double pointRadius = thickness.getRadius(i, wrapToStrip(8 * i - Math.floor(slide)), (double) j / sides);
                ring[j] = add(add(points[i], mul(side, Math.cos(angle) * pointRadius)), mul(up, Math.sin(angle) * pointRadius));
            }
            if (previousRing != null) {
                for (int j = 0; j < sides; j++) {
                    double[] corners = createQuad(previousRing[j + 1], ring[j + 1], ring[j], previousRing[j]);
                    double[] mid = getMiddle(corners);
                    double[] toEye = sub(painter.cameraPos, mid);
                    if (dot(sub(mid, mul(add(points[i], points[i - 1]), 0.5)), toEye) <= 0) continue;
                    double x = wrapToStrip(8 * (i - 1) - Math.floor(slide));
                    painter.drawAtlasPart(corners, x, y + 8 * (j % 8), x + 8, y + 8 * (j % 8) + 8,
                            multiplyAlpha(argb, getDistanceFade(lengthOf(toEye))), false);
                }
            }
            previousRing = ring;
        }
    }

    private static double wrapToStrip(double x) { return x - Math.floor(x / STRIP_LENGTH) * STRIP_LENGTH; }

    static void drawTorus(Painter painter, double[] mid, double radius, double thickness, double[] holeDirection, double spin, int y,
            int argb) {
        if (radius <= 0 || thickness <= 0) return;

        double[] axis = normalise(holeDirection);
        double[] side = normalise(cross(axis, Math.abs(axis[1]) > 0.95 ? new double[]{1, 0, 0} : up(1)));
        double[] up = cross(side, axis);
        drawGrid(painter, 32, 8, (i, j) -> {
            double angle = spin + 2 * Math.PI * i / 32;
            double tubeAngle = 2 * Math.PI * j / 8;
            double[] outward = add(mul(side, Math.cos(angle)), mul(up, Math.sin(angle)));
            return add(mid, add(mul(outward, radius - thickness * Math.cos(tubeAngle)), mul(axis, thickness * Math.sin(tubeAngle))));
        }, 0, y, 8, 4, argb, false, (i, j, corners) -> {
            double angle = spin + 2 * Math.PI * (i + 1) / 32 - Math.PI / 32;
            double tubeAngle = 2 * Math.PI * (j + 0.5) / 8;
            double[] outward = add(mul(side, Math.cos(angle)), mul(up, Math.sin(angle)));
            double[] toEye = sub(painter.cameraPos, getMiddle(corners));
            if (dot(add(mul(outward, -Math.cos(tubeAngle)), mul(axis, Math.sin(tubeAngle))), toEye) > 0) {
                return getDistanceFade(lengthOf(toEye));
            }
            return 0;
        });
    }

    static void drawBand(Painter painter, double[][] topEdge, double[][] bottomEdge, int y, double pixelsPerPoint, double slide, int argb) {
        for (int i = 0; i + 1 < topEdge.length; i++) {
            double x = wrapToStrip(Math.floor(pixelsPerPoint * i - slide));
            double nearFade = getDistanceFade(lengthOf(sub(mul(add(topEdge[i], bottomEdge[i + 1]), 0.5), painter.cameraPos)));
            painter.drawAtlasPart(createQuad(bottomEdge[i], bottomEdge[i + 1], topEdge[i + 1], topEdge[i]), x, y,
                    x + Math.min(16, pixelsPerPoint), y + 16, multiplyAlpha(argb, nearFade), false);
        }
    }

    static void drawBand(Painter painter, int pieces, int y, double pixelsPerPoint, double slide, int argb, Edges edgesAt) {
        double[][] topEdge = new double[pieces + 1][];
        double[][] bottomEdge = new double[pieces + 1][];
        for (int i = 0; i <= pieces; i++) {
            double[][] pair = edgesAt.getEdges((double) i / pieces);
            topEdge[i] = pair[0];
            bottomEdge[i] = pair[1];
        }
        drawBand(painter, topEdge, bottomEdge, y, pixelsPerPoint, slide, argb);
    }

    interface Edges {
        double[][] getEdges(double progress);
    }

    static double[][] createLine(double[] from, double[] to, int pieces) {
        double[][] points = new double[pieces + 1][];
        for (int i = 0; i <= pieces; i++) points[i] = lerp(from, to, (double) i / pieces);
        return points;
    }

    // The pictures for the sides of a box. x, y, width and height on the atlas
    record BoxPictures(int[] side, int[] top, int[] under) {}

    static double[][] getAxes(double yaw, double pitch, double roll) {
        double[][] axes = getTiltedAxes(yaw, pitch);
        double cos = Math.cos(roll);
        double sin = Math.sin(roll);
        return new double[][]{add(mul(axes[0], cos), mul(axes[1], sin)), add(mul(axes[1], cos), mul(axes[0], -sin)), axes[2]};
    }

    // Builds something out of boxes, each from x, y, z to x, y, z in pixels. Skips any parts hidden inside another box
    static void drawModel(Painter painter, double[] origin, double[][] axes, double size, int[][] boxes, BoxPictures skin, int top,
            int argb) {
        if (size <= 0) return;

        for (int face = 0; face < 6; face++) {
            int sign = face % 2 == 0 ? 1 : -1;
            int faceAxis = face / 2;
            int acrossAxis = faceAxis == 0 ? 2 : 0;
            int upAxis = faceAxis == 1 ? 2 : 1;
            double[] outward = normalise(mul(axes[faceAxis], sign));
            int[] picture;
            if (faceAxis != 1) picture = skin.side;
            else if (sign > 0) picture = skin.top;
            else picture = skin.under;
            double brightness = Math.round(16 * (outward[1] * outward[1] * (outward[1] > 0 ? 1 : 0.55) + 0.88 * outward[2] * outward[2]
                    + 0.72 * outward[0] * outward[0])) / 16.0;
            for (int boxIndex = 0; boxIndex < boxes.length; boxIndex++) {
                int[] box = boxes[boxIndex];
                int colour = darken(argb, Math.min(1, brightness) * (1 - 0.07 * (boxIndex % 3)));
                int facePos = sign > 0 ? box[3 + faceAxis] : box[faceAxis];
                double[] mid = new double[3];
                mid[faceAxis] = facePos;
                mid[acrossAxis] = (box[acrossAxis] + box[acrossAxis + 3]) / 2.0;
                mid[upAxis] = (box[upAxis] + box[upAxis + 3]) / 2.0;
                if (dot(outward, sub(painter.cameraPos, getWorldPos(origin, axes, size, mid))) <= 0) continue;
                for (int i = box[acrossAxis], nextI; i < box[acrossAxis + 3]; i = nextI) {
                    int picX = Math.floorMod(i + (faceAxis == 1 ? picture[2] / 2 : 37 * face), picture[2]);
                    nextI = Math.min(box[acrossAxis + 3], i + 16 - picX % 16);
                    for (int j = box[upAxis], nextJ; j < box[upAxis + 3]; j = nextJ) {
                        nextJ = Math.min(box[upAxis + 3], j + 16 - Math.floorMod(faceAxis == 1 ? j + picture[3] / 2 : j - top, 16));
                        int picY = Math.floorMod(faceAxis == 1 ? j + picture[3] / 2 : top - nextJ, picture[3]);
                        if (isInsideOtherBox(boxes, box, faceAxis, facePos + sign * 0.5, acrossAxis, i, nextI, upAxis, j, nextJ)) continue;
                        mid[acrossAxis] = (i + nextI) / 2.0;
                        mid[upAxis] = (j + nextJ) / 2.0;
                        double[] corners = new double[12];
                        double[] corner = new double[3];
                        corner[faceAxis] = facePos;
                        for (int k = 0; k < 4; k++) {
                            corner[acrossAxis] = k == 1 || k == 2 ? nextI : i;
                            corner[upAxis] = k >= 2 == (faceAxis != 1) ? nextJ : j;
                            System.arraycopy(getWorldPos(origin, axes, size, corner), 0, corners, 3 * k, 3);
                        }
                        painter.drawAtlasPart(corners, picture[0] + picX, picture[1] + picY, picture[0] + picX + nextI - i,
                                picture[1] + picY + nextJ - j, multiplyAlpha(colour,
                                getNearFade(painter, getWorldPos(origin, axes, size, mid), size * 8)), false);
                    }
                }
            }
        }
    }

    private static double[] getWorldPos(double[] origin, double[][] axes, double size, double[] point) {
        return add(origin, mul(add(add(mul(axes[0], point[0]), mul(axes[1], point[1])), mul(axes[2], point[2])), size));
    }

    private static boolean isInsideOtherBox(int[][] boxes, int[] ownBox, int faceAxis, double facePos, int acrossAxis, int u0, int u1,
            int upAxis, int v0, int v1) {
        for (int[] box : boxes) {
            if (box != ownBox && facePos > box[faceAxis] && facePos < box[faceAxis + 3] && u0 >= box[acrossAxis]
                    && u1 <= box[acrossAxis + 3] && v0 >= box[upAxis] && v1 <= box[upAxis + 3]) {
                return true;
            }
        }
        return false;
    }
}
