package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class OldGuard extends MoveGuard {
    OldGuard() {
        super(userShot(0, FLASH_AT, createPose(4, 2.3, 0.36, 0.5, 58), createPose(6, 2.2, 0.38, 0.5, 58)),
                userShot(FLASH_AT, DISC_AT, createPose(14, 2.2, 0.4, 0.48, 58), createPose(55, 2.05, 0.45, 0.48, 58)),
                userShot(DISC_AT, 2.7, createPose(42, 2.1, 0.45, 0.48, 56), createPose(30, 2.0, 0.44, 0.48, 56)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double shieldSize = 0.45 * userSize;
        double sinceFlash = t - FLASH_AT;
        double glintStrength = fadeInOut(t, SHIELD_AT, FLASH_AT + 0.25, 0.12, 0.2);
        double[] centre = scene.getMoveStart(0.2, 0.5);
        painter.drawTurned(FLASH, centre, userSize * (0.1 + 0.12 * glintStrength), t * 2, white(glintStrength), true);
        painter.drawPlane(RING, centre, scene.getUprightAxes(shieldSize * 0.35, 0), argb(PALE, 0.7 * glintStrength), true);
        if (sinceFlash < 0) return;
        double hexOpacity = 1 - smooth((t - DISC_AT + 0.15) / 0.4);
        if (hexOpacity > 0) {
            for (int i = 0; i < 3; i++) {
                double hexGrowth = smooth((sinceFlash - i * 0.12) / 0.2);
                if (hexGrowth <= 0) continue;
                double hexAngle = Math.floor(((i % 2 == 0 ? 1 : -1) * sinceFlash * (0.8 + 0.3 * i) + i * 0.5) * 12) / 12;
                painter.drawPlane(HEX, centre, scene.getUprightAxes(shieldSize * (0.35 + 0.3 * i) * hexGrowth, hexAngle),
                        argb(i == 0 || sinceFlash < 0.6 ? PALE : CYAN, 0.6 * toQuarters(hexOpacity)), true);
            }
        }

        double openProgress = smooth((t - OPEN) / 0.7);
        double ringRadius = shieldSize * (1 + 0.45 * openProgress);
        double glowStrength = fadeInOut(t, DISC_AT - 0.2, 2.5, 0.25, 0.5);
        painter.drawPlane(SHIELD, centre, scene.getUprightAxes(shieldSize, Math.floor(sinceFlash * 0.4 * 12) / 12),
                white(0.95 * fadeInOut(t, FLASH_AT + 0.25, 2.55, 0.55, 0.5) * (1 - openProgress * 0.6)), false);
        painter.drawPlane(GLOW, centre, scene.getUprightAxes(shieldSize * 1.25, 0), argb(BLUE, 0.15 * glowStrength), true);
        painter.drawLight(centre, shieldSize * 0.3, PALE, 0.55 * glowStrength);
        double rimOpacity = fadeInOut(t, FLASH_AT + 0.2, 2.7, 0.3, 0.5);
        double ringAngle = sinceFlash * 0.6;
        painter.drawPlane(RING, centre, scene.getUprightAxes(ringRadius * 1.02, ringAngle),
                argb(CYAN, (0.4 + 0.3 * glowStrength) * rimOpacity), true);
        painter.drawPlane(RING, centre, scene.getUprightAxes(ringRadius * 0.95, -ringAngle),
                argb(CYAN, 0.5 * glowStrength * rimOpacity), true);
        if (t >= OPEN) {
            painter.drawPlane(SHOCK, centre, scene.getUprightAxes(ringRadius * 1.1, 0),
                    argb(BLUE, 0.45 * rimOpacity * (1 - openProgress)), true);
        }
        drawRising(scene, painter, centre, shieldSize * 0.9, shieldSize * 0.8, 16, 0.7, t, FLASH_AT, 2.3, SPARK, 0.02 * userSize,
                new int[]{CYAN, PALE, WHITE}, 91);
    }
}
