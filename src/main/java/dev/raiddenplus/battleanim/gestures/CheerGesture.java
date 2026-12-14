package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * Scarlet and Violet's raid cheer: the game's player cheer motion (p0_00_01348_cheer01, 155 frames at 60 a second), sampled by forward
 * kinematics and fitted to Minecraft's rigid parts.
 * <ul>
 * <li>Each arm is the line from the shoulder joint to the hand (upper arm, elbow and forearm as one rigid arm), swung up forwards so
 *     it stands outside the head.</li>
 * <li>The body stays upright and square: no lean or tilt, a fifth of the game's twist (3 degrees at most), and the stance's lean and
 *     twist removed too.</li>
 * <li>The head stays level with its own nod and turn, relative to the game's first frame. The height follows half the waist's bob
 *     (12 px per 0.825 m of waist height), downwards only so the torso never parts from the legs.</li>
 * </ul>
 * Fitting to Minecraft: the hand's reach to the side is scaled by 0.55 and a raised arm's reach forward by 0.2 (a straight arm pointed
 * at the camera looks short where the game's elbow bends), and a raised arm stays at least 19 degrees out, clear of the 8 px head.
 * The other arm hangs at the side (DOWN) and the legs stay in the stance. The arms come in from the stance over the first 0.2 s and go
 * back over the last 0.3 s. KEYS has a row every 3 frames: t, right arm x y z, left arm x y z, twist, head x y, up (px), and the
 * raised arm's shoulder lift (px, so its hand ends over the head).
 */
final class CheerGesture implements Gesture {
    /** The other arm, down at the side for the whole cheer, used in place of KEYS' right arm (the game's fist at the chest). */
    static final double[] DOWN = {-2, 0, 5};
    static final double[][] KEYS = {
            {0.00, -22.91, 0.00, 28.88, 5.77, -0.00, -16.99, -0.00, 0.00, -0.00, 0.00, 0.00},
            {0.05, -23.33, 0.19, 26.61, 5.04, 0.19, -15.85, -0.19, -0.01, 0.11, 0.02, 0.00},
            {0.10, -21.87, 0.53, 21.88, 1.32, 0.53, -14.99, -0.53, -0.18, 0.28, 0.06, 0.00},
            {0.15, -22.85, 1.19, 14.89, -5.20, 1.19, -14.77, -1.19, -0.39, -0.53, 0.13, 0.00},
            {0.20, -26.92, 2.03, 6.91, -13.83, 2.03, -15.16, -2.03, -0.48, -1.64, 0.20, 0.00},
            {0.25, -35.27, 2.81, 0.91, -24.06, 2.81, -16.43, -2.81, -0.97, -2.57, 0.26, 0.00},
            {0.30, -45.29, 2.77, -4.38, -35.23, 3.10, -18.90, -3.10, -1.59, -2.34, 0.30, 0.00},
            {0.35, -53.13, 0.88, -7.76, -45.33, 0.49, -20.27, -3.06, -2.34, -1.90, 0.32, 0.00},
            {0.40, -57.60, -1.98, -8.83, -54.59, -5.25, -16.61, -2.40, -3.61, -0.50, 0.28, 0.00},
            {0.45, -59.61, -4.26, -8.78, -69.18, -13.14, -5.60, -1.29, -5.04, 1.00, 0.14, 0.00},
            {0.50, -61.90, -6.25, -7.89, -94.47, -16.45, 0.00, -0.22, -6.31, 1.99, 0.00, 0.19},
            {0.55, -63.40, -7.49, -7.21, -165.41, -0.44, 20.68, 0.44, -7.21, 2.34, 0.00, 3.00},
            {0.60, -64.27, -8.22, -6.78, -170.45, -0.84, 19.00, 0.84, -7.54, 2.52, 0.00, 3.00},
            {0.65, -64.76, -8.53, -6.53, -170.25, -0.96, 19.00, 0.96, -7.53, 2.41, 0.00, 3.00},
            {0.70, -64.82, -8.09, -6.50, -168.22, -0.51, 19.00, 0.51, -7.67, 2.49, 0.28, 3.00},
            {0.75, -63.04, -6.92, -7.38, -163.41, -0.01, 23.43, 0.01, -7.85, 2.60, 0.45, 3.00},
            {0.80, -61.01, -5.90, -8.26, -159.04, 0.22, 31.68, -0.22, -8.40, 2.61, 0.32, 2.90},
            {0.85, -60.46, -5.92, -8.47, -165.99, -0.02, 19.00, 0.02, -8.89, 2.63, 0.04, 3.00},
            {0.90, -61.44, -6.82, -8.08, -170.45, -0.54, 19.00, 0.54, -9.86, 2.73, 0.00, 3.00},
            {0.95, -62.83, -7.62, -7.47, -170.97, -0.79, 19.00, 0.79, -10.49, 2.77, 0.00, 3.00},
            {1.00, -63.95, -8.08, -6.94, -171.07, -0.82, 19.00, 0.82, -10.35, 2.88, 0.00, 3.00},
            {1.05, -64.98, -8.43, -6.42, -170.03, -0.79, 19.00, 0.79, -10.10, 2.75, 0.17, 3.00},
            {1.10, -64.47, -8.12, -6.69, -162.66, -0.66, 24.52, 0.66, -9.26, 2.70, 0.37, 3.00},
            {1.15, -62.62, -7.15, -7.57, -91.11, -17.90, 0.00, 0.40, -8.51, 2.46, 0.52, 0.01},
            {1.20, -60.69, -6.20, -8.38, -75.08, -18.96, -1.57, 0.22, -6.20, 2.39, 0.67, 0.00},
            {1.25, -59.33, -5.48, -8.88, -63.62, -16.52, -11.51, 0.03, -3.32, 2.02, 0.76, 0.00},
            {1.30, -58.45, -5.02, -9.16, -60.54, -16.05, -14.76, -0.06, -1.29, 1.88, 0.77, 0.00},
            {1.35, -57.98, -4.85, -9.31, -60.80, -16.68, -14.65, -0.05, -1.55, 1.99, 0.28, 0.00},
            {1.40, -58.52, -5.30, -9.15, -100.19, -28.00, 0.00, 0.18, -2.20, 1.37, 0.00, 0.62},
            {1.45, -60.33, -6.35, -8.52, -168.57, -0.51, 20.06, 0.51, -3.22, 0.63, 0.00, 3.00},
            {1.50, -61.20, -6.93, -8.18, -170.25, -0.74, 19.00, 0.74, -4.37, 0.25, 0.00, 3.00},
            {1.55, -61.80, -7.27, -7.93, -170.32, -0.84, 19.00, 0.84, -5.44, 0.17, 0.00, 3.00},
            {1.60, -61.92, -7.33, -7.88, -170.10, -0.85, 19.00, 0.85, -6.01, 0.15, 0.00, 3.00},
            {1.65, -61.99, -7.32, -7.85, -169.96, -0.82, 19.00, 0.82, -6.64, 0.10, 0.00, 3.00},
            {1.70, -61.90, -7.25, -7.89, -170.07, -0.78, 19.00, 0.78, -7.08, 0.08, 0.00, 3.00},
            {1.75, -61.75, -7.12, -7.95, -170.32, -0.71, 19.00, 0.71, -7.32, -0.04, 0.00, 3.00},
            {1.80, -61.70, -7.02, -7.97, -170.54, -0.63, 19.00, 0.63, -7.49, 0.07, 0.00, 3.00},
            {1.85, -62.01, -6.92, -7.84, -170.61, -0.41, 19.00, 0.41, -7.63, -0.18, 0.00, 3.00},
            {1.90, -62.33, -6.62, -7.70, -170.23, 0.02, 19.00, -0.02, -7.85, 0.07, 0.09, 3.00},
            {1.95, -62.21, -5.98, -7.75, -169.25, 0.61, 19.84, -0.61, -8.05, 0.08, 0.25, 3.00},
            {2.00, -61.53, -5.12, -8.04, -167.49, 1.21, 24.57, -1.21, -8.20, 0.02, 0.35, 3.00},
            {2.05, -60.43, -4.15, -8.48, -163.57, 1.73, 36.90, -1.73, -8.23, 0.10, 0.36, 2.95},
            {2.10, -59.46, -3.37, -8.84, -106.64, -31.81, 4.38, -2.12, -8.28, -0.03, 0.35, 0.92},
            {2.15, -58.61, -2.63, -8.88, -78.83, -28.63, -0.27, -2.36, -8.23, -0.02, 0.31, 0.00},
            {2.20, -56.62, -0.97, -8.03, -47.87, -9.78, -28.94, -2.50, -8.05, -0.10, 0.26, 0.00},
            {2.25, -53.67, 1.04, -5.27, -35.77, 2.27, -29.28, -2.56, -7.66, -0.22, 0.21, 0.00},
            {2.30, -49.73, 2.39, 0.03, -25.75, 2.39, -22.86, -2.39, -6.75, -0.31, 0.15, 0.00},
            {2.35, -44.41, 2.45, 7.40, -15.61, 1.98, -19.12, -1.98, -5.42, -0.49, 0.09, 0.00},
            {2.40, -38.15, 1.51, 15.25, -6.04, 1.42, -16.93, -1.42, -3.80, -0.49, 0.05, 0.00},
            {2.45, -31.80, 0.84, 21.57, 1.05, 0.84, -16.04, -0.84, -2.15, -0.36, 0.02, 0.00},
            {2.50, -26.57, 0.35, 26.33, 5.22, 0.35, -15.97, -0.35, -1.06, -0.18, 0.01, 0.00},
            {2.55, -23.13, 0.06, 28.58, 6.43, 0.06, -16.65, -0.06, -0.10, 0.01, 0.00, 0.00}
    };
    static final double LENGTH = 155 / 60.0, IN = 0.2, OUT = 0.3;
    /** Seconds in to the first cheer burst (the game's ej_raid_cheer bursts at frames 60, 76 and 114, with the motion starting at 30). */
    static final double RELEASE = 30 / 60.0;

    @Override
    public int kind() {
        return Gestures.CHEER;
    }

    @Override
    public String id() {
        return "cheer";
    }

    @Override
    public double release() {
        return RELEASE;
    }

    @Override
    public double length() {
        return LENGTH;
    }

    @Override
    public double holdAt() {
        return 0;
    }

    @Override
    public double itemUntil() {
        return 0;
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= LENGTH) return;
        double f = Math.min(KEYS.length - 1.0001, u / (KEYS[1][0] - KEYS[0][0]));
        int i = (int) Math.floor(f);
        double s = f - i;
        double[] k = new double[KEYS[0].length];
        for (int j = 0; j < k.length; j++) k[j] = KEYS[i][j] + (KEYS[i + 1][j] - KEYS[i][j]) * s;
        double w = smooth(u / IN) * smooth((LENGTH - u) / OUT);
        Arms.to(b.ra, w, DOWN[0], DOWN[1], DOWN[2]);
        Arms.to(b.la, w, k[4], k[5], k[6]);
        b.lean *= 1 - w;
        b.side *= 1 - w;
        b.twist += (k[7] - b.twist) * w;
        b.headX += (k[8] - b.headX) * w;
        b.headY += (k[9] - b.headY) * w;
        b.headZ *= 1 - w;
        b.upY += (k[10] - b.upY) * w;
        b.laUp += (k[11] - b.laUp) * w;
    }

}
