package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawCrackle;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldWyrmwind extends MoveWyrmwind {
    private static final int DEEP_PURPLE = 0x5A1060;

    OldWyrmwind() {
        super(userShot(0, LET_GO + 0.35, createPose(4, 1.5, 0.35, 0.55, 60), createPose(2, 1.3, 0.38, 0.55, 60)),
                targetShot(LET_GO + 0.35, STORM + 0.4, createPose(25, 4.0, 0.35, 0.8, 60), createPose(22, 3.7, 0.35, 0.9, 60)),
                targetShot(STORM + 0.4, SHOCKWAVE, createPose(40, 2.9, 0.15, 1.1, 64), createPose(50, 3.1, 0.2, 1.2, 64)),
                targetShot(SHOCKWAVE, 6.1, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double auraOpacity = fadeInOut(t, CRACKLE, LET_GO + 0.6, 0.15, 0.3);
        double bandsOpacity = fadeInOut(t, AURA, LET_GO + 0.5, 0.15, 0.2);
        Body user = scene.user;
        drawCrackle(scene, painter, user, t, 3, userSize * 0.03, 0.8 * auraOpacity, 1401, WHITE, MAGENTA);
        drawOldGlow(painter, scene.getMoveStart(0.05, 0.3), Math.min(userSize, Math.max(user.height(), user.width())) * 0.3, MAGENTA,
                0.18 * auraOpacity);
        if (bandsOpacity <= 0) return;
        drawRising(scene, painter, user.feet(), user.width() * 0.45, user.height() * 0.9, 12, 0.6, t, AURA, LET_GO, PUFF, 0.08 * userSize,
                new int[]{0xE6D2FF, WHITE}, 1402);
        for (int i = 0; i < 9; i++) {
            double radius = user.width() * 0.6 + userSize * (0.35 + 0.15 * (i % 3));
            double[] middle = lerp(user.feet(user.height() * (0.15 + 0.09 * i)), scene.getTarget().atHeight(0.5),
                    smooth((t - LET_GO) / 0.5));
            int colour;
            if (i % 3 == 2) colour = argb(DEEP_PURPLE, 0.8 * bandsOpacity);
            else colour = argb(i % 3 == 0 ? MAGENTA : VIOLET, 0.75 * bandsOpacity);
            for (int k = 0; k < 3; k++) {
                double angle = t * (5 + i % 3) + i * 1.7 + k * 0.5;
                painter.drawRibbon(WIND, pointAround(middle, angle, radius, middle[1] + 0.05 * k * userSize),
                        pointAround(middle, angle + 0.5, radius, middle[1] + 0.05 * (k + 1) * userSize), userSize * 0.08, colour,
                        i % 3 != 2);
            }
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double whirlOpacity = fadeInOut(t, WHIRL, STORM + 0.2, 0.1, 0.2);
        double wingsOpacity = fadeInOut(t, WINGS, STORM + 0.5, 0.1, 0.35);
        double sinceShock = t - SHOCKWAVE;
        double stormOpacity = fadeInOut(t, STORM, SHOCKWAVE, 0.25, 0.3);
        double[] groundPos = body.feet(0.05);
        for (int i = 0; i < 14 && whirlOpacity > 0; i++) {
            double angle = t * 4 + i * 0.5;
            double radius = targetSize * (2.0 - 0.08 * i);
            boolean isDeep = i % 3 == 2;
            double streakWidth = isDeep ? 0.06 : 0.05;
            int argb = isDeep ? argb(DEEP_PURPLE, 0.85 * whirlOpacity) : argb(MAGENTA, 0.8 * whirlOpacity);
            painter.drawRibbon(STREAK, body.pointAround(angle, radius, body.y() + targetSize * 0.1 * i),
                    body.pointAround(angle + 0.5, radius, body.y() + targetSize * 0.1 * (i + 1)), targetSize * streakWidth, argb, !isDeep);
        }

        drawRising(scene, painter, groundPos, targetSize * 1.2, targetSize * 0.3, 14, 0.5, t, WHIRL, WINGS, SPARK, targetSize * 0.04,
                new int[]{ICEBLUE, 0x5CF0FF}, 1403);
        if (wingsOpacity > 0) {
            double rise = easeOut((t - WINGS) / 0.35);
            for (int k = 0; k < 2; k++) {
                double sideSign = k == 0 ? 1 : -1;
                double[] outward = mul(scene.sideways, sideSign * targetSize * rise);
                double[] upward = up(targetSize * 2.6 * rise);
                painter.drawPlane(WING, add(add(groundPos, mul(scene.sideways, sideSign * targetSize * 0.5)),
                        mul(add(outward, upward), 0.5)), mul(outward, 0.5), mul(upward, -0.5), argb(MAGENTA, 0.8 * wingsOpacity), true);
            }
            drawBurst(scene, painter, body.atHeight(0.1), targetSize * 2.2, -targetSize * 0.3, 14, t - WINGS, 1.0, PUFF, targetSize * 0.35,
                    new int[]{0x5A4A5A, 0x3A2A3A}, false, 1411);
        }

        if (stormOpacity > 0) drawStorm(scene, painter, body, t, targetSize, stormOpacity);
        if (t >= BURST) painter.drawLightOn(body, 0.4, targetSize * 1.2, 0xFFB0F0, getFlashStrength(t - BURST, 0.06, 0.3));
        drawBurst(scene, painter, body.atHeight(0.4), targetSize * 3.4, targetSize * 2, 22, t - BURST, 1.2, SHARD, targetSize * 0.1,
                new int[]{BLACK, MAGENTA}, false, 1431);
        if (scene.isHit) painter.drawLightOn(body, 0.3, targetSize * 1.4, YELLOW, fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 0.4, 0.04, 0.3));
        drawOldShock(scene, painter, sinceShock, VIOLET, BLUE, 3.6);
        if (!scene.isHit || sinceShock < 0) return;
        painter.drawFlat(DISC, groundPos, targetSize * (0.8 + 3.0 * easeOut(sinceShock / 0.9)) * 1.05, 0,
                argb(BLACK, 0.5 * toQuarters(1 - smooth((sinceShock - 0.8) / 0.5))), false);
        drawSparks(scene, painter, body, targetSize, sinceShock);
    }

    private static void drawStorm(Scene scene, Painter painter, Body body, double t, double targetSize, double opacity) {
        for (int i = 0; i < 7; i++) {
            double height = targetSize * (0.15 + 0.4 * i);
            double radius = targetSize * (1.0 + 0.18 * i);
            double turn = -t * (4 + i * 0.5);
            painter.drawFlat(SWIRL, body.feet(height), radius, turn, argb(DEEP_PURPLE, 0.75 * opacity), false);
            painter.drawFlat(SWIRL, body.feet(height, targetSize * 0.1), radius * 1.05, turn + 1,
                    argb(i % 2 == 0 ? MAGENTA : 0xD02878, 0.55 * opacity), true);
        }

        drawCrackle(scene, painter, new Body(body.x(), body.y(), body.z(), targetSize * 2.6, targetSize * 2.0), t, 4, targetSize * 0.05,
                0.9 * opacity, 1424, WHITE, MAGENTA);
        for (int i = 0; i < 12; i++) {
            painter.drawPillar(SPIKE, body.pointAround(scene.getSliceAngle(i, 1, 1425, 12), targetSize * (1.0 + 0.4 * scene.hash(1426, i)),
                    body.y()), targetSize * 0.07, targetSize * (0.2 + 0.25 * scene.hash(1427, i)) * opacity, argb(0x1C2C6C, 0.9), false);
        }

        for (int i = 0; i < 4; i++) {
            painter.drawSprite(GLOW, add(body.feet(targetSize * (0.6 + 0.5 * i)),
                    mul(mul(getDirection(t * 3 + i * Math.PI / 2, 0), targetSize), 0.9)), targetSize * 0.5,
                    argb(0xFF4A2A, 0.7 * (0.5 + 0.5 * Math.sin(t * 9 + i * 2)) * opacity), true);
        }
        for (int i = 0; i < 18; i++) {
            double angle = -t * 5 + i * 2 * Math.PI / 18;
            painter.drawTurned(SHARD, body.pointAround(angle, targetSize * (1.2 + 0.4 * scene.hash(1421, i)),
                    body.y() + targetSize * 2.6 * scene.hash(1422, i)), targetSize * 0.08, angle * 2, argb(BLACK, opacity), false);
        }
    }
}
