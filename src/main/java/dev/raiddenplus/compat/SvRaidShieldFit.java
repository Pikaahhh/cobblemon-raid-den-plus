package dev.raiddenplus.compat;

import java.util.Arrays;
import java.util.stream.IntStream;

final class SvRaidShieldFit {
    private static final double SIZE_MARGIN = 1.22;
    private static final double CENTRE_DROP = 0.06;
    private static final double MIN_MARGIN = 1.03;
    private static final double MAX_RADIUS = 7.0;
    private static final double MAX_DEPTH = 0.5;
    private static final int ANGLES = 37;
    private static final double[] COS = IntStream.range(0, ANGLES).mapToDouble(i -> Math.cos(getAngle(i))).toArray();
    private static final double[] SIN = IntStream.range(0, ANGLES).mapToDouble(i -> Math.sin(getAngle(i))).toArray();

    private final double[] fullReach = new double[ANGLES];
    private final double[] coreReach = new double[ANGLES];
    private boolean hasPoints;

    record KeptClear(double distance, double low, double high) {
        double distanceFrom(double middle) {
            double outsideBy = 0;
            if (middle < low) outsideBy = low - middle;
            else if (middle > high) outsideBy = middle - high;
            return Math.hypot(distance, outsideBy);
        }
    }

    record Sphere(double middle, double radius, double nearestObstacle) {}

    SvRaidShieldFit() {
        Arrays.fill(fullReach, Double.NEGATIVE_INFINITY);
        Arrays.fill(coreReach, Double.NEGATIVE_INFINITY);
    }

    private static double getAngle(int i) { return Math.PI * (i / (double) (ANGLES - 1) - 0.5); }
    boolean isEmpty() { return !hasPoints; }

    // Only the trunk and crown have to fit. Big wings and tails are fine sticking out
    void add(double x, double y, double z, boolean isCrown, double trunkRadius) {
        double distance = Math.sqrt(x * x + z * z);
        if (!Double.isFinite(distance) || !Double.isFinite(y)) return;
        hasPoints = true;
        y = Math.max(y, -MAX_DEPTH);
        for (int i = 0; i < ANGLES; i++) {
            double pointReach = distance * COS[i] + y * SIN[i];
            fullReach[i] = Math.max(fullReach[i], pointReach);
            if (isCrown || distance <= trunkRadius) coreReach[i] = Math.max(coreReach[i], pointReach);
        }
    }

    void add(SvRaidShieldFit other) {
        hasPoints |= other.hasPoints;
        for (int i = 0; i < ANGLES; i++) {
            fullReach[i] = Math.max(fullReach[i], other.fullReach[i]);
            coreReach[i] = Math.max(coreReach[i], other.coreReach[i]);
        }
    }

    private static double getNeededRadius(double[] reach, double middle) {
        double radius = 0;
        for (int i = 0; i < ANGLES; i++) radius = Math.max(radius, reach[i] - middle * SIN[i]);
        return radius * 1.001;
    }

    private double[] getCoreReach() {
        return Double.isInfinite(coreReach[0]) ? fullReach : coreReach;
    }

    double getMinRadius(double middle) {
        return Math.max(getNeededRadius(getCoreReach(), middle), Math.min(MAX_RADIUS, getNeededRadius(fullReach, middle))) * MIN_MARGIN;
    }

    Sphere fitSphere(Iterable<KeptClear> obstacles) {
        double[] core = getCoreReach();
        double lowest = -core[0];
        double highest = core[ANGLES - 1];
        for (int step = 0; step < 60; step++) {
            double lower = lowest + (highest - lowest) / 3;
            double upper = highest - (highest - lowest) / 3;
            if (getNeededRadius(core, lower) <= getNeededRadius(core, upper)) highest = upper;
            else lowest = lower;
        }
        double tightRadius = getNeededRadius(core, (lowest + highest) / 2);
        double middle = (lowest + highest) / 2 - tightRadius * CENTRE_DROP;
        double nearestObstacle = Double.POSITIVE_INFINITY;
        for (KeptClear obstacle : obstacles) nearestObstacle = Math.min(nearestObstacle, obstacle.distanceFrom(middle));
        double radius = Math.max(tightRadius * SIZE_MARGIN, getNeededRadius(fullReach, middle) * MIN_MARGIN);
        double minRadius = tightRadius * (1 + CENTRE_DROP) * MIN_MARGIN;
        return new Sphere(middle, Math.max(minRadius, Math.min(radius, Math.min(MAX_RADIUS, nearestObstacle))), nearestObstacle);
    }
}
