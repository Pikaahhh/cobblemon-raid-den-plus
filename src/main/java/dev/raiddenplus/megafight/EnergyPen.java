package dev.raiddenplus.megafight;

import java.util.function.BinaryOperator;
import java.util.function.DoubleFunction;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

class EnergyPen extends ScenePen {
    interface Wide {
        double getWidth(int step, double shownProgress);
    }

    interface Row {
        void draw(double[] square, double pathProgress, double shownProgress, int rowsFromMiddle);
    }

    private static final double FADE_START_DISTANCE = 1.8;
    private static final double FADE_LENGTH = 2.6;

    double originX, originY, originZ;
    double pixelSize = PIXEL;
    double[] right, up;
    double[] toCamera;
    final double[] cardCorners = new double[12];
    private final double[] cameraCorners = new double[12];

    void setOrigin(double x, double y, double z, double middleHeight, double newPixelSize) {
        originX = x - eye[0];
        originY = y - eye[1];
        originZ = z - eye[2];
        pixelSize = newPixelSize;
        toCamera = normalise(new double[]{-originX, -originY - middleHeight, -originZ});
        right = normalise(new double[]{toCamera[2], 0, -toCamera[0]});
        up = cross(toCamera, right);
    }

    void drawHalo(double radius, int sides, int rgb, double strength) {
        double[] centre = {originX, originY, originZ};
        double distance = lengthOf(centre);
        if (strength <= 0.02 || distance < FADE_START_DISTANCE) return;
        addHalo(centre, right, up, Math.min(radius, distance * 0.55), sides, rgb, strength);
    }

    void drawSquare(double[] square, int rgb, double alpha) {
        for (int i = 0; i < 12; i += 3) {
            cameraCorners[i] = originX + square[i];
            cameraCorners[i + 1] = originY + square[i + 1];
            cameraCorners[i + 2] = originZ + square[i + 2];
        }
        double distanceSum = sumCornerDistances(cameraCorners);
        alpha = roundToQuarter(alpha * Math.min(1, (distanceSum / 4 - FADE_START_DISTANCE) / FADE_LENGTH));
        if (alpha > 0) addSquare(cameraCorners, distanceSum, argb(rgb, alpha));
    }

    void drawCard(double[] centre, double[] widthAxis, double[] heightAxis, double width, double height, int rgb, double alpha) {
        if (width <= 0 || height <= 0) return;
        for (int i = 0; i < 12; i++) {
            int corner = i / 3;
            int axis = i % 3;
            double sideShare = 0.5;
            if (corner == 0 || corner == 3) sideShare = -0.5;
            double upShare = corner < 2 ? -0.5 : 0.5;
            cardCorners[i] = centre[axis] + widthAxis[axis] * width * sideShare + heightAxis[axis] * height * upShare;
        }
        drawSquare(cardCorners, rgb, alpha);
    }

    // Draws a ribbon along a path but only from the tail to the head. widthAxis gets its direction and position
    // pathProgress is how far along the whole path it is, shownProgress is how far along the part you can see
    void drawRibbon(DoubleFunction<double[]> path, int steps, double tail, double head, BinaryOperator<double[]> widthAxis,
            Wide width, Row row) {
        double[] previous = null;
        double[] previousSide = null;
        double[] square = new double[12];
        for (int i = (int) Math.floor(tail * steps); i <= Math.ceil(head * steps); i++) {
            double pathProgress = clamp01((double) i / steps);
            double shownProgress = clamp01((pathProgress - tail) / Math.max(1e-6, head - tail));
            double[] at = path.apply(pathProgress);
            double[] side = widthAxis.apply(sub(path.apply(pathProgress + 0.01), path.apply(pathProgress - 0.01)), at);
            int columns = 0;
            if (previous != null) columns = (int) Math.round(width.getWidth(i, shownProgress));
            for (int column = 0; column < columns; column++) {
                double low = (column - columns / 2.0) * pixelSize;
                double high = low + pixelSize;
                for (int axis = 0; axis < 3; axis++) {
                    square[axis] = previous[axis] + previousSide[axis] * low;
                    square[3 + axis] = previous[axis] + previousSide[axis] * high;
                    square[6 + axis] = at[axis] + side[axis] * high;
                    square[9 + axis] = at[axis] + side[axis] * low;
                }
                row.draw(square, pathProgress, shownProgress, (int) Math.abs(column + 0.5 - columns / 2.0));
            }
            previous = at;
            previousSide = side;
        }
    }
}
