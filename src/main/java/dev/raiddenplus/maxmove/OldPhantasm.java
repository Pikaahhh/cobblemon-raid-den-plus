package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawCrackle;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldPhantasm extends MovePhantasm {
    private static final int LILAC = 0xF0B4FF;
    private static final int DARK = 0x1E0A2E;
    private static final int VIOLET = 0x2C0E5C;
    private static final double TOWERS_END = 279 / 60.0;
    private static final int[] FLOATING_THINGS = {CHAIR, BOOT, CUP, POT, BOOT, CHAIR, POT, CUP};

    OldPhantasm() {
        super(userShot(0, 0.55, createPose(0, 0.95, 0.72, 0.75, 56), createPose(0, 0.88, 0.72, 0.75, 56)),
                userShot(0.55, 1.35, createPose(-14, 1.6, 0.35, 0.55, 62), createPose(-8, 1.75, 0.35, 0.55, 62)),
                targetShot(1.35, BOMB, createPose(20, 3.8, 0.45, 0.7, 62), createPose(16, 3.4, 0.4, 0.7, 62)),
                targetShot(BOMB, SHOCKWAVE, createPose(14, 2.9, 0.2, 1.3, 64), createPose(8, 3.2, 0.25, 1.5, 64)),
                targetShot(SHOCKWAVE, 6.0, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double fireOpacity = fadeInOut(t, 0, 1.6, 0.15, 0.4);
        Body user = scene.user;
        if (fireOpacity > 0) {
            drawOldGlow(painter, scene.getMoveStart(0.05, 0.3), Math.min(userSize, Math.max(user.height(), user.width())) * 0.3, MAGENTA,
                    0.18 * fireOpacity);
            drawRising(scene, painter, user.feet(), user.width() * 0.55, user.height() * 1.05, 26, 0.7, t, 0, 1.6, WISP, 0.07 * userSize,
                    new int[]{MAGENTA, PURPLE, LILAC}, 1201, 0.4);
            drawCrackle(scene, painter, user, t, 3, userSize * 0.03, 0.8 * fireOpacity, 1202, WHITE, MAGENTA);
        }
        if (t >= BOMB) return;
        for (int i = 0; i < FLOATING_THINGS.length; i++) {
            if (t >= 0.1 + 0.05 * i) drawThing(scene, painter, scene.getTarget(), t, i);
        }
    }

    private static void drawThing(Scene scene, Painter painter, Body body, double t, int i) {
        Body user = scene.user;
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double leaveTime = FOLLOW + 0.08 * i;
        double arriveTime = 1.75 + 0.1 * i;
        double angle = 2 * Math.PI * i / FLOATING_THINGS.length + t * 1.6;
        double size = targetSize * 0.3;
        double[] startPos = user.pointAround(angle, user.width() * 0.6 + userSize * 0.35,
                user.y() + user.height() * (0.3 + 0.5 * scene.hash(1211, i)) * smooth((t - (0.1 + 0.05 * i)) / 0.4));
        double[] targetPos = body.pointAround(angle, body.width() * 0.6 + targetSize * 0.8,
                body.y() + targetSize * (0.3 + 0.7 * scene.hash(1212, i)));
        double[] pos = lerp(targetPos, body.atHeight(0.5), smooth((t - arriveTime) / (BOMB - arriveTime)) * 0.7);
        if (t < leaveTime) {
            pos = startPos;
            size = userSize * 0.16;
        } else if (t < arriveTime) {
            double progress = smooth((t - leaveTime) / (arriveTime - leaveTime));
            double[] arcTop = add(lerp(startPos, targetPos, 0.5), up(scene.distance * 0.25));
            pos = getCurvePoint(startPos, arcTop, targetPos, progress);
            size = lerp(userSize * 0.16, targetSize * 0.3, progress);
            painter.drawRibbon(STREAK, getCurvePoint(startPos, arcTop, targetPos, Math.max(0, progress - 0.06)), pos, size * 0.5,
                    argb(MAGENTA, 0.5), true);
        }

        double nearFade = toQuarters(painter.getNearFade(pos));
        painter.drawTurned(FLOATING_THINGS[i], pos, size, Math.sin(t * 3 + i) * 0.5, argb(0xDCD0E6, 0.95 * nearFade), false);
        painter.drawSprite(GLOW, pos, size * 1.5, argb(MAGENTA, 0.35 * nearFade), true);
        painter.drawSprite(WISP, add(pos, up(size * 0.6)), size * 0.6, argb(MAGENTA, 0.4 * nearFade), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceBomb = t - BOMB;
        double sinceShock = t - SHOCKWAVE;
        double flashStrength = getFlashStrength(sinceBomb, 0.06, 0.35);
        double[] groundPos = body.feet(0.05);
        if (sinceBomb >= 0) {
            double[] flashPos = painter.getPosInFront(body, 0.45);
            painter.drawLightOn(body, 0.45, targetSize * 1.3, PINKISH, flashStrength);
            painter.drawTurned(FLASH, flashPos, targetSize * 1.3 * painter.getSizeRatio(body.atHeight(0.45), flashPos), 0.3,
                    white(toQuarters(flashStrength)), true);
            drawBurst(scene, painter, body.atHeight(0.45), targetSize * 3.2, 0, 20, sinceBomb, 0.8, STREAK, targetSize * 0.1,
                    new int[]{MAGENTA, LILAC}, true, 1221);
        }

        double domeOpacity = fadeInOut(t, BOMB + 0.15, TOWERS + 0.15, 0.15, 0.1);
        double domeRadius = targetSize * 2.0 * easeOut((t - BOMB - 0.15) / 0.3);
        painter.drawFlat(DISC, groundPos, domeRadius * 1.2, 0, argb(DARK, 0.75 * domeOpacity), false);
        painter.drawDome(SOLID, body.feet(0.02), domeRadius, domeRadius * 0.8, 0, argb(VIOLET, 0.55 * domeOpacity), false);
        painter.drawFlat(RING, groundPos, domeRadius * 1.03, t, argb(MAGENTA, 0.85 * domeOpacity), true);
        if (t >= TOWERS && t < TOWERS_END + 0.1) drawTowers(scene, painter, body, t, targetSize, groundPos);
        drawOldShock(scene, painter, sinceShock, MAGENTA, PURPLE, 3.6);
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double opacity = toQuarters(1 - smooth((sinceShock - 0.7) / 0.5));
        if (!scene.isHit || sinceShock < 0) return;
        painter.drawFlat(DISC, groundPos, shockRadius * 0.9, 0, argb(DARK, 0.5 * opacity), false);
        if (opacity <= 0) return;
        for (int i = 0; i < 26; i++) {
            double angle = scene.randomAngle(1241, i);
            painter.phase = scene.hash(1236, i);
            painter.drawFlat(BLOBS, body.pointAround(angle, shockRadius * (0.3 + 0.7 * scene.hash(1242, i)), body.y() + 0.07),
                    targetSize * 0.35, angle, argb(i % 3 == 0 ? DARK : MAGENTA, 0.85 * opacity), i % 3 != 0);
        }
    }

    private static void drawTowers(Scene scene, Painter painter, Body body, double t, double targetSize, double[] groundPos) {
        double sinceTowers = t - TOWERS;
        double opacity = 1 - smooth((t - TOWERS_END + 0.25) / 0.35);
        double pulledRatio = 1 - 0.25 * smooth(t - DRAWN);
        painter.drawFlat(DISC, groundPos, targetSize * 2.4 * easeOut(sinceTowers / 0.3), 0, argb(DARK, 0.75 * opacity), false);
        for (int i = 0; i < 7; i++) {
            double[] base = body.pointAround(scene.getSliceAngle(i, 0.4, 1231, 7),
                    targetSize * (0.7 + 0.8 * scene.hash(1232, i)) * pulledRatio, body.y());
            double height = targetSize * (2.0 + 1.6 * scene.hash(1233, i)) * easeOut((sinceTowers - 0.05 * i) / 0.3);
            double halfWidth = targetSize * (0.25 + 0.15 * scene.hash(1234, i));
            painter.drawPillar(SOLID, base, halfWidth, height, argb(VIOLET, 0.85 * opacity), false);
            painter.drawPillar(STREAK, base, halfWidth * 1.2, height, argb(i % 3 == 2 ? PURPLE : MAGENTA, 0.95 * opacity), true);
            painter.drawPillar(STREAK, base, halfWidth * 0.45, height * 0.9, argb(PINKISH, 0.7 * opacity), true);
        }

        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 3, targetSize * 3, 26, sinceTowers, 1.2, BLOBS, targetSize * 0.14,
                new int[]{DARK, 0x3A1050}, false, 1235);
        painter.drawLightOn(body, 0.4, targetSize * 0.8, MAGENTA, 0.35 * opacity);
    }
}
