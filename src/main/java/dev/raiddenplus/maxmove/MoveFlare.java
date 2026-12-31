package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveFlare extends Move {
    static final double SHOT = 49 / 60.0;
    static final double DROP = 90 / 60.0;
    static final double HIT = 158 / 60.0;
    static final double SHOCKWAVE_HIT = 270 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int GOLD = 0xFFC83A;
    static final int PALE = 0xFFF0A0;
    static final int EMBER = 0xFF5A10;
    static final int[] EMBERS = {0xFFB040, 0xFF7A1E, 0xFFE070};

    private static final int BALLS_Y = 380 * CELL_SIZE;
    private static final int ARCS_Y = BALLS_Y + 128;
    private static final int PUFFS_Y = BALLS_Y + 384;
    private static final int GROUNDS_Y = BALLS_Y + 512;
    private static final int FLAMES_Y = BALLS_Y + 896;
    private static final int BURSTS_Y = BALLS_Y + 1152;
    private static final int FIELDS_Y = BALLS_Y + 1184;
    // When each picture of the splash starts, in 60ths of a second
    private static final double[] SPLASH_FRAME_STARTS = {0, 4, 9, 20, 48, 92};

    MoveFlare() {
        this(userShot(0, SHOT, createPose(-16, 1.5, 0.35, 0.5, 58), createPose(-10, 1.3, 0.35, 0.5, 56)),
                userShot(SHOT, DROP, createPose(-34, 2.1, 0.5, 0.6, 62), createPose(-44, 2.5, 0.55, 0.7, 64)),
                targetShot(DROP, HIT, createPose(30, 4.4, 2.4, 2.3, 58), createPose(26, 4.0, 2.0, 0.9, 56)),
                targetShot(HIT, SHOCKWAVE, createPose(8, 4.2, 0.75, 1.3, 60), createPose(4, 4.9, 0.85, 1.6, 62)),
                targetShot(SHOCKWAVE, 6.3, createPose(4, 5.2, 1.9, 0.5, 62), createPose(-2, 6.2, 2.2, 0.4, 64)));
    }

    MoveFlare(Shot... shots) {
        super("Max Flare", 6.3, SHOT, flinchAt(HIT, SHOCKWAVE_HIT), shots, playAlways("flare", 8 / 60.0),
                playOnHit("flare_shock", SHOCKWAVE_HIT));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t >= DROP) return;

        double userSize = scene.getUserSize();
        double[] front = scene.getMoveStart(0.14);
        double size = painter.limitGlowSize(front, userSize * 0.4) / 0.4;
        double nearFade = getNearFade(painter, front, size * 0.3);
        drawRising(scene, painter, add(front, up(-0.3 * userSize)), 0.3 * userSize, 0.7 * userSize, 22, 0.6, t, 0, SHOT + 0.1, SPARK,
                0.03 * userSize, EMBERS, 11);
        if (t < SHOT + 0.1) {
            double growth = smooth((t - 0.1) / 0.55);
            for (int i = 0; i < 9; i++) {
                double age = getLifeProgress(t - 0.06, i * 0.075, 0.36);
                double angle = Math.PI / 4 * Math.floor(8 * scene.hash(12, i));
                if (age >= 0) {
                    drawSolidCard(painter, add(front, getTurnedAxes(painter.right, painter.up, size * (0.1 + 0.1 * growth), angle)[1]),
                            size * (0.14 + 0.08 * growth), angle, 32 * (int) (age * 8), BURSTS_Y, 32, nearFade);
                }
            }
            if (growth > 0) {
                int frame = getLoopFrame(t, 12, 8);
                drawSolidCard(painter, front, size * 0.13 * growth, 0, 64 * (frame % 4), BALLS_Y + 64 * (frame / 4), 64, nearFade);
                painter.drawSprite(GLOW, front, size * 0.3 * growth, argb(GOLD, 0.5 * nearFade), true);
            }
            double starStrength = fadeInOut(t, SHOT - 0.26, SHOT + 0.08, 0.05, 0.1);
            painter.drawTurned(FLASH, front, size * 0.36, Math.floor(t * 12) * Math.PI / 16, argb(PALE, starStrength * nearFade), true);
        }

        if (t < SHOT) return;
        double progress = (t - SHOT) / (DROP - SHOT);
        if (progress < 0.8) {
            for (int i = 0; i < 2; i++) {
                double openProgress = clamp01((t - SHOT - i * 0.07) / 0.3);
                double angle = i * 1.3 + Math.floor(t * 20) * Math.PI / 8;
                double[][] axes = scene.getUprightAxes(size * (0.25 + 0.4 * easeOut(openProgress)), angle);
                if (openProgress > 0) {
                    drawPlane(painter, add(front, mul(scene.forward, i * userSize * 0.15)), axes, 0, ARCS_Y, 128,
                            nearFade * toQuarters((0.8 - progress) / 0.3));
                }
            }
        }

        for (int i = 15; i >= 0; i--) {
            double puffProgress = progress * 1.15 - i * 0.055;
            if (puffProgress < 0) continue;
            double[] pos = getCurvePoint(front, scene.getPosInFront(0.72, 0.9, 0), scene.getPosInFront(1.5, 2.2, 0.1),
                    Math.min(1, puffProgress));
            double radius = userSize * (0.13 + 0.2 * smooth(puffProgress)) * (1 - i * 0.03);
            double opacity = getNearFade(painter, pos, radius) * toQuarters((1 - progress) / 0.2);
            pos = add(pos, mul(scene.sideways, userSize * 0.07 * (scene.hash(13, i) - 0.5)));
            if (i == 0) drawFireball(painter, pos, radius * 1.2, t, opacity);
            else drawSolidCard(painter, pos, painter.limitGlowSize(pos, radius), 0, 32 * Math.min(5, i / 3), PUFFS_Y + 32 * (i % 4),
                    32, opacity);
        }
    }

    static double[] getFallingPos(Scene scene, Body body, double targetSize, double progress) {
        return lerp(add(body.feet(targetSize * 3.4), mul(mul(scene.forward, targetSize), -0.6)), body.feet(targetSize * 0.55),
                easeIn(progress) * 0.75 + progress * 0.25);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceHit = t - HIT;
        double[] foot = body.feet(0.03);
        if (t >= DROP && t < HIT + 0.05) {
            double progress = (t - DROP) / (HIT - DROP);
            double radius = targetSize * (0.4 + 0.6 * smooth(progress));
            double[] pos = getFallingPos(scene, body, targetSize, progress);
            painter.drawLight(pos, radius * 1.7, EMBER, 0.3);
            drawFireball(painter, pos, radius, t, 1);
            drawRising(scene, painter, pos, radius * 0.9, -targetSize * 1.4, 18, 0.5, t, DROP, HIT, SPARK, 0.05 * targetSize, EMBERS, 21);
        }

        if (sinceHit < 0) return;
        painter.drawLightOn(body, 0.45, targetSize * (0.9 + 0.5 * smooth(sinceHit / 0.2)), PALE, getFlashStrength(sinceHit, 0.06, 0.26));
        drawRays(scene, painter, body.atHeight(0.3), targetSize, sinceHit, fadeInOut(t, HIT, HIT + 0.4, 0.02, 0.25), 8, 50, 3,
                WHITE, PALE, 91);
        int frame = getLoopFrame(t, 12, 8);
        if (sinceHit < 2.2) {
            drawGroundFrame(painter, foot, targetSize * 3.0, 0, GROUNDS_Y, getStep(SPLASH_FRAME_STARTS, sinceHit * 60), 1);
            double rise = easeOut(sinceHit / 0.25) * (1 - 0.35 * smooth((sinceHit - 0.8) / 1.2));
            drawWall(painter, foot, targetSize * (0.95 + 0.25 * easeOut(sinceHit / 0.5)), 1.12, targetSize * 0.95 * rise, 0, 1,
                    FLAMES_Y + 32 * frame, UNTINTED, BOTH_SIDES);
            drawWall(painter, foot, targetSize * (1.35 + 0.35 * easeOut(sinceHit / 0.7)), 1.1, targetSize * 0.62 * rise, 1.9, 2,
                    FLAMES_Y + 32 * ((frame + 3) % 8), UNTINTED, BOTH_SIDES);
            painter.drawLight(body.atHeight(0.2), targetSize * 1.5, EMBER, 0.35);
            drawFireColumn(scene, painter, body, targetSize, sinceHit);
            for (int i = 0; i < 2; i++) {
                double progress = (sinceHit - 0.12 - 0.5 * i) / 1.3;
                double halfSize = targetSize * (1.5 + 0.9 * easeOut(progress));
                double turn = i * 2 - Math.floor(sinceHit * 24) * Math.PI / 16;
                double[] pos = add(foot, up(targetSize * (0.9 + 0.7 * i + 0.3 * progress)));
                if (progress > 0 && progress < 1) {
                    drawFlat(painter, pos, halfSize, turn, 0, 0.14 - 0.3 * i, 128, ARCS_Y + 128 * i, 128, 8,
                            white(toQuarters((1 - progress) / 0.4)));
                }
            }
            drawChunks(scene, painter, body.atHeight(0.2), targetSize * 2.4, targetSize * 5.2, targetSize * 7, 16, targetSize * 0.12,
                    sinceHit - 0.03, 1.5, new int[]{0x5A2E1C, 0x3A1E14, 0x7A3A1C}, 51);
            drawRising(scene, painter, foot, targetSize * 1.2, targetSize * 3.4, 26, 0.8, t, HIT, HIT + 1.7, SPARK, 0.05 * targetSize,
                    EMBERS, 61);
        }

        double sinceShockwave = t - SHOCKWAVE;
        double opacity = toQuarters(1 - smooth((sinceShockwave - 1.1) / 0.3));
        double spread = easeOut(sinceShockwave / 0.7);
        drawShock(scene, painter, sinceShockwave, 3.4, 0xFFFF6A, SPARK, 0xFFD040);
        if (!scene.isHit || sinceShockwave < 0) return;
        if (opacity > 0) {
            if (sinceShockwave < 0.8) {
                drawFlat(painter, foot, targetSize * 4.6 * (0.45 + 0.55 * spread), 0.6, sinceShockwave < 0.22 ? 0 : 128, FIELDS_Y, 128, 1);
            } else {
                drawFlat(painter, foot, targetSize * 4.6 * 0.96, 0.6, sinceShockwave < 1.0 ? 0 : 128, GROUNDS_Y + 256, 128, opacity);
            }
            drawWall(painter, foot, targetSize * (0.9 + 2.0 * spread), 1.14,
                    targetSize * (0.95 - 0.35 * spread) * (1 - smooth((sinceShockwave - 0.7) / 0.5)), 0.4, 2, FLAMES_Y + 32 * frame,
                    white(opacity), BOTH_SIDES);
            drawChunks(scene, painter, body.atHeight(0.1), targetSize * 2.6, targetSize * 6, targetSize * 7, 12, targetSize * 0.17,
                    sinceShockwave, 1.4, new int[]{0x5A2E1C, 0x3A1E14}, 71);
            drawRising(scene, painter, foot, targetSize * 2.6, targetSize * 2, 24, 0.7, t, SHOCKWAVE, SHOCKWAVE + 0.7, SPARK,
                    0.06 * targetSize, EMBERS, 81);
        }
        drawSunlight(scene, painter, body, targetSize, t);
    }

    static void drawSunlight(Scene scene, Painter painter, Body body, double targetSize, double t) {
        double sunStrength = fadeInOut(t, 5.1, 6.3, 0.4, 0.5);
        if (sunStrength <= 0) return;
        for (int i = 0; i < 6; i++) {
            painter.drawPillar(RAYS, body.pointAround(scene.getSliceAngle(i, 0.5, 81, 6), targetSize * (1.6 + 1.8 * scene.hash(82, i)),
                    body.y()), targetSize * 0.45, targetSize * 7, argb(0xFFE6A0, 0.3 * sunStrength), true);
        }
    }

    private static void drawFireColumn(Scene scene, Painter painter, Body body, double targetSize, double sinceHit) {
        for (int i = 0; i < 46; i++) {
            double heightShare = (i + 0.5) / 46;
            double width;
            if (heightShare < 0.5) width = lerp(0.9, 0.22, heightShare / 0.5);
            else width = lerp(0.22, 0.4, (heightShare - 0.5) / 0.5);
            double rise = Math.pow(heightShare, 1.25) * (3.5 * easeOut(sinceHit / 0.32)) + 0.16 * sinceHit * (0.5 + heightShare);
            double thickness;
            if (heightShare < 0.5) thickness = lerp(0.54, 0.36, heightShare / 0.5);
            else thickness = lerp(0.36, 0.4, (heightShare - 0.5) / 0.5);
            double size = targetSize * thickness * (0.55 + 0.7 * scene.hash(32, i)) * (1 + 0.1 * sinceHit);
            double burnProgress = (sinceHit - 0.14 - 0.35 * scene.hash(33, i) + 0.1 * heightShare) / 1.9
                    + 0.8 * clamp01((sinceHit - 1.95) / 0.22);
            int frame = (int) Math.max(0, Math.min(7, Math.floor(burnProgress * 7.2)));
            double[] pos = body.pointAround(i * 2.399 + 0.5 * sinceHit,
                    targetSize * width * (0.35 + 0.8 * scene.hash(31, i)) * Math.min(1, sinceHit / 0.15),
                    body.y() + targetSize * rise + size * 0.55);
            drawSolidCard(painter, pos, size, 0, 32 * frame, PUFFS_Y + 32 * (i % 4), 32, 1);
        }
    }

    private static void drawFireball(Painter painter, double[] pos, double radius, double t, double alpha) {
        int ballFrame = getLoopFrame(t, 12, 8);
        int arcFrame = getLoopFrame(t, 24, 16);
        double sizeFactor = painter.limitGlowSize(pos, radius * 1.08) / 1.08 / radius;
        double[] front = add(pos, mul(normalise(sub(painter.cameraPos, pos)), radius * 0.05));
        drawSolidCard(painter, pos, radius * 1.08 * sizeFactor, 0, 64 * (ballFrame % 4), BALLS_Y + 64 * (ballFrame / 4), 64, alpha);
        drawSolidCard(painter, front, radius * 2.1 * sizeFactor, -Math.PI / 2 * (arcFrame / 4), 128 * (arcFrame % 2),
                ARCS_Y + 128 * (arcFrame % 4 / 2), 128, alpha);
    }
}
