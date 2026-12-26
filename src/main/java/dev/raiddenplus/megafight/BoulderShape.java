package dev.raiddenplus.megafight;

/** The shape of Rock Blast's rocks. */
final class BoulderShape {
    static final double ROCK = 1.9;
    static final double MIDDLE = 0.6;
    static final double HIGH = 1.44;
    private static final double[][] TURNED = {{0.35, 0.08}, {1.9, -0.1}, {3.3, 0.1}, {4.4, 0.06}, {5.5, -0.08}, {2.6, 0.1}};

    private BoulderShape() {
    }

    static int which(long seed) {
        return (int) Math.floorMod(seed, (long) TURNED.length);
    }

    static double[] turned(long seed) {
        return TURNED[which(seed)];
    }
}
