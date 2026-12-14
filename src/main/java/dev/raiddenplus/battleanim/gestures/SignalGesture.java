package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * Sword's "Dynamax Energy gathered around ...!" on the trainer whose turn it is to Dynamax in a Max raid (compat.MaxSignalShow). The
 * game's trainer motion for it (ba_g_change01, 167 frames at 60 a second), sampled by forward kinematics and fitted to Minecraft's
 * rigid parts:
 * <ul>
 * <li>The band arm (the right, mirrored for a band on the left wrist) is the line from the shoulder joint to the wrist in the chest's
 *     frame. Over the first 0.3 s it swings out and a little forward to about 45 degrees with the fist low and out, where the energy
 *     gathers. From 1.2 to 1.35 s it comes further forward and holds, and from 2.2 s it comes back in.</li>
 * <li>The head turns down and round to the band (about 40 degrees each way), then back up with the arm. Only HEAD of the game's turn
 *     is used so the 8 px head doesn't bury its chin in the chest.</li>
 * <li>The body stays square to the battle (the game's trainer stands side-on), with a quarter of the game's chest twist and half its
 *     waist dip. The other arm stays where the stance has it.</li>
 * </ul>
 * Blends in over IN and out over OUT. KEYS has a row every 3 frames: t, right arm x y z, left arm x y z (unused), body twist, head
 * x y, and the downward drop (px).
 */
public final class SignalGesture implements Gesture {
    static final double[][] KEYS = {
            {0.00, -15.91, 0.00, 12.81, -7.89, -0.00, -20.59, -0.00, 0.00, 0.00, 0.00},
            {0.05, -23.44, -0.37, 8.86, -7.83, -0.37, -20.48, 0.37, 5.46, 5.88, 0.01},
            {0.10, -31.99, -0.63, 12.17, -7.86, -0.63, -20.29, 0.63, 15.69, 16.37, 0.02},
            {0.15, -35.88, -0.72, 23.36, -7.86, -0.77, -20.11, 0.77, 25.06, 25.48, 0.01},
            {0.20, -30.03, -0.70, 38.02, -7.85, -0.70, -20.00, 0.70, 30.44, 29.93, 0.00},
            {0.25, -15.63, -0.60, 43.68, -7.90, -0.60, -19.94, 0.60, 34.72, 32.39, 0.00},
            {0.30, -7.42, -0.44, 44.73, -7.81, -0.44, -19.99, 0.44, 38.44, 34.77, 0.00},
            {0.35, -6.96, -0.38, 44.77, -7.82, -0.38, -20.30, 0.38, 41.65, 36.61, 0.00},
            {0.40, -8.41, -0.41, 44.90, -7.94, -0.41, -20.57, 0.41, 42.57, 37.29, 0.00},
            {0.45, -9.78, -0.41, 45.08, -8.08, -0.41, -20.76, 0.41, 42.64, 37.49, 0.00},
            {0.50, -10.14, -0.41, 45.07, -8.26, -0.41, -20.93, 0.41, 42.71, 37.70, 0.00},
            {0.55, -10.28, -0.41, 45.05, -8.46, -0.41, -21.12, 0.41, 42.65, 37.83, 0.00},
            {0.60, -10.36, -0.41, 45.04, -8.62, -0.41, -21.31, 0.41, 42.50, 37.89, 0.00},
            {0.65, -10.42, -0.41, 45.06, -8.75, -0.41, -21.48, 0.41, 42.34, 37.96, 0.00},
            {0.70, -10.32, -0.41, 45.09, -8.88, -0.41, -21.62, 0.41, 42.19, 38.02, 0.00},
            {0.75, -10.22, -0.41, 45.11, -9.19, -0.41, -21.72, 0.41, 42.03, 38.08, 0.00},
            {0.80, -10.16, -0.41, 45.13, -9.12, -0.41, -21.79, 0.41, 41.87, 38.10, 0.00},
            {0.85, -10.21, -0.40, 45.15, -9.39, -0.40, -21.80, 0.40, 41.66, 38.11, 0.00},
            {0.90, -10.15, -0.40, 45.21, -9.44, -0.40, -21.74, 0.40, 41.43, 38.11, 0.00},
            {0.95, -10.07, -0.39, 45.26, -9.52, -0.39, -21.66, 0.39, 41.33, 38.04, 0.00},
            {1.00, -10.09, -0.40, 45.31, -9.55, -0.40, -21.60, 0.40, 41.45, 37.89, 0.00},
            {1.05, -10.12, -0.41, 45.38, -9.49, -0.41, -21.55, 0.41, 41.53, 37.68, 0.00},
            {1.10, -10.05, -0.42, 45.45, -9.50, -0.42, -21.48, 0.42, 41.51, 37.37, 0.00},
            {1.15, -10.06, -0.42, 45.52, -9.47, -0.42, -21.42, 0.42, 41.49, 37.06, 0.00},
            {1.20, -11.55, -0.69, 45.12, -9.41, -0.69, -21.37, 0.69, 42.08, 37.67, 0.00},
            {1.25, -17.43, -1.75, 43.24, -9.41, -1.75, -21.30, 1.75, 44.76, 41.12, 0.04},
            {1.30, -24.47, -3.03, 40.94, -9.33, -3.03, -21.24, 3.03, 48.47, 45.25, 0.12},
            {1.35, -29.10, -3.88, 39.44, -9.23, -3.88, -21.19, 3.88, 51.24, 47.81, 0.17},
            {1.40, -29.55, -3.95, 39.44, -9.10, -3.95, -21.14, 3.95, 51.40, 47.82, 0.18},
            {1.45, -29.64, -3.95, 39.56, -8.95, -3.95, -21.10, 3.95, 51.30, 47.62, 0.18},
            {1.50, -29.70, -3.96, 39.69, -8.94, -3.96, -21.02, 3.96, 51.34, 47.51, 0.18},
            {1.55, -29.75, -3.96, 39.81, -8.87, -3.96, -20.96, 3.96, 51.58, 47.58, 0.18},
            {1.60, -29.77, -3.97, 39.85, -8.75, -3.97, -20.91, 3.97, 51.82, 47.66, 0.18},
            {1.65, -29.83, -3.97, 39.89, -8.64, -3.97, -20.86, 3.97, 52.05, 47.74, 0.18},
            {1.70, -29.90, -3.97, 39.92, -8.52, -3.97, -20.80, 3.97, 52.14, 47.81, 0.18},
            {1.75, -29.85, -3.96, 39.89, -8.39, -3.96, -20.75, 3.96, 52.07, 47.88, 0.18},
            {1.80, -29.82, -3.96, 39.86, -8.23, -3.96, -20.71, 3.96, 52.00, 47.95, 0.18},
            {1.85, -29.85, -3.95, 39.82, -8.10, -3.95, -20.67, 3.95, 51.94, 48.02, 0.18},
            {1.90, -29.86, -3.94, 39.75, -8.05, -3.94, -20.64, 3.94, 51.87, 48.09, 0.18},
            {1.95, -29.86, -3.94, 39.66, -8.00, -3.94, -20.62, 3.94, 51.80, 48.16, 0.18},
            {2.00, -29.81, -3.93, 39.59, -7.95, -3.93, -20.59, 3.93, 51.73, 48.24, 0.18},
            {2.05, -29.79, -3.93, 39.50, -7.90, -3.93, -20.56, 3.93, 51.50, 48.31, 0.18},
            {2.10, -29.79, -3.93, 39.41, -7.88, -3.93, -20.57, 3.93, 51.26, 48.38, 0.18},
            {2.15, -29.70, -3.93, 39.35, -7.89, -3.93, -20.58, 3.93, 50.97, 48.44, 0.18},
            {2.20, -29.57, -3.88, 38.58, -8.10, -3.88, -20.68, 3.88, 47.12, 47.28, 0.18},
            {2.25, -28.43, -3.73, 35.75, -8.65, -3.73, -20.89, 3.73, 36.57, 42.05, 0.18},
            {2.30, -26.74, -3.49, 31.87, -9.15, -3.49, -21.11, 3.49, 26.70, 33.35, 0.18},
            {2.35, -24.22, -3.37, 28.02, -9.63, -3.37, -21.32, 3.37, 20.98, 26.01, 0.17},
            {2.40, -20.89, -3.15, 24.61, -9.15, -3.15, -21.07, 3.15, 15.94, 20.27, 0.14},
            {2.45, -17.19, -2.90, 21.78, -8.66, -2.90, -20.82, 2.90, 10.58, 15.52, 0.11},
            {2.50, -13.90, -2.65, 19.70, -8.10, -2.65, -20.60, 2.65, 5.50, 11.79, 0.08},
            {2.55, -11.80, -2.40, 18.59, -7.63, -2.40, -20.45, 2.40, 1.82, 9.23, 0.06},
            {2.60, -10.71, -2.23, 18.24, -7.57, -2.23, -20.38, 2.23, 0.12, 8.09, 0.06},
            {2.65, -10.04, -2.21, 18.50, -7.66, -2.21, -20.44, 2.21, -0.41, 8.12, 0.06},
            {2.70, -9.60, -2.27, 18.97, -7.78, -2.27, -20.52, 2.27, -0.33, 8.69, 0.06},
            {2.75, -9.51, -2.33, 19.30, -7.86, -2.33, -20.57, 2.33, -0.12, 9.22, 0.06}
    };
    /** Length of the game's motion and the blend in and out, in seconds. */
    public static final double LENGTH = 167 / 60.0, IN = 0.12, OUT = 0.4;
    /** The part of the game's head turn kept. */
    static final double HEAD = 0.8;

    @Override
    public int kind() {
        return Gestures.SIGNAL;
    }

    @Override
    public String id() {
        return "signal";
    }

    /** No release of its own, since MaxSignalShow times the energy. Set past the end so the band's sparks (BattleBall.wornSparks, shown
     *  between holdAt and release) never show. */
    @Override
    public double release() {
        return LENGTH + 5;
    }

    @Override
    public double length() {
        return LENGTH;
    }

    @Override
    public double holdAt() {
        return LENGTH + 5;
    }

    /** The band's wrist is tracked throughout (BattleAnims.handAt), since MaxSignalShow gathers the energy there. */
    @Override
    public double itemUntil() {
        return LENGTH;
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
        Arms.to(b.ra, w, k[1], k[2], k[3]);
        b.lean *= 1 - w;
        b.side *= 1 - w;
        b.twist += (k[7] - b.twist) * w;
        b.headX += (k[8] * HEAD - b.headX) * w;
        b.headY += (k[9] * HEAD - b.headY) * w;
        b.headZ *= 1 - w;
        b.upY += k[10] * w;
    }

}
