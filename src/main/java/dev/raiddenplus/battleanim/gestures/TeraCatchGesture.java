package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;
import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * The player's throw in the Tera raid catch, keyed on the frames of Scarlet and Violet's own scene (60 a second, starting at
 * START): the ball held out at the camera, the coil, one turn on the toes and the lunge. The arms are keyed as whole poses, so the
 * stance under them fades out at the start and back in at the end.
 */
public final class TeraCatchGesture implements Gesture {
    private static final double FPS = 60, START = 2;
    /** Seconds in: when the ball leaves the hand, and when the body is back in its stance. */
    public static final double RELEASE = (284 - START) / FPS, LENGTH = (372 - START) / FPS;

    @Override
    public int kind() {
        return Gestures.CATCH;
    }

    @Override
    public String id() {
        return "tera_catch";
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
        return RELEASE;
    }

    @Override
    public double itemUntil() {
        return 0;
    }

    /** Points an arm: up is degrees above level (-90 hangs straight down), right is degrees round from straight ahead. */
    private static void point(double[] arm, double w, double up, double right) {
        Arms.to(arm, w, -90 - up, right, 0);
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u < 0 || u >= LENGTH) return;
        double f = START + u * FPS, w = smooth((372 - f) / 30);
        // a slight breath, so the body never freezes
        double breath = Math.sin(f / 60 * 2 * Math.PI / 2.6);
        double up = curve(f, 2, -86, 24, -86, 34, -52, 46, 2, 56, -3, 122, -2, 134, 2, 147, 22, 156, 18, 227, 17, 233, 4, 239, -34, 244, -30, 251, 2, 259, 12, 267, 16,
                273, 14, 279, 18, 284, 20, 287, 14, 293, -20, 302, -58, 330, -72);
        double round = curve(f, 2, 8, 24, 6, 46, 3, 122, 6, 134, 84, 147, 152, 227, 152, 233, 104, 239, 52, 244, 62, 251, 100, 259, 146, 267, 134, 273, 100, 279, 54,
                284, 20, 287, 8, 293, -20, 302, -34, 330, -10);
        point(b.ra, w, up + 1.2 * breath, round);
        double lup = curve(f, 2, -86, 122, -85, 134, -58, 147, -10, 156, -14, 227, -13, 236, -22, 244, -18, 251, -4, 259, -18, 268, -34, 280, -44, 287, -52, 300, -62, 330, -74);
        double lround = curve(f, 2, -8, 122, -10, 134, -4, 147, -8, 227, -8, 236, -58, 244, -84, 251, -80, 259, -24, 268, -48, 280, -80, 287, -96, 300, -60, 330, -10);
        point(b.la, w, lup - 1.2 * breath, lround);
        // the body turns for the coil, then once round to the left
        b.yaw += w * curve(f, 2, 0, 128, 0, 147, 70, 227, 72, 233, 40, 239, -40, 245, -122, 251, -205, 257, -285, 263, -335, 271, -352, 287, -362, 320, -360, 372, -360);
        b.twist += (curve(f, 2, 0, 124, 0, 134, 8, 147, 14, 227, 14, 240, -6, 259, 16, 270, 20, 280, 2, 287, -16, 297, -24, 330, 0) - b.twist) * w;
        b.lean += (curve(f, 2, 0, 46, 1, 122, 1, 147, 9, 227, 10, 240, 12, 251, 5, 262, 4, 272, -2, 280, 12, 287, 20, 297, 24, 330, 2) - b.lean) * w;
        b.side += (curve(f, 2, 0, 130, 0, 147, 3, 227, 3, 245, -3, 259, 4, 287, -3, 330, 0) - b.side) * w;
        b.hipX *= 1 - w;
        b.hipZ += (curve(f, 2, 0, 130, 0, 147, 0.6, 227, 0.6, 262, 1.2, 274, 1.0, 287, -1.8, 300, -2.0, 330, 0) - b.hipZ) * w;
        b.upY += (0.12 * breath - b.upY) * w;
        // the feet: wide for the coil, up on the toes for the turn, then the lunge
        double wide = curve(f, 2, 0, 122, 0, 133, 1, 227, 1, 238, 0.45, 251, 0.2, 260, 0.55, 280, 1, 304, 1, 330, 0.2);
        b.rfX += (-0.4 - 1.2 * wide - b.rfX) * w;
        b.lfX += (0.4 + 1.2 * wide - b.lfX) * w;
        b.rfZ += (7.2 * wide + 0.3 - b.rfZ) * w;
        b.lfZ += (-7.2 * wide - 0.3 - b.lfZ) * w;
        b.air += w * curve(f, 2, 0, 232, 0, 245, 1.1, 256, 0.6, 262, 0, 372, 0);
        // the head keeps to the camera through the coil and leads the turn
        b.headY += (curve(f, 2, 0, 128, 0, 147, -56, 227, -58, 236, -34, 244, -30, 251, -50, 260, -16, 270, -8, 287, 4, 330, 0) - b.headY) * w;
        b.headX += (curve(f, 2, 0, 46, 2, 78, 2, 84, 6, 92, 2, 147, -4, 227, -5, 262, -6, 287, -14, 300, -12, 330, 0) - b.headX) * w;
        b.headZ += (curve(f, 2, 0, 147, 3, 227, 3, 251, 0, 270, -4, 300, 0) - b.headZ) * w;
    }
}
