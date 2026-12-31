package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveGuard extends Move {
    static final double SHIELD_AT = 15 / 60.0;
    static final double FLASH_AT = 25 / 60.0;
    static final double DISC_AT = 1.45;
    static final double OPEN = 1.9;

    static final int CYAN = 0x5CDCFF;
    static final int BLUE = 0x2E6CFF;
    static final int PALE = 0xC8F4FF;

    private static final int FACES_Y = 494 * CELL_SIZE;
    private static final int HEXES_Y = FACES_Y + 128;
    private static final int STARS_Y = FACES_Y + 192;
    private static final int RINGS_Y = FACES_Y + 256;
    private static final double[] RING_FILL = {0.76, 0.76, 0.86, 0.92};
    private static final double[] RING_SIZES = {1.0, 0.86, 0.62, 0.44};

    MoveGuard() {
        this(userShot(0, FLASH_AT, createPose(4, 2.3, 0.36, 0.5, 58), createPose(6, 2.2, 0.38, 0.5, 58)),
                userShot(FLASH_AT, DISC_AT, createPose(12, 2.15, 0.42, 0.48, 58), createPose(44, 2.05, 0.5, 0.48, 58)),
                userShot(DISC_AT, 2.7, createPose(34, 2.0, 0.5, 0.48, 56), createPose(22, 2.0, 0.46, 0.48, 56)));
    }

    MoveGuard(Shot... shots) {
        super("Max Guard", 2.7, SHIELD_AT, flinchAt(), shots, playAlways("guard", 20 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t < SHIELD_AT) return;

        double userSize = scene.getUserSize();
        double shieldSize = 0.45 * userSize;
        double sinceFlash = t - FLASH_AT;
        double[] centre = scene.getMoveStart(0.2, 0.5);
        if (t < FLASH_AT + 0.35) {
            double progress = (t - SHIELD_AT) / (FLASH_AT + 0.35 - SHIELD_AT);
            drawPlane(painter, centre, scene.getUprightAxes(shieldSize * 1.35 * (1.3 - 0.3 * easeOut(progress)) / RING_FILL[3],
                    snapAngle(progress * 3)), 128, RINGS_Y + 128, 128, toQuarters(Math.min(progress / 0.15, (1 - progress) / 0.2)));
        }

        double glintStrength = fadeInOut(t, SHIELD_AT + 0.04, FLASH_AT + 0.35, 0.04, 0.1);
        double growth = easeOut((t - SHIELD_AT - 0.04) / 0.15);
        drawPlane(painter, centre, scene.getUprightAxes(shieldSize * 0.44 * growth, 0), 128, STARS_Y, 64, glintStrength);
        painter.drawLight(centre, painter.limitGlowSize(centre, shieldSize * 0.5 * growth), PALE, 0.5 * glintStrength);
        if (sinceFlash < 0) return;
        double opacity = toQuarters(1 - smooth((t - OPEN) / 0.3));
        double glowStrength = fadeInOut(t, DISC_AT - 0.22, OPEN + 0.25, 0.22, 0.25);
        double faceOpacity = toQuarters(smooth((sinceFlash - 0.18) / 0.3)) * opacity;
        drawPlane(painter, centre, scene.getUprightAxes(shieldSize * 1.02 * Math.min(1, 0.4 + sinceFlash / 0.6), 0),
                128 * getLoopFrame(t, 5, 2), FACES_Y, 128, faceOpacity);
        painter.drawSprite(GLOW, centre, painter.limitGlowSize(centre, shieldSize * 1.5),
                argb(BLUE, 0.3 * faceOpacity * (0.5 + 0.5 * glowStrength)), true);
        if (opacity > 0) {
            for (int i = 0; i < 4; i++) {
                double appearProgress = easeOut((sinceFlash - 0.05 - i * 0.11) / 0.28);
                if (appearProgress <= 0 || i == 1 && t >= DISC_AT) continue;
                double radius = shieldSize * RING_SIZES[i] * (0.25 + 0.75 * appearProgress)
                        * (glowStrength > 0 && i == 3 ? 1.12 : 1);
                double angle = Math.floor((i % 2 == 0 ? 1 : -1) * sinceFlash * (1.6 - 0.3 * i) * 12) / 12 * (1 - 0.6 * glowStrength);
                double[][] axes = scene.getUprightAxes(radius, angle);
                int pictureSize = i < 2 ? 128 : 64;
                int pictureX = i >= 2 ? 64 * i : 0;
                int rgb = 0xA8E4FF;
                if (sinceFlash < 0.25 + 0.15 * i || glowStrength > 0.9) rgb = WHITE;
                drawPlane(painter, add(centre, mul(scene.forward, userSize * (0.015 + 0.035 * i))), axes[0], axes[1], pictureX, HEXES_Y,
                        pictureSize, pictureSize, argb(rgb, opacity));
            }
        }

        double[] front = add(centre, mul(scene.forward, userSize * 0.02));
        if (glowStrength <= 0 && t < DISC_AT && sinceFlash > 0.15) {
            drawPlane(painter, front, scene.getUprightAxes(shieldSize * 1.02 / RING_FILL[2], snapAngle(sinceFlash * 4)), 0, RINGS_Y + 128,
                    128, toQuarters((sinceFlash - 0.15) / 0.2));
        } else if (t >= DISC_AT - 0.22) {
            int frame = 3;
            if (t < OPEN + 0.12) frame = getLoopFrame(t, 8, 2);
            else if (t < OPEN + 0.42) frame = 2;
            drawPlane(painter, front, scene.getUprightAxes(shieldSize * (1 + 0.5 * smooth((t - OPEN) / 0.7)) / RING_FILL[frame],
                    snapAngle(sinceFlash * 5)), 128 * (frame % 2), RINGS_Y + 128 * (frame / 2), 128, toQuarters((2.65 - t) / 0.2));
            painter.drawSprite(GLOW, centre, painter.limitGlowSize(centre, shieldSize * 1.9), argb(CYAN, 0.28 * glowStrength), true);
        }

        drawRising(scene, painter, centre, shieldSize * 0.95, shieldSize * 0.9, 14, 0.7, t, FLASH_AT, 2.2, SPARK, 0.022 * userSize,
                new int[]{CYAN, PALE, WHITE}, 91);
        double sinceOpen = t - OPEN + 0.1;
        if (sinceOpen > 0 && sinceOpen < 0.75) {
            for (int i = 0; i < 16; i++) {
                double angle = scene.getSliceAngle(i, 1, 92, 16);
                double distance = shieldSize * (0.95 + 1.1 * easeOut(sinceOpen / 0.75) * (0.5 + 0.5 * scene.hash(93, i)));
                double[] pos = add(centre, add(mul(scene.sideways, Math.cos(angle) * distance),
                        add(up(Math.sin(angle) * distance), mul(scene.forward, userSize * 0.15 * sinceOpen))));
                painter.drawTurned(SHARD, pos, userSize * 0.035 * (0.6 + 0.6 * scene.hash(94, i)), angle,
                        argb(i % 3 == 0 ? WHITE : CYAN, toQuarters((0.75 - sinceOpen) / 0.2)), false);
            }
        }
    }

    private static double snapAngle(double angle) { return Math.floor(angle * 8 / Math.PI) * Math.PI / 8; }
}
