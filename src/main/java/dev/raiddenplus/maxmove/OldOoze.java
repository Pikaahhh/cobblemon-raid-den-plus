package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldOoze extends MoveOoze {
    private static final int PURPLE = 0x8A52F0;
    private static final int MAGENTA = 0xFF5AD8;
    private static final int LILAC = 0xD8B8FF;
    private static final int CRYSTAL = 0xDCD0FF;
    private static final int BLUSH = 0xFFB8F0;
    private static final int[] SPILL_COLOURS = {MAGENTA, LILAC, BLUSH};

    OldOoze() {
        super(userShot(0, 0.95, createPose(-10, 1.55, 0.3, 0.5, 58), createPose(-6, 1.35, 0.32, 0.55, 56)),
                userShot(0.95, POOL1, createPose(-42, 1.3, 0.1, 0.2, 62), createPose(-50, 1.4, 0.12, 0.22, 62)),
                targetShot(POOL1, SPIRE, createPose(25, 4.0, 0.3, 0.5, 60), createPose(22, 3.7, 0.3, 0.6, 60)),
                targetShot(SPIRE, SHOCKWAVE, createPose(15, 3.3, 0.35, 1.5, 62), createPose(10, 3.7, 0.4, 1.7, 62)),
                targetShot(SHOCKWAVE, 5.9, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double poolOpacity = fadeInOut(t, POOL, SPIRE + 0.5, 0.1, 0.5);
        double growth = easeOut((t - POOL) / 0.8);
        Body user = scene.user;
        drawRising(scene, painter, user.feet(), user.width() * 0.7, user.height() * 1.1, 26, 0.9, t, BUBBLES, POOL1, BUBBLE, 0.04 * userSize,
                new int[]{PURPLE, LILAC}, 501);
        if (poolOpacity <= 0) return;
        drawSludge(painter, user.feet(0.05), (user.width() * 0.8 + userSize * 0.75) * growth, 0, poolOpacity);
        for (int i = 0; i < 10; i++) {
            double angle = scene.randomAngle(511, i);
            painter.phase = scene.hash(513, i);
            painter.drawFlat(BLOBS, user.pointAround(angle, (user.width() * 0.6 + userSize * 0.7 * scene.hash(512, i)) * growth,
                    user.y() + 0.07), userSize * 0.15, angle, argb(i % 2 == 0 ? PURPLE : LILAC, 0.85 * poolOpacity), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double opacity = 1 - smooth((t - SHOCKWAVE + 0.1) / 0.4);
        double sinceSpire = t - SPIRE;
        double sinceShock = t - SHOCKWAVE;
        double steppedOpacity = toQuarters(opacity);
        double[] groundPos = body.feet(0.05);
        if (opacity > 0) {
            for (int k = 0; k < 5; k++) {
                double sinceOpening = t - (POOL1 + 0.17 * (k % 3));
                double sincePillar = t - (k % 2 == 0 ? PILLAR1 : PILLAR2);
                double angle = scene.getSliceAngle(k, 0.3, 521, 5);
                if (sinceOpening < 0) continue;
                double[] poolPos = body.pointAround(angle, targetSize * (1.5 + 0.6 * scene.hash(522, k)), body.y() + 0.06);
                painter.phase = scene.hash(524, k);
                drawSludge(painter, poolPos, targetSize * 0.45 * easeOut(sinceOpening / 0.3), angle, opacity);
                painter.drawFlat(BLOBS, poolPos, targetSize * 0.5 * easeOut(sinceOpening / 0.3), angle, argb(LILAC, 0.7 * opacity), true);
                double height = targetSize * (1.6 + 0.8 * scene.hash(523, k)) * easeOut(sincePillar / 0.25);
                painter.drawPillar(POISON, poolPos, targetSize * 0.38, height, argb(CRYSTAL, 0.85 * steppedOpacity), false);
                painter.drawPillar(POISON, poolPos, targetSize * 0.41, height, argb(PURPLE, 0.35 * steppedOpacity), true);
            }
        }

        painter.drawLightOn(body, 0.1, targetSize * (0.4 + 0.4 * smooth((t - SPIRE + 0.45) / 0.45)), BLUSH,
                fadeInOut(t, SPIRE - 0.45, SPIRE + 0.1, 0.3, 0.1));
        double crownOpacity = fadeInOut(t, SPIRE - 0.2, SPIRE + 0.2, 0.05, 0.15);
        for (int i = 0; i < 7 && crownOpacity > 0; i++) {
            painter.phase = scene.hash(536, i);
            painter.drawPillar(WAVE, body.pointAround(scene.getSliceAngle(i, 0.3, 535, 7), targetSize * 0.35, body.y()), targetSize * 0.3,
                    targetSize * 0.8 * easeOut((t - SPIRE + 0.2) / 0.15), white(0.8 * crownOpacity), true);
        }

        if (sinceSpire >= 0) {
            double growth = easeOut(sinceSpire / 0.35);
            painter.drawPillar(POISON, groundPos, targetSize * 1.2, targetSize * 3.8 * growth, argb(CRYSTAL, 0.85 * steppedOpacity), false);
            painter.drawPillar(POISON, groundPos, targetSize * 1.3, targetSize * 3.9 * growth, argb(PURPLE, 0.4 * steppedOpacity), true);
            painter.drawPillar(STREAK, groundPos, targetSize * 0.4, targetSize * 4.4 * growth, white(0.5 * steppedOpacity), true);
            if (opacity > 0) {
                for (int i = 0; i < 10; i++) {
                    painter.phase = scene.hash(533, i);
                    painter.drawPillar(WAVE, body.pointAround(2 * Math.PI * i / 10 + 0.2, targetSize * 1.1, body.y()), targetSize * 0.4,
                            targetSize * (0.7 + 0.4 * scene.hash(531, i)) * growth,
                            argb(i % 2 == 0 ? MAGENTA : LILAC, 0.55 * steppedOpacity), true);
                }
            }
            if (opacity > 0) {
                drawRising(scene, painter, groundPos, targetSize * 1.2, targetSize * 3, 30, 0.8, t, SPIRE, SHOCKWAVE, BUBBLE,
                        targetSize * 0.07, SPILL_COLOURS, 532);
            }
            painter.drawLightOn(body, 0.4, targetSize * 1.1, LILAC, getFlashStrength(sinceSpire, 0.06, 0.3));
            drawBurst(scene, painter, body.atHeight(0.5), targetSize * 3.6, targetSize * 4, 30, t - BURST, 1.3, BLOBS, targetSize * 0.16,
                    SPILL_COLOURS, true, 541);
            for (int i = 0; i < 5; i++) {
                double progress = (t - BURST - 0.06 * i) / 0.8;
                if (progress >= 0 && progress < 1) {
                    painter.drawSprite(painter.getOneShotCell(GOO, progress),
                            body.pointAround(scene.getSliceAngle(i, 0.4, 561, 5), targetSize * (0.6 + 0.8 * progress),
                            body.y() + targetSize * (1.4 + 1.6 * scene.hash(562, i)) - targetSize * 1.2 * progress * progress),
                            targetSize * (0.38 + 0.16 * scene.hash(563, i)), argb(i % 2 == 0 ? MAGENTA : LILAC, 0.9), true);
                }
            }
        }

        drawOldShock(scene, painter, sinceShock, PURPLE, MAGENTA, 3.6);
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double blobOpacity = toQuarters(1 - smooth((sinceShock - 0.7) / 0.5));
        if (scene.isHit && sinceShock >= 0 && blobOpacity > 0) {
            for (int i = 0; i < 20; i++) {
                double angle = scene.randomAngle(551, i);
                painter.phase = scene.hash(553, i);
                painter.drawFlat(BLOBS, body.pointAround(angle, shockRadius * (0.3 + 0.7 * scene.hash(552, i)), body.y() + 0.06),
                        targetSize * 0.3, angle, argb(i % 2 == 0 ? MAGENTA : LILAC, 0.7 * blobOpacity), true);
            }
        }
    }

    private static void drawSludge(Painter painter, double[] pos, double halfSize, double turn, double opacity) {
        painter.drawFlat(SLUDGE, pos, halfSize, turn, argb(0x34187A, 0.8 * opacity), false);
        painter.drawFlat(SLUDGE, add(pos, up(0.005)), halfSize, turn, argb(PURPLE, 0.35 * toQuarters(opacity)), true);
    }
}
