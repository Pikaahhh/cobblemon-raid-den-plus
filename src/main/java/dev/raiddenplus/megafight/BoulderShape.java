package dev.raiddenplus.megafight;

final class BoulderShape {
    static final double WIDTH = 1.9;
    static final double MIDDLE_HEIGHT = 0.6;
    static final double HEIGHT = 1.44;
    private static final double[][] ROTATIONS = {{0.35, 0.08}, {1.9, -0.1}, {3.3, 0.1}, {4.4, 0.06}, {5.5, -0.08}, {2.6, 0.1}};

    private BoulderShape() {}

    static int getRotationIndex(long seed) { return Math.floorMod(seed, ROTATIONS.length); }
    static double[] getRotation(long seed) { return ROTATIONS[getRotationIndex(seed)]; }
}
