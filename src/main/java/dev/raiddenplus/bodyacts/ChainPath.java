package dev.raiddenplus.bodyacts;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class ChainPath {
    public static final double HIT_SECONDS = 1.83;
    private static final double LINK_SPACING = 9;
    private static final double HANGING_SIZE = 0.54;
    private static final double TILT_ANGLE = 0.42;
    private static final double TURNS_AROUND_TARGET = 1.8;
    private static final double ARRIVE_SECONDS = 0.75;
    private static final double WOUND_SECONDS = 1.25;
    private static final int POINTS_PER_SIDE = 160;

    public record Link(Vec3 pos, Vec3 x, Vec3 y, Vec3 z, double size, boolean isShackle) {
        private static Link create(Vec3 pos, Vec3 up, Vec3 z, double tiltAngle, double size, boolean shackle) {
            Vec3 y = up.scale(Math.cos(tiltAngle)).add(up.cross(z).scale(Math.sin(tiltAngle)));
            return new Link(pos, y.cross(z), y, z, size, shackle);
        }
    }

    private ChainPath() {}

    public static List<Link> getHangingLinks(float[] row, double totalLength) {
        Vec3[] points = new Vec3[(row.length - 1) / 3];
        for (int i = 0; i < points.length; i++) points[i] = new Vec3(row[3 * i + 1], row[3 * i + 2], row[3 * i + 3]);
        double pointSpacing = totalLength / (points.length - 1);
        List<Double> middles = new ArrayList<>();
        // Pecharunt only has 9 links but a pack could have a chain that never ends
        for (double distance = row[0] - 4.5 * HANGING_SIZE; distance > -4
                && middles.size() < 200; distance -= (middles.size() == 1 ? 8.5 : LINK_SPACING) * HANGING_SIZE) {
            middles.add(distance);
        }

        List<Link> links = new ArrayList<>();
        Vec3 up = new Vec3(0, 1, 0);
        for (int k = middles.size() - 1; k >= 0; k--) {
            double distance = middles.get(k);
            Vec3 direction = toUnit(getPoint(points, (distance - 2) / pointSpacing)
                    .subtract(getPoint(points, (distance + 2) / pointSpacing)));
            up = up.subtract(direction.scale(up.dot(direction)));
            if (Math.abs(up.x) + Math.abs(up.y) + Math.abs(up.z) < 1e-3) {
                up = new Vec3(1 - direction.x * direction.x, -direction.x * direction.y, -direction.x * direction.z);
            }
            up = toUnit(up);
            double tilt = (k % 2 == 0 ? TILT_ANGLE : -TILT_ANGLE)
                    + Math.PI / 2 * easeBetween(distance, 0.1 * totalLength, 0.6 * totalLength);
            links.add(Link.create(getPoint(points, distance / pointSpacing), up, direction, tilt, HANGING_SIZE, k == 0));
        }
        return links;
    }

    public static List<Link> getThrownLinks(double t, double hitSeconds, double[] startPos, double[] target, boolean isHit) {
        t *= HIT_SECONDS / hitSeconds;
        double endSeconds = isHit ? 2.6 : WOUND_SECONDS;
        if (t < 0.28 || t > endSeconds) return List.of();

        double targetWidth = target[4];
        double maxHeight = target[5] * 0.9;
        double coilRadius = targetWidth * 0.72 + 0.1;
        double tightness = 1 - 0.14 * easeBetween(t, 1.18, 1.63) + 0.12 * easeBetween(t, 1.72, 1.98);
        double radius = coilRadius * tightness * (1.25 - 0.25 * easeBetween(t, ARRIVE_SECONDS, WOUND_SECONDS));
        double coilLength = 2 * Math.PI * TURNS_AROUND_TARGET * coilRadius;
        double size = Math.min(maxHeight * 16 / 10 / (TURNS_AROUND_TARGET + 1),
                Math.max(0.35, Math.min(1.4, coilLength / 38 * 16 / LINK_SPACING)));
        double linkHeight = 10.0 / 16 * size;
        int linkCount = Math.max(24, Math.min(70, (int) Math.round(coilLength * 16 / LINK_SPACING / size) + 1));
        double startSpread = Math.min(0.3, 2 / coilLength);
        double spread = startSpread + (1 - startSpread) * easeBetween(t, 0.28 + 0.1, WOUND_SECONDS - 0.2);
        double linkSpacing = size * LINK_SPACING / 16 * spread;
        double halfLength = linkSpacing * (linkCount - 1) / 2;
        double woundLength = 0;
        if (isHit) woundLength = easeBetween(t, ARRIVE_SECONDS - 0.12, WOUND_SECONDS) * (halfLength * 1.3);
        double coilHeight = Math.min(maxHeight - linkHeight,
                Math.max(target[3] * 0.62, TURNS_AROUND_TARGET * size) * (1 + 1.4 * (1 - tightness)));

        Vec3 startVec = new Vec3(startPos[0], startPos[1], startPos[2]);
        double targetDistance = Math.max(1e-3, Math.hypot(target[0] - startVec.x, target[2] - startVec.z));
        double dx = (target[0] - startVec.x) / targetDistance;
        double dz = (target[2] - startVec.z) / targetDistance;
        double flightProgress = easeBetween(t, 0.2, ARRIVE_SECONDS);
        double travelled = flightProgress;
        double missDistance = 0;
        if (!isHit) {
            travelled = flightProgress + Math.max(0, t - ARRIVE_SECONDS) * 1.6;
            missDistance = targetWidth / 2 + 0.9;
        }

        double stopDistance = isHit ? radius : 0;
        double goalX = target[0] - dz * missDistance, goalZ = target[2] + dx * missDistance;
        double x = startVec.x + (goalX - dx * stopDistance - startVec.x) * travelled;
        double y = startVec.y + (target[1] + Math.min(target[3] / 2, maxHeight - (linkHeight + coilHeight) / 2) - startVec.y)
                * Math.min(1, travelled);
        double z = startVec.z + (goalZ - dz * stopDistance - startVec.z) * travelled;
        double spinLeft = 1 - Math.min(1, (t - 0.28) / (WOUND_SECONDS + 0.2 - 0.28));
        double angle = Math.atan2(-dz, -dx) + 2 * Math.PI * 2.1 * (1 - spinLeft * spinLeft);
        double holdStrength = 0;
        if (isHit) holdStrength = easeBetween(t, ARRIVE_SECONDS - 0.15, ARRIVE_SECONDS + 0.12);
        Vec3 chainMiddle = new Vec3(x + (goalX + Math.cos(angle) * radius - x) * holdStrength, y,
                z + (goalZ + Math.sin(angle) * radius - z) * holdStrength);

        Vec3[] points = new Vec3[2 * POINTS_PER_SIDE + 1];
        points[POINTS_PER_SIDE] = chainMiddle;
        double pointSpacing = halfLength * 1.05 / POINTS_PER_SIDE;
        for (int side = -1; side <= 1; side += 2) {
            double heading = angle + Math.PI / 2;
            for (int i = 1; i <= POINTS_PER_SIDE; i++) {
                double distance = side * (i - 0.5) * pointSpacing;
                double coilStrength = easeBetween(woundLength - Math.abs(distance), 0, halfLength * 0.3);
                double looseBend = 5.2 / (2 * halfLength) * Math.sin(Math.PI * distance / halfLength);
                double halfBend = (looseBend + (1 / radius - looseBend) * coilStrength) * side * pointSpacing / 2;
                double slope = coilHeight / (2 * halfLength) * coilStrength
                        + 0.18 * (1 - coilStrength) * Math.cos(Math.PI * distance / halfLength * 1.5);
                heading += halfBend;
                points[POINTS_PER_SIDE + side * i] = points[POINTS_PER_SIDE + side * (i - 1)].add(Math.cos(heading) * side * pointSpacing,
                        slope * side * pointSpacing, Math.sin(heading) * side * pointSpacing);
                heading += halfBend;
            }
        }

        List<Link> links = new ArrayList<>();
        double vanishStart = isHit ? 2.35 : ARRIVE_SECONDS;
        double vanishSeconds = endSeconds - vanishStart;
        double sampleGap = 0.4 * linkSpacing / pointSpacing;
        for (int i = 0; i < linkCount; i++) {
            double distance = -halfLength + i * linkSpacing;
            double linkVanishesAt = vanishStart + vanishSeconds * 0.6 * (1 - Math.abs(distance) / halfLength);
            double linkScale = 1 - easeBetween(t, linkVanishesAt, linkVanishesAt + vanishSeconds * 0.4);
            if (!(linkScale > 0.02)) continue;
            double pointIndex = POINTS_PER_SIDE + distance / pointSpacing;
            Vec3 direction = toUnit(getPoint(points, pointIndex + sampleGap).subtract(getPoint(points, pointIndex - sampleGap)));
            boolean isLast = i == linkCount - 1;
            Vec3 facing = isLast ? direction.scale(-1) : direction;
            double tilt = i % 2 != 0 ? -TILT_ANGLE : TILT_ANGLE;
            links.add(Link.create(getPoint(points, pointIndex), toUnit(new Vec3(direction.z, 0, -direction.x)), facing, tilt * 0.7,
                    size * spread * linkScale, i == 0 || isLast));
        }
        return links;
    }

    private static Vec3 getPoint(Vec3[] points, double index) {
        int i = Math.max(0, Math.min(points.length - 2, (int) Math.floor(index)));
        return points[i].lerp(points[i + 1], index - i);
    }

    private static Vec3 toUnit(Vec3 vector) {
        double length = Math.max(1e-9, vector.length()); // Vec3's own normalize makes short ones zero
        return new Vec3(vector.x / length, vector.y / length, vector.z / length);
    }

    private static double easeBetween(double value, double from, double to) {
        return smooth((value - from) / (to - from));
    }
}
