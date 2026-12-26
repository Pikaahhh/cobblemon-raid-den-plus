package dev.raiddenplus.battleanim.gestures;

/** Arm angles set as whole values, blended with where the stance has the arm. */
final class Arms {
    private Arms() {
    }

    static void to(double[] arm, double w, double x, double y, double z) {
        arm[0] += (x - arm[0]) * w;
        arm[1] += (y - arm[1]) * w;
        arm[2] += (z - arm[2]) * w;
    }
}
