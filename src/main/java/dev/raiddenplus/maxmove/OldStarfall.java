package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldStarfall extends MoveStarfall {
    private static final int MIST = 0xFFB0E8;
    private static final int LIME = 0xC8FF6A;
    private static final int STAR_COLOUR = 0xE4F43C;

    OldStarfall() {
        super(userShot(0, SKY, createPose(-6, 1.3, 0.1, 0.75, 60), createPose(-4, 1.2, 0.1, 0.8, 60)),
                targetShot(SKY, 1.45, createPose(25, 2.4, 0.2, 3.4, 70), createPose(22, 2.3, 0.2, 2.6, 70)),
                targetShot(1.45, COLUMN, createPose(25, 4.0, 0.5, 0.9, 62), createPose(20, 3.7, 0.45, 1.1, 62)),
                targetShot(COLUMN, SHOCKWAVE, createPose(14, 2.6, 0.2, 1.5, 66), createPose(10, 2.9, 0.25, 2.4, 66)),
                targetShot(SHOCKWAVE, 5.9, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override void drawUser(Scene scene, Painter painter, double t) {}

    private static void drawOutlines(Painter painter, double[] pos, double radius, double opacity) {
        for (int j = 1; j <= 4; j++) {
            painter.drawTurned(STAR, add(pos, up(radius * 1.1 * j)), radius * (0.75 - 0.1 * j), 0,
                    white(0.5 * opacity * (1 - 0.2 * j)), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double skyHeight = targetSize * 6;
        double auraOpacity = fadeInOut(t, AURA, SHOCKWAVE, 0.2, 0.3);
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        for (int i = 0; i < 6; i++) {
            double sinceGlint = t - (GLINTS + 0.04 * i);
            double glintStrength = 1 - Math.abs(sinceGlint / 0.5 - 0.3) / 0.7;
            if (sinceGlint >= 0 && sinceGlint <= 0.5) {
                painter.drawTurned(FLASH, body.pointAround(scene.randomAngle(1311, i), targetSize * 1.6 * scene.hash(1312, i),
                        body.y() + skyHeight * (0.8 + 0.2 * scene.hash(1313, i))), targetSize * 0.45 * glintStrength, 0.785,
                        argb(LIME, glintStrength), true);
            }
        }

        for (int i = 0; i < 9; i++) drawStar(scene, painter, body, t, targetSize, i);
        if (auraOpacity > 0) {
            drawRising(scene, painter, groundPos, targetSize * 1.4, targetSize * 4, 18, 0.9, t, AURA, SHOCKWAVE, SHARD, targetSize * 0.06,
                    new int[]{STAR_COLOUR, YELLOW}, 1331);
            drawRising(scene, painter, groundPos, targetSize * 1.4, targetSize * 4, 10, 0.9, t, AURA, SHOCKWAVE, STAR, targetSize * 0.05,
                    new int[]{STAR_COLOUR}, 1336);
            painter.drawFlat(SWIRL, groundPos, targetSize * 1.6 * easeOut((t - BASE) / 0.4), -t * 3, argb(PINK, 0.6 * auraOpacity), true);
        }

        if (t >= COLUMN && t < SHOCKWAVE + 0.3) drawColumn(scene, painter, body, t, targetSize, groundPos);
        drawOldShock(scene, painter, sinceShock, PINK, WHITE, 3.6);
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double opacity = 1 - smooth((sinceShock - 0.8) / 0.5);
        if (!scene.isHit || sinceShock < 0 || opacity <= 0) return;
        for (int i = 0; i < 22; i++) {
            double angle = scene.randomAngle(1351, i);
            painter.drawTurned(PUFF, body.pointAround(angle, shockRadius * (0.2 + 0.8 * scene.hash(1352, i)), body.y() + targetSize * 0.3),
                    targetSize * 0.5, angle, argb(MIST, 0.45 * toQuarters(opacity)), true);
        }

        for (int i = 0; i < 30; i++) {
            painter.drawSprite(SPARK, body.pointAround(2 * Math.PI * i / 30 + sinceShock, shockRadius, body.y() + targetSize * 0.15),
                    targetSize * 0.08, argb(i % 2 == 0 ? WHITE : CYAN, opacity), true);
        }
    }

    private static void drawStar(Scene scene, Painter painter, Body body, double t, double targetSize, int i) {
        double fallTime = STARS + 0.06 * i + (i >= 5 ? 27 / 60.0 : 0);
        double sinceLanding = t - (fallTime + 0.4);
        double angle = scene.getSliceAngle(i, 0.3, 1321, 9);
        double radius = targetSize * (0.4 + 0.25 * scene.hash(1323, i));
        double opacity = 1 - smooth((sinceLanding - 1.4) / 0.8);
        double skyHeight = targetSize * 6;
        double[] landingPos = body.pointAround(angle, targetSize * (0.3 + 1.5 * scene.hash(1322, i)), body.y());
        if (t >= fallTime && sinceLanding < 0) {
            double fallProgress = (t - fallTime) / 0.4;
            double[] pos = {landingPos[0], landingPos[1] + skyHeight * (1 - fallProgress * fallProgress) + radius, landingPos[2]};
            painter.drawTurned(STAR, pos, radius, t * 6 + i, argb(STAR_COLOUR, 1), false);
            painter.drawSprite(GLOW, pos, radius * 1.8, argb(LIME, 0.35), true);
            drawOutlines(painter, pos, radius, 1);
        }

        if (sinceLanding < 0 || sinceLanding >= 2.2) return;
        if (sinceLanding < 0.5) drawOutlines(painter, add(landingPos, up(radius)), radius, toQuarters(1 - sinceLanding / 0.5));
        int rgb = i % 2 == 0 ? WHITE : MIST;
        double fadeIn = sinceLanding < 0.1 ? sinceLanding / 0.1 : 1;
        painter.drawPillar(STREAK, landingPos, radius * 0.6, skyHeight * 1.2, argb(rgb, 0.55 * opacity * fadeIn), true);
        painter.phase = scene.hash(1326, i);
        painter.drawFlat(BLOBS, add(landingPos, up(0.06)), radius * 1.6 * easeOut(sinceLanding / 0.3), angle,
                argb(STAR_COLOUR, 0.85 * opacity), true);
        if (sinceLanding < 0.4) {
            drawBurst(scene, painter, add(landingPos, up(radius)), targetSize * 1.6, targetSize * 2, 6, sinceLanding, 0.6, STAR,
                    targetSize * 0.05, new int[]{STAR_COLOUR, WHITE}, true, 1324 + i);
        }
    }

    private static void drawColumn(Scene scene, Painter painter, Body body, double t, double targetSize, double[] groundPos) {
        double sinceColumn = t - COLUMN;
        double growth = easeOut(sinceColumn / 0.25);
        double opacity = 1 - smooth((t - SHOCKWAVE + 0.05) / 0.3);
        double height = targetSize * 8.4;
        painter.drawPillar(BEAM, groundPos, targetSize * 0.6 * growth, height, white(0.7 * opacity), true);
        painter.drawPillar(STREAK, groundPos, targetSize * growth, height, argb(0xFFC8C0, 0.45 * opacity), true);
        for (int k = 0; k < 3; k++) {
            double ringProgress = (sinceColumn - 0.1 * k) / 0.8;
            if (ringProgress >= 0) {
                painter.drawFlat(RING, body.feet(targetSize * (0.2 + 0.5 * k)), targetSize * (1.2 + 1.6 * easeOut(ringProgress)), k,
                        argb(RAINBOW[k * 2], 0.7 * toQuarters(1 - ringProgress)), true);
            }
        }

        for (int i = 0; i < 100; i++) {
            int k = i / 20;
            int j = i % 20;
            double angle = t * 2.5 + k * 2 * Math.PI / 5 + j * 0.3;
            double radius = targetSize * (1.0 + 0.08 * k);
            painter.drawRibbon(SOLID, body.pointAround(angle, radius, body.y() + targetSize * 0.25 * j),
                    body.pointAround(angle + 0.36, radius, body.y() + targetSize * 0.25 * (j + 1.2)), targetSize * 0.045,
                    argb(RAINBOW[k], 0.55 * opacity * growth), true);
        }
        drawBurst(scene, painter, body.atHeight(0.6), targetSize * 3, -targetSize * 0.5, 14, sinceColumn, 1.6, STAR, targetSize * 0.16,
                new int[]{STAR_COLOUR, WHITE, 0xB48CFF}, true, 1341);
    }
}
