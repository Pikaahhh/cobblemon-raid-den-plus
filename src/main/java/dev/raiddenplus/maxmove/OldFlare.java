package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldFlare extends MoveFlare {
    private static final int FIRE = 0xFF7A1E;
    private static final int DEEP_RED = 0xD8361A;
    private static final int[] EMBER_COLOURS = {GOLD, 0xFFA030, FIRE};
    private static final double[] EMBER_STEPS = {0, 0.5, 0.8};

    OldFlare() {
        super(userShot(0, SHOT, createPose(-38, 0.95, 0.1, 0.42, 58), createPose(-28, 0.82, 0.14, 0.48, 56)),
                userShot(SHOT, DROP, createPose(-62, 1.15, 0.25, 0.6, 60), createPose(-74, 1.35, 0.3, 0.75, 62)),
                targetShot(DROP, HIT, createPose(30, 4.4, 2.4, 2.3, 58), createPose(26, 4.0, 2.0, 0.9, 56)),
                targetShot(HIT, SHOCKWAVE, createPose(8, 3.4, 0.45, 1.3, 58), createPose(4, 3.9, 0.55, 1.6, 60)),
                targetShot(SHOCKWAVE, 6.3, createPose(-95, 2.4, 4.3, 0, 64), createPose(-100, 2.8, 4.7, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double[] startPos = scene.getMoveStart(0.12);
        drawRising(scene, painter, add(startPos, up(-0.3 * userSize)), 0.3 * userSize, 0.7 * userSize, 26, 0.6, t, 0, SHOT + 0.1, SPARK,
                0.035 * userSize, EMBERS, 11);
        drawOldGlow(painter, startPos, userSize * (0.06 + 0.1 * smooth((t - 0.15) / 0.6)), GOLD,
                fadeInOut(t, 0.15, SHOT + 0.15, 0.4, 0.12) * 0.85);
        double flashStrength = fadeInOut(t, SHOT - 0.3, SHOT + 0.1, 0.05, 0.1);
        painter.drawTurned(FLASH, startPos, painter.limitGlowSize(startPos, userSize * 0.3), t * 2,
                argb(PALE, flashStrength * painter.getNearFade(startPos)), true);
        if (t >= SHOT && t < DROP) {
            for (int i = 7; i >= 0; i--) {
                double progress = (t - SHOT - i * 0.045) / (DROP - SHOT);
                double radius = userSize * (0.22 + 0.25 * smooth(progress)) * (1 - i * 0.09);
                if (progress < 0) continue;
                double[] pos = getCurvePoint(startPos, scene.getPosInFront(0.9, 0.8, 0), scene.getPosInFront(1.8, 1.6, 0.1),
                        Math.min(1, progress));
                if (i == 0) drawFireball(painter, pos, radius, t);
                else painter.drawSprite(FIREPUFF, pos, radius * 0.9, argb(i < 3 ? PALE : GOLD, 0.85 - i * 0.08), i < 3);
            }
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceHit = t - HIT;
        double sinceShock = t - SHOCKWAVE;
        if (t >= DROP && t < HIT + 0.08) {
            double progress = (t - DROP) / (HIT - DROP);
            double radius = targetSize * (0.45 + 0.5 * smooth(progress));
            double[] pos = getFallingPos(scene, body, targetSize, progress);
            drawFireball(painter, pos, radius, t);
            drawRising(scene, painter, pos, radius * 0.8, -targetSize * 1.4, 18, 0.5, t, DROP, HIT, SPARK, 0.05 * targetSize, EMBERS, 21);
        }

        if (sinceHit < 0) return;
        double flashStrength = getFlashStrength(sinceHit, 0.08, 0.32);
        double[] flashPos = painter.getPosInFront(body, targetSize * 0.55 / body.height());
        double sizeRatio = painter.getSizeRatio(body.feet(targetSize * 0.55), flashPos);
        painter.drawLight(flashPos, targetSize * (0.8 + 0.5 * smooth(sinceHit / 0.2)) * sizeRatio, PALE, flashStrength);
        painter.drawSprite(FLASH, flashPos, targetSize * 1.2 * sizeRatio, white(toQuarters(flashStrength)), true);
        drawRays(scene, painter, body.atHeight(0.3), targetSize, sinceHit, fadeInOut(t, HIT, HIT + 0.45, 0.02, 0.3), 8, 50, 3,
                WHITE, PALE, 91);
        double opacity = 1 - smooth((sinceHit - 1.7) / 0.5);
        if (opacity > 0 && sinceHit < 2.25) {
            for (int i = 0; i < 26; i++) {
                double age = sinceHit - i * 0.035;
                double lifetime = 0.9 + 0.3 * scene.hash(31, i);
                double lifeProgress = age % lifetime / lifetime;
                if (age < 0) continue;
                double[] pos = body.pointAround(scene.randomAngle(32, i) + age * 0.8, targetSize * 0.32 * scene.hash(33, i),
                        body.y() + targetSize * (0.1 + 2.9 * easeOut(lifeProgress)));
                double size = targetSize * (0.42 + 0.3 * scene.hash(34, i)) * (1 - 0.45 * lifeProgress);
                int colour = EMBER;
                if (i % 5 != 0) colour = EMBER_COLOURS[getStep(EMBER_STEPS, lifeProgress)];
                painter.phase = scene.hash(35, i);
                painter.drawTurned(FIREPUFF, pos, size, Math.floor(age * 5) * 0.5, argb(colour, 0.95 * opacity), false);
                painter.drawSprite(GLOW, pos, size * 1.4, argb(GOLD, 0.22 * opacity), true);
            }
            for (int i = 0; i < 10; i++) {
                double flicker = 0.75 + 0.25 * ((int) Math.floor(sinceHit * 12 + i) % 3) / 2.0;
                painter.phase = scene.hash(44, i);
                painter.drawPillar(FLAME, body.pointAround(2 * Math.PI * i / 10 + 0.3 * scene.hash(41, i),
                        targetSize * (0.6 + 0.5 * scene.hash(42, i)), body.y()), targetSize * 0.32,
                        targetSize * (0.35 + 0.3 * scene.hash(43, i)) * flicker * smooth(sinceHit / 0.25),
                        argb(i % 2 == 0 ? GOLD : PALE, 0.9 * opacity), true);
            }
            double ringProgress = sinceHit / 0.7;
            painter.drawFlat(SHOCK, body.feet(0.06), targetSize * (0.5 + 1.9 * easeOut(ringProgress)), 0,
                    argb(GOLD, 0.8 * (1 - ringProgress)), true);
            drawBurst(scene, painter, body.feet(targetSize * 0.3), targetSize * 3.2, targetSize * 4, 22, sinceHit, 1.1, SHARD,
                    targetSize * 0.09, new int[]{0x3A1E10, 0x6A2E12, DEEP_RED}, false, 51);
            drawRising(scene, painter, body.feet(), targetSize * 0.9, targetSize * 3.4, 30, 0.8, t, HIT, HIT + 1.6, SPARK, 0.05 * targetSize,
                    EMBERS, 61);
        }

        drawOldShock(scene, painter, sinceShock, FIRE, GOLD, 3.4);
        if (!scene.isHit || sinceShock < 0) return;
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double groundOpacity = 1 - smooth((sinceShock - 0.9) / 0.6);
        for (int i = 0; i < 22 && groundOpacity > 0; i++) {
            double angle = scene.randomAngle(71, i);
            painter.phase = scene.hash(74, i);
            painter.drawFlat(BLOBS, body.pointAround(angle, shockRadius * (0.25 + 0.75 * scene.hash(72, i)), body.y() + 0.04 + 0.01 * i),
                    targetSize * (0.35 + 0.3 * scene.hash(73, i)) * smooth(sinceShock / 0.3), angle,
                    argb(i % 3 == 0 ? GOLD : FIRE, 0.85 * toQuarters(groundOpacity)), true);
        }
        drawSunlight(scene, painter, body, targetSize, t);
    }

    private static void drawFireball(Painter painter, double[] pos, double radius, double t) {
        painter.drawSprite(GLOW, pos, radius * 1.45, argb(GOLD, 0.4), true);
        painter.drawTurned(FIREBALL, pos, radius, Math.floor(t * 8) * Math.PI / 8, UNTINTED, false);
        painter.drawSprite(GLOW, pos, radius * 0.7, argb(PALE, 0.6), true);
        painter.drawTurned(RING, pos, radius * 1.04, t * 2.4, argb(FIRE, 0.9), true);
        painter.drawTurned(RING, pos, radius * 1.16, -t * 1.8, argb(DEEP_RED, 0.6), true);
    }
}
