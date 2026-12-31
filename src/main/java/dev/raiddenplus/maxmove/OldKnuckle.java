package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawRocks;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldKnuckle extends MoveKnuckle {
    private static final int RED = 0xE0401C;
    private static final int BLUE = 0x4AB8FF;

    // The blocks that make up the fist in the old Max Knuckle. Middle, size, then which tint
    private static final double[][] FIST_BLOCKS = {{0, 0.16, -0.1, 0.44, 0.28, 0.2, 0}, {-0.33, -0.22, -0.02, 0.1, 0.13, 0.27, 1},
            {-0.11, -0.23, -0.02, 0.1, 0.14, 0.27, 1}, {0.11, -0.23, -0.02, 0.1, 0.14, 0.27, 1}, {0.33, -0.21, -0.02, 0.095, 0.12, 0.26, 1},
            {-0.33, -0.37, -0.14, 0.085, 0.05, 0.1, 2}, {-0.11, -0.39, -0.14, 0.085, 0.05, 0.1, 2},
            {0.11, -0.39, -0.14, 0.085, 0.05, 0.1, 2}, {0.33, -0.36, -0.14, 0.08, 0.05, 0.1, 2}, {-0.33, 0.04, 0.25, 0.095, 0.19, 0.08, 1},
            {-0.11, 0.05, 0.25, 0.095, 0.21, 0.08, 1}, {0.11, 0.05, 0.25, 0.095, 0.21, 0.08, 1}, {0.33, 0.05, 0.25, 0.09, 0.17, 0.08, 1},
            {-0.08, -0.1, 0.36, 0.27, 0.075, 0.07, 2}, {-0.37, 0.1, 0.18, 0.1, 0.18, 0.13, 0}, {0, 0.56, -0.06, 0.3, 0.16, 0.22, 3},
            {0, 0.86, -0.06, 0.26, 0.15, 0.19, 3}};
    private static final int[] FIST_TINTS = {0xFFF0A890, 0xFFFFD8C0, 0xFFFFFFFF, 0xFFE08068};
    private static final double[] FIST_SHADES = {1.0, 0.58, 0.8, 0.93};

    OldKnuckle() {
        super(userShot(0, GLINT, createPose(6, 1.6, 0.3, 0.55, 58), createPose(4, 1.25, 0.35, 0.6, 56)),
                targetShot(GLINT, HIT - 0.45, createPose(25, 3.4, 0.3, 4.5, 64), createPose(30, 3.6, 0.4, 3.6, 64)),
                targetShot(HIT - 0.45, HIT, createPose(35, 3.1, 0.8, 3.5, 62), createPose(32, 3.0, 0.8, 1.4, 62)),
                targetShot(HIT, SHOCKWAVE, createPose(16, 3.0, 1.6, 0.5, 62), createPose(12, 3.4, 1.8, 0.7, 62)),
                targetShot(SHOCKWAVE, 6.4, createPose(-95, 2.3, 3.8, 0, 64), createPose(-100, 2.7, 4.2, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double auraOpacity = fadeInOut(t, AURA, GLINT, 0.2, 0.3);
        double punchStrength = fadeInOut(t, PUNCH, PUNCH + 0.6, 0.04, 0.4);
        double punchProgress = easeOut((t - PUNCH) / 0.35);
        Body user = scene.user;
        if (auraOpacity > 0) {
            for (int i = 0; i < 16; i++) {
                double age = getLifeProgress(t, (GLINT - 0.5) * scene.hash(301, i), 0.5);
                if (age < 0) continue;
                double[] base = user.pointAround(scene.randomAngle(302, i), user.width() * 0.55 + 0.05 * userSize,
                        user.y() + user.height() * (0.1 + 0.9 * age));
                int rgb = PALE;
                if (i % 4 == 3) rgb = BLUE;
                else if (i % 2 == 0) rgb = GOLD;
                painter.drawRibbon(STREAK, base, add(base, up(userSize * 0.35)), userSize * 0.03, argb(rgb, auraOpacity * (1 - age)), true);
            }
        }

        drawOldGlow(painter, scene.getMoveStart(0.05, 0.3), userSize * 0.3, ORANGE, 0.4 * auraOpacity);
        double[] fistPos = scene.getMoveStart(0.15);
        drawOldGlow(painter, fistPos, userSize * (0.2 + 0.1 * punchProgress), PALE, punchStrength);
        if (punchStrength <= 0) return;
        for (int i = 0; i < 22; i++) {
            double[] direction = getDirection(scene.randomAngle(311, i), (scene.hash(312, i) - 0.5) * 2.6);
            double length = userSize * (0.6 + 0.8 * scene.hash(313, i));
            double[] tip = add(fistPos, mul(direction, length * punchProgress));
            int brightColour = i % 2 == 0 ? WHITE : PALE;
            int colour = brightColour;
            if (i % 3 == 0) colour = RAINBOW[i / 3 % 7];
            else if (i % 3 == 1) colour = GOLD;
            painter.drawRibbon(STREAK, add(fistPos, mul(direction, length * 0.3 * punchProgress)), tip, userSize * 0.035,
                    argb(colour, 0.9 * punchStrength * painter.getNearFade(tip)), true);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceHit = t - HIT;
        double sinceShock = t - SHOCKWAVE;
        double groundOpacity = 1 - smooth((sinceShock - 0.8) / 0.6);
        double shockRadius = targetSize * (0.8 + 2.2 * easeOut(sinceShock / 0.8));
        double[] groundPos = body.feet(0.05);
        drawFallingFist(scene, painter, body, t, targetSize);
        if (sinceHit >= 0) drawImpact(scene, painter, body, t, targetSize, groundPos);
        drawOldShock(scene, painter, sinceShock, ORANGE, GOLD, 3.4);
        if (!scene.isHit || sinceShock < 0 || groundOpacity <= 0) return;
        painter.drawFlat(DISC, groundPos, shockRadius * 0.55, 0, argb(0x3A0E06, 0.8 * toQuarters(groundOpacity)), false);
        for (int i = 0; i < 30; i++) {
            double angle = scene.randomAngle(341, i);
            painter.drawFlat(SHARD, body.pointAround(angle, shockRadius * (0.35 + 0.65 * scene.hash(342, i)), body.y() + 0.07),
                    targetSize * (0.2 + 0.15 * scene.hash(343, i)), -angle,
                    argb(i % 2 == 0 ? ORANGE : GOLD, 0.9 * toQuarters(groundOpacity)), true);
        }
        painter.drawPillar(STREAK, groundPos, targetSize * 0.1, targetSize * 5,
                argb(GOLD, 0.7 * fadeInOut(t, SHOCKWAVE, SHOCKWAVE + 0.8, 0.05, 0.4)), true);
    }

    private static void drawFallingFist(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double[] start = add(body.feet(targetSize * 4.4), mul(mul(scene.sideways, targetSize), -1.2));
        double glintStrength = fadeInOut(t, GLINT, FIST_START + 0.2, 0.08, 0.15);
        painter.drawTurned(FLASH, start, targetSize * 0.45 * glintStrength, t * 3, white(glintStrength), true);
        painter.drawLight(start, targetSize * 0.3, GOLD, glintStrength);
        if (t < FIST_START || t >= HIT + 0.05) return;
        double fallProgress = Math.min(1, (t - FIST_START) / (HIT - FIST_START));
        double fistSize = targetSize * (0.6 + 0.4 * smooth(fallProgress));
        double[] landingPos = body.atHeight(1.0 + 0.55 * fistSize / targetSize);
        double[] pos = lerp(start, landingPos, easeIn(fallProgress) * 0.8 + fallProgress * 0.2);
        double[] direction = normalise(sub(landingPos, start));
        drawFist(scene, painter, pos, fistSize, Math.atan2(Math.sqrt(direction[0] * direction[0] + direction[2] * direction[2]),
                -direction[1]));
        double[] acrossAxis = normalise(cross(direction, scene.sideways));
        double[] overAxis = normalise(cross(direction, acrossAxis));
        for (int i = 0; i < 12; i++) {
            double[] offset = getTurnedAxes(acrossAxis, overAxis, fistSize * (0.62 + 0.25 * scene.hash(323, i)),
                    scene.getSliceAngle(i, 1, 322, 12))[0];
            double[] streakStart = add(sub(pos, mul(direction, fistSize * 0.5)), offset);
            double streakWidth = i % 2 == 0 ? 0.04 : 0.05;
            int rgb = GOLD;
            if (i % 2 == 0) rgb = BLUE;
            else if (i % 4 == 1) rgb = PALE;
            painter.drawRibbon(STREAK, streakStart, sub(streakStart, mul(direction, targetSize * (1.0 + scene.hash(321, i)))),
                    targetSize * streakWidth, argb(rgb, 0.7), true);
        }

        int animationStep = (int) Math.floor(t * 12);
        for (int i = 0; i < 5; i++) {
            double[] flameStart = add(sub(pos, mul(direction, fistSize * 0.95)),
                    getTurnedAxes(acrossAxis, overAxis, fistSize * 0.25, 2 * Math.PI * (i + 0.4 * hash(animationStep, i)) / 5)[0]);
            painter.drawRibbon(FLAME, sub(flameStart, mul(direction, fistSize * (0.7 + 0.5 * hash(animationStep + 3, i)))), flameStart,
                    fistSize * 0.2, argb(i % 2 == 0 ? ORANGE : GOLD, 0.6), true);
        }
    }

    private static void drawImpact(Scene scene, Painter painter, Body body, double t, double targetSize, double[] groundPos) {
        double sinceHit = t - HIT;
        double burstOpacity = fadeInOut(t, HIT, HIT + 0.8, 0.02, 0.35);
        double growth = easeOut(sinceHit / 0.16);
        double turn = Math.floor(sinceHit * 10) * 0.12;
        painter.drawLightOn(body, 0.3, targetSize * 1.4, PALE, getFlashStrength(sinceHit, 0.06, 0.35));
        double[] burstPos = painter.getPosInFront(body, 0.35);
        double burstSize = targetSize * painter.getSizeRatio(body.atHeight(0.35), burstPos);
        int burstCell = painter.getOneShotCell(BURST, sinceHit / 0.8);
        painter.drawTurned(burstCell, burstPos, burstSize * (0.4 + 1.3 * growth), turn, white(burstOpacity), false);
        painter.drawTurned(burstCell, burstPos, burstSize * (0.4 + 1.3 * growth), turn, argb(GOLD, 0.35 * burstOpacity), true);
        painter.drawTurned(burstCell, burstPos, burstSize * (0.6 + 2.0 * growth), -turn + 0.4,
                white(0.55 * fadeInOut(t, HIT, HIT + 0.5, 0.02, 0.3)), false);
        double groundOpacity = fadeInOut(t, HIT, SHOCKWAVE + 0.1, 0.02, 0.5);
        painter.drawFlat(BURST, groundPos, targetSize * (0.6 + 2.8 * easeOut(sinceHit / 0.45)), 0.3, white(0.95 * groundOpacity), false);
        painter.drawFlat(SHOCK, groundPos, targetSize * (0.5 + 2.4 * easeOut(sinceHit / 0.6)), 0,
                argb(ORANGE, 0.7 * fadeInOut(t, HIT, HIT + 1.3, 0.02, 0.6)), true);
        painter.drawFlat(GLOW, groundPos, targetSize * 1.6, 0, argb(ORANGE, 0.45 * groundOpacity), true);
        drawRising(scene, painter, groundPos, targetSize * 1.6, targetSize * 2.2, 26, 0.8, t, HIT + 0.3, SHOCKWAVE, SPARK, targetSize * 0.05,
                EMBERS, 351);
        double raysOpacity = fadeInOut(t, HIT, HIT + 0.75, 0.02, 0.45);
        double raysProgress = easeOut(sinceHit / 0.2);
        if (raysOpacity > 0) {
            for (int i = 0; i < 22; i++) {
                double[] direction = getDirection(scene.getSliceAngle(i, 1, 332, 22), Math.toRadians(12 + 70 * scene.hash(334, i)));
                double length = targetSize * (1.8 + 2.0 * scene.hash(333, i));
                int rgb = ORANGE;
                if (i % 4 == 0) rgb = WHITE;
                else if (i % 2 == 0) rgb = GOLD;
                painter.drawRibbon(STREAK, add(body.atHeight(0.15), mul(direction, targetSize * 0.3 + length * 0.45 * raysProgress)),
                        add(body.atHeight(0.15), mul(direction, targetSize * 0.3 + length * raysProgress)), targetSize * 0.07,
                        argb(rgb, 0.85 * raysOpacity), true);
            }
        }

        double beamOpacity = fadeInOut(t, HIT + 0.04, HIT + 0.9, 0.06, 0.4);
        painter.drawPillar(STREAK, groundPos, targetSize * 0.35, targetSize * 6, white(0.8 * beamOpacity), true);
        painter.drawPillar(STREAK, groundPos, targetSize * 0.8, targetSize * 5, argb(GOLD, 0.35 * beamOpacity), true);
        drawBurst(scene, painter, body.atHeight(0.15), targetSize * 4, targetSize * 6, 36, sinceHit, 1.4, SHARD, targetSize * 0.15,
                new int[]{ORANGE, GOLD, RED, PALE}, false, 331);
        drawRocks(scene, painter, body, sinceHit, targetSize, 8, 0.1, 1.0, 0xFF6E6058, 335);
    }

    private static void drawFist(Scene scene, Painter painter, double[] pos, double size, double pitch) {
        double yaw = Math.atan2(scene.forward[0], -scene.forward[2]);
        double outline = size * 0.045;
        double[][] axes = getTiltedAxes(yaw, pitch);
        for (double[] block : FIST_BLOCKS) {
            double[] centre = add(pos, add(mul(axes[0], block[0] * size),
                    add(mul(axes[1], block[1] * size), mul(axes[2], block[2] * size))));
            double halfX = block[3] * size, halfY = block[4] * size, halfZ = block[5] * size;
            double outerOutline = outline * 2.4;
            painter.drawBlock(FIST, centre, halfX, halfY, halfZ, yaw, pitch, FIST_TINTS[(int) block[6]], FIST_SHADES);
            painter.drawOutline(SOLID, centre, halfX + outline, halfY + outline, halfZ + outline, yaw, pitch, argb(ORANGE, 0.75));
            painter.drawOutline(SOLID, centre, halfX + outerOutline, halfY + outerOutline, halfZ + outerOutline, yaw, pitch,
                    argb(RED, 0.35));
        }
    }
}
