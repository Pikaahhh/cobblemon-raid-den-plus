package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

final class LusterLook {
    private static final double PX = 1 / 8.0;
    private static final int[] RAINBOW = {0xFF6A8C, 0xFFB45A, 0xFFF08C, 0x8CF0A0, 0x6CC8FF, 0xB48CFF};
    private static final int[] PALE_RAINBOW = {0xFFC0D0, 0xFFDCB8, 0xFFFAD0, 0xD0FFDC, 0xC8ECFF, 0xE0D0FF};
    private static final int WHITE = 0xFFFFFF;
    private static final int SOLID = 0xFF000000;

    private LusterLook() {}

    private static double hash(long i, long j) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (j * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    static void drawBall(PlainPen pen, Vec3 pos, double radius, Vec3 right, Vec3 up, double time) {
        double pixelSize = radius > 1 ? PX : PX / 2;
        int halfRows = (int) Math.round(radius / pixelSize);
        for (int row = -halfRows; row < halfRows; row++) {
            double y = (row + 0.5) / halfRows;
            double rowHeight = (row + 0.5) * pixelSize;
            int runStart = 0, runColour = -1;
            for (int i = -halfRows; i <= halfRows; i++) {
                double x = (i + 0.5) / halfRows;
                double distanceSqr = x * x + y * y;
                int colour;
                if (i == halfRows || distanceSqr > 1) colour = -1;
                else colour = getBallColour(x, y, Math.sqrt(1 - distanceSqr), time);
                if (colour == runColour) continue;
                double runMiddle = (runStart + i) * 0.5 * pixelSize;
                if (runColour >= 0) {
                    pen.drawQuad(pos.x + right.x * runMiddle + up.x * rowHeight, pos.y + right.y * runMiddle + up.y * rowHeight,
                            pos.z + right.z * runMiddle + up.z * rowHeight, right, (i - runStart) * 0.5 * pixelSize, up, pixelSize / 2,
                            SOLID | runColour);
                }
                runColour = colour;
                runStart = i;
            }
        }
    }

    private static int getBallColour(double x, double y, double z, double time) {
        double brightness = -0.45 * x + 0.55 * y + 0.7 * z;
        if (z >= 0.66) {
            return brightness > 0.5 ? WHITE : 0xF4E8FF;
        }
        if (z >= 0.42 && brightness > 0.75) return WHITE;
        int hue = Math.floorMod((int) Math.floor((Math.atan2(y, x) / (2 * Math.PI) + 0.35 * z) * 12 + time * 3), 6);
        return (z < 0.42 ? RAINBOW : PALE_RAINBOW)[hue];
    }

    static void drawGathering(PlainPen pen, Vec3 pos, double ballRadius, Vec3 right, Vec3 up, double time, double gatherProgress) {
        for (int i = 0; i < (int) (30 + 60 * gatherProgress); i++) {
            double cycle = time / (0.9 + 0.5 * hash(i, 1)) + hash(i, 2);
            long seed = i * 131L + (long) Math.floor(cycle);
            double directionY = hash(seed, 4) * 2 - 1;
            double directionXZ = Math.sqrt(1 - directionY * directionY);
            double startDistance = ballRadius + (4 + 3 * hash(seed, 5));
            for (int tail = 0; tail < 3; tail++) {
                double progress = cycle - Math.floor(cycle) - tail * 0.04;
                double distance = startDistance + (ballRadius * 0.8 - startDistance) * progress * progress;
                if (progress <= 0) break;
                double angle = 2 * Math.PI * hash(seed, 3) + progress * 1.2;
                double halfSize = PX * (tail == 0 ? 0.75 : 0.5);
                int opacity;
                if (progress < 0.15) opacity = 0x80;
                else if (tail == 0) opacity = 0xFF;
                else opacity = 0xC0 - 0x40 * (tail - 1);
                int rgb = i % 3 != 0 ? RAINBOW[i % 6] : WHITE;
                pen.drawQuad(pos.x + Math.cos(angle) * directionXZ * distance, pos.y + directionY * distance,
                        pos.z + Math.sin(angle) * directionXZ * distance, right, halfSize, up, halfSize, opacity << 24 | rgb);
            }
        }
    }

    // The middle of a ring on the ground. The last three are for the arena's wall because rings stop there
    record Place(double x, double y, double z, double centreX, double centreZ, double wallRadius) {
        boolean isInsideWall(double dx, double dz) {
            double fromCentreX = x + dx - centreX, fromCentreZ = z + dz - centreZ;
            return fromCentreX * fromCentreX + fromCentreZ * fromCentreZ <= wallRadius * wallRadius;
        }
    }

    private interface Paint {
        int getColour(double distance, double angle);
    }

    private static final int ANGLE_TABLE_SIZE = 360; // Enough to get across a normal arena
    private static final double PI_ERROR = 1.2246467991473532E-16; // Math.PI is this much smaller than the real pi
    static double[] angleTable;

    private static double getAngle(double[] table, int column, int row) {
        int x = column < 0 ? ~column : column;
        int z = row < 0 ? ~row : row;
        boolean isInTable = x < ANGLE_TABLE_SIZE && z < ANGLE_TABLE_SIZE;
        double angle = isInTable ? table[z * ANGLE_TABLE_SIZE + x] : 0;
        if (angle == 0) angle = Math.atan2((z + 0.5) * PX, (x + 0.5) * PX);
        if (isInTable) table[z * ANGLE_TABLE_SIZE + x] = angle;
        if (column < 0) angle = Math.PI - (angle - PI_ERROR);
        return Math.toDegrees(row < 0 ? -angle : angle);
    }

    private static void drawOnFloor(PlainPen pen, Place place, double lift, double inner, double outer, Paint paint) {
        int halfRows = (int) Math.ceil(outer / PX);
        double[] table = angleTable;
        if (table == null) angleTable = table = new double[ANGLE_TABLE_SIZE * ANGLE_TABLE_SIZE];
        for (int row = -halfRows; row < halfRows; row++) {
            double z = (row + 0.5) * PX;
            double outerSqr = outer * outer - z * z;
            double innerSqr = inner * inner - z * z;
            if (outerSqr <= 0) continue;
            double fromCentreZ = place.z + z - place.centreZ;
            double wallHalfWidth = Math.sqrt(Math.max(0, place.wallRadius * place.wallRadius - fromCentreZ * fromCentreZ));
            double wallMiddle = place.centreX - place.x;
            int firstColumn = (int) Math.floor((wallMiddle - wallHalfWidth) / PX) - 1;
            int lastColumn = (int) Math.ceil((wallMiddle + wallHalfWidth) / PX) + 1;
            int outerColumn = (int) Math.ceil(Math.sqrt(outerSqr) / PX);
            int innerColumn = innerSqr <= 0 ? 0 : (int) Math.floor(Math.sqrt(innerSqr) / PX);
            for (int side = 0; side < 2; side++) {
                int runStart = Math.max(firstColumn, side == 0 ? innerColumn : -outerColumn);
                int end = Math.min(lastColumn, side == 0 ? outerColumn : -innerColumn);
                int runColour = 0;
                for (int i = runStart; i <= end; i++) {
                    double x = (i + 0.5) * PX;
                    double distance = Math.sqrt(x * x + z * z);
                    int colour;
                    if (i == end || distance < inner || distance > outer || !place.isInsideWall(x, z)) colour = 0;
                    else colour = paint.getColour(distance, getAngle(table, i, row));
                    if (colour == runColour) continue;
                    if (runColour != 0) {
                        pen.drawQuad(place.x + (runStart + i) * 0.5 * PX, place.y + lift, place.z + z, (i - runStart) * 0.5 * PX, 0, 0, 0, 0,
                                PX / 2, runColour);
                    }
                    runColour = colour;
                    runStart = i;
                }
            }
        }
    }

    // How far this angle is from the closest gap in the ring. Below 0 is inside the gap
    private static double degreesFromGap(double angle, double gapAngle) {
        double offset = angle - gapAngle + LusterAct.SECTOR_DEGREES / 2;
        offset -= Math.floor(offset / LusterAct.SECTOR_DEGREES) * LusterAct.SECTOR_DEGREES;
        return Math.abs(offset - LusterAct.SECTOR_DEGREES / 2) - LusterAct.GAP_DEGREES / 2;
    }

    static void drawRing(PlainPen pen, Place place, double radius, double gapAngle, double time) {
        double halfThickness = LusterAct.RING_THICKNESS / 2;
        double roundedRadius = Math.round(radius / PX) * PX;
        drawOnFloor(pen, place, 0.06, Math.max(0, roundedRadius - halfThickness), roundedRadius + halfThickness, (distance, angle) -> {
            double fromGap = degreesFromGap(angle, gapAngle);
            double fromOuterEdge = roundedRadius + halfThickness - distance;
            if (fromGap <= 0) return 0;
            if (fromOuterEdge < 0.3 || fromGap * Math.PI / 180 * distance < 0.25) return SOLID | WHITE;
            int hue = Math.floorMod((int) Math.floor(angle / 7.5 + time * 4), 6);
            if (fromOuterEdge < 0.65) return SOLID | PALE_RAINBOW[hue];
            return (fromOuterEdge < 1.1 ? 0xF0000000 : 0x90000000) | RAINBOW[hue];
        });
    }

    static void drawSparks(PlainPen pen, Place place, double radius, double gapAngle, Vec3 right, Vec3 up, double time) {
        int sparkCount = (int) Math.min(420, 2 * Math.PI * radius / 0.22);
        for (int i = 0; i < sparkCount; i++) {
            double angle = 360.0 * hash(i, 7) - 180;
            double distance = radius + LusterAct.RING_THICKNESS * (hash(i, 8) - 0.35);
            double x = Math.cos(Math.toRadians(angle)) * distance, z = Math.sin(Math.toRadians(angle)) * distance;
            if (degreesFromGap(angle, gapAngle) <= 0 || !place.isInsideWall(x, z)) continue;
            double cycle = time / (0.35 + 0.3 * hash(i, 9)) + hash(i, 10);
            double progress = cycle - Math.floor(cycle);
            double halfSize = PX * (progress < 0.6 ? 0.75 : 0.5);
            int opacity = progress < 0.5 ? 0xFF : 0xA0;
            int rgb = i % 2 != 0 ? RAINBOW[i % 6] : WHITE;
            pen.drawQuad(place.x + x, place.y + 0.1 + progress * (0.5 + 0.9 * hash(i, 11)), place.z + z, right, halfSize, up, halfSize,
                    opacity << 24 | rgb);
        }
    }

    static void drawWarning(PlainPen pen, Place place, double gapAngle, double progress, double time) {
        drawOnFloor(pen, place, 0.05, 0, LusterAct.RING_START_RADIUS + 9 * progress, (distance, angle) -> {
            double linePhase = distance - time * 5;
            linePhase -= Math.floor(linePhase / 1.5) * 1.5;
            if (degreesFromGap(angle, gapAngle) <= 0) return 0;
            if (linePhase < 0.25) return 0xC0E0D0FF;
            return linePhase < 0.5 ? 0x80B48CFF : 0x30B48CFF;
        });
    }
}
