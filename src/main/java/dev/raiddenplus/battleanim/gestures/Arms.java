package dev.raiddenplus.battleanim.gestures;

/** Arm angles set as whole values: moves the arm w of the way from where the stance has it to x, y, z (degrees). */
final class Arms {
    private Arms() {
    }

    static void to(double[] arm, double w, double x, double y, double z) {
        arm[0] += (x - arm[0]) * w;
        arm[1] += (y - arm[1]) * w;
        arm[2] += (z - arm[2]) * w;
    }
}
