package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldOvergrowth extends MoveOvergrowth {
    private static final int DEEP_GREEN = 0x1E8A2E;
    private static final int CREAM = 0xFFF0B0;
    private static final double[] SEED_FRAMES = {40, 50, 56, 60, 65, 89, 98, 110, 120};
    private static final int[] RING_COLOURS = {WHITE, LIME, YELLOW};

    OldOvergrowth() {
        super(userShot(0, 1.4, createPose(-10, 1.45, 0.25, 0.5, 58), createPose(-6, 1.3, 0.28, 0.55, 58)),
                targetShot(1.4, GROW, createPose(25, 3.4, 1.6, 0.2, 62), createPose(22, 3.1, 1.4, 0.2, 62)),
                targetShot(GROW, BLAST, createPose(18, 2.7, 0.15, 1.1, 64), createPose(14, 2.9, 0.15, 1.3, 64)),
                targetShot(BLAST, SHOCKWAVE, createPose(12, 3.3, 0.5, 1.2, 62), createPose(8, 3.7, 0.55, 1.4, 62)),
                targetShot(SHOCKWAVE, 6.6, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double chargeOpacity = fadeInOut(t, CHARGE, 2.1, 0.2, 0.3);
        double[] frontPos = scene.getMoveStart(0.15);
        drawOldGlow(painter, frontPos, userSize * 0.18, GREEN, 0.6 * chargeOpacity);
        if (chargeOpacity > 0) {
            for (int i = 0; i < 14; i++) {
                double age = getLifeProgress(t, 1.6 * scene.hash(801, i), 0.6);
                double angle = scene.randomAngle(802, i);
                if (age < 0) continue;
                double[] direction = getDirection(angle, (scene.hash(803, i) - 0.5) * 2);
                double[] pos = add(frontPos, mul(direction, userSize * 0.7 * (1 - age)));
                painter.drawTurned(LEAF, pos, userSize * 0.05, angle + age * 6, argb(i % 2 == 0 ? GREEN : LIME, chargeOpacity), false);
                painter.drawRibbon(STREAK, pos, add(pos, mul(direction, userSize * 0.35)), userSize * 0.015,
                        argb(i % 2 == 0 ? LIME : GREEN, 0.7 * chargeOpacity), true);
            }
        }
        for (int i = 0; i < SEED_FRAMES.length; i++) drawSeed(scene, painter, scene.getTarget(), t, frontPos, i);
    }

    private static void drawSeed(Scene scene, Painter painter, Body body, double t, double[] frontPos, int i) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double shotTime = SEED_FRAMES[i] / 60.0;
        double landTime = shotTime + 1.1;
        double sinceLanding = t - landTime;
        double rocksLeft = 1 - smooth((t - BLAST) / 0.4);
        double[] landingPos = body.pointAround(scene.getSliceAngle(i, 0.3, 811, 9),
                targetSize * (0.9 + 0.9 * scene.hash(812, i)), body.y());
        drawBurst(scene, painter, frontPos, userSize * 1.1, 0, 6, t - shotTime, 0.3, SPARK, userSize * 0.03, new int[]{0x6AF0D8, WHITE},
                true, 815 + i);
        if (t >= shotTime && t < landTime) {
            double progress = (t - shotTime) / 1.1;
            double radius = lerp(userSize * 0.07, targetSize * 0.16, progress);
            double[] pos = getCurvePoint(frontPos, add(lerp(frontPos, landingPos, 0.5), up(Math.max(userSize, targetSize) * 1.6)),
                    landingPos, progress);
            painter.drawSprite(DISC, pos, radius, argb(DEEP_GREEN, 1), false);
            painter.drawSprite(DISC, pos, radius * 0.7, argb(GREEN, 1), false);
            painter.drawSprite(GLOW, pos, radius * 1.6, argb(LIME, 0.35), true);
        }

        if (sinceLanding < 0) return;
        drawBurst(scene, painter, add(landingPos, up(targetSize * 0.1)), targetSize * 2.2, targetSize * 5, 10, sinceLanding, 0.9, PUFF,
                targetSize * 0.18, new int[]{CREAM, 0xF0D890}, false, 821 + i);
        painter.drawTurned(FLASH, add(landingPos, up(targetSize * 0.2)), targetSize * 0.4 * (1 - sinceLanding / 0.3), sinceLanding * 5,
                argb(CREAM, 0.9), true);
        for (int k = 0; k < 3 && rocksLeft > 0; k++) {
            double angle = 2 * Math.PI * (k + 0.5 * scene.hash(813, i * 3L + k)) / 3;
            double size = targetSize * (0.07 + 0.04 * scene.hash(814, i * 3L + k));
            painter.drawBlock(ROCK, add(add(landingPos, up(size * (2 * rocksLeft - 1))), mul(mul(getDirection(angle, 0), targetSize), 0.22)),
                    size, size, size, angle + i, 0.3, 0xFF8A6A44);
        }

        if (sinceLanding < 0.4 && rocksLeft > 0) {
            painter.drawSprite(DISC, add(landingPos, up(targetSize * 0.1)), targetSize * 0.13, argb(DEEP_GREEN, 1), false);
        }
        double sinceOpening = sinceLanding - 0.4;
        double opacity = toQuarters(1 - sinceOpening / 0.5);
        double beamGrowth = easeOut(sinceOpening / 0.15);
        painter.drawPillar(STREAK, landingPos, targetSize * 0.35, targetSize * 2.2 * beamGrowth, argb(GREEN, 0.6 * opacity), true);
        painter.drawPillar(STREAK, landingPos, targetSize * 0.16, targetSize * 2.6 * beamGrowth, white(0.8 * opacity), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double plantsOpacity = 1 - smooth((t - SHOCKWAVE + 0.2) / 0.4);
        double sinceBlast = t - BLAST;
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        for (int i = 0; i < 16 && plantsOpacity > 0; i++) {
            painter.drawPillar(GRASS, body.pointAround(scene.randomAngle(831, i), targetSize * (0.5 + 1.6 * scene.hash(832, i)), body.y()),
                    targetSize * 0.3, targetSize * 0.45 * easeOut((t - GROW + 0.3) / 0.6),
                    argb(i % 2 == 0 ? GREEN : LIME, plantsOpacity), false);
        }

        if (plantsOpacity > 0) {
            for (int i = 0; i < 4; i++) {
                int side = i % 2 == 0 ? 1 : -1;
                int degrees = i < 2 ? 100 : 152;
                double angle = Math.toRadians(side * degrees);
                double height = targetSize * (1.4 + 0.8 * scene.hash(834, i)) * easeOut((t - GROW - 0.08 * i) / 0.5);
                if (height > 0) {
                    drawMushroom(painter, scene.getPosBeside(body, angle, targetSize * (1.3 + 0.4 * scene.hash(833, i)), 0), height,
                            angle * 1.7 + i, plantsOpacity);
                }
            }
        }

        if (sinceBlast >= 0) {
            double flashStrength = getFlashStrength(sinceBlast, 0.08, 0.45);
            double ringProgress = (t - 217 / 60.0) / 0.6;
            double[] flashPos = painter.getPosInFront(body, 0.45);
            painter.drawLightOn(body, 0.45, targetSize * 1.4, YELLOW, flashStrength);
            painter.drawSprite(FLASH, flashPos, targetSize * 1.3 * painter.getSizeRatio(body.atHeight(0.45), flashPos),
                    white(toQuarters(flashStrength)), true);
            if (ringProgress >= 0) {
                for (int k = 0; k < 3; k++) {
                    painter.drawFlat(SHOCK, groundPos, targetSize * (0.6 + (1.4 + 0.5 * k) * easeOut(ringProgress)), k,
                            argb(RING_COLOURS[k], 0.7 * (1 - ringProgress)), true);
                }
            }
            drawBurst(scene, painter, body.atHeight(0.45), targetSize * 3.6, targetSize * 2, 34, sinceBlast, 1.8, LEAF, targetSize * 0.1,
                    new int[]{GREEN, LIME, DEEP_GREEN}, false, 841);
            drawBurst(scene, painter, body.atHeight(0.3), targetSize * 2.2, -targetSize * 0.4, 18, t - SMOKE, 1.6, PUFF, targetSize * 0.45,
                    new int[]{0xB86A70, 0x7A9A64, 0xA87A70}, false, 842);
            drawBurst(scene, painter, body.atHeight(0.35), targetSize * 2.6, 0, 12, t - SMOKE, 1.4, SPARK, targetSize * 0.05,
                    new int[]{WHITE}, true, 843);
        }

        drawOldShock(scene, painter, sinceShock, GREEN, LIME, 3.6);
        double opacity = toQuarters(1 - smooth((sinceShock - 0.8) / 0.5));
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        if (!scene.isHit || sinceShock < 0) return;
        for (int i = 0; i < 3; i++) {
            painter.drawFlat(SWIRL, groundPos, targetSize * (1.0 + 0.8 * i) * easeOut(sinceShock / (0.5 + 0.2 * i)), -sinceShock * (3 - i),
                    argb(i == 1 ? LIME : GREEN, 0.45 * opacity), true);
        }

        for (int i = 0; i < 26 && opacity > 0; i++) {
            painter.drawPillar(GRASS, body.pointAround(scene.randomAngle(851, i), shockRadius * (0.3 + 0.7 * scene.hash(852, i)), body.y()),
                    targetSize * 0.25, targetSize * 0.35 * smooth(sinceShock / 0.4), argb(i % 2 == 0 ? GREEN : LIME, opacity), false);
        }
        drawRising(scene, painter, groundPos, shockRadius, targetSize * 1.4, 20, 1.0, t, SHOCKWAVE, SHOCKWAVE + 1.0, LEAF, targetSize * 0.06,
                new int[]{GREEN, LIME}, 853);
    }

    private static void drawMushroom(Painter painter, double[] base, double height, double yaw, double opacity) {
        painter.drawBlock(SOLID, add(base, up(height * 0.36)), height * 0.13, height * 0.36, height * 0.13, yaw, 0,
                argb(0x3EA04A, opacity));
        painter.drawBlock(CAP, add(base, up(height * 0.8)), height * 0.46, height * 0.1, height * 0.46, yaw, 0, argb(0xB8E0BC, opacity));
        painter.drawBlock(CAP, add(base, up(height * 0.95)), height * 0.3, height * 0.06, height * 0.3, yaw, 0, argb(0xB8E0BC, opacity));
    }
}
