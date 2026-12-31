package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.*;

final class OldLightning extends MoveLightning {
    OldLightning() {
        super(userShot(0, CLOUD_AT, createPose(10, 1.5, 0.15, 0.5, 58), createPose(6, 1.3, 0.2, 0.55, 56)),
                targetShot(CLOUD_AT, STRIKE, createPose(28, 2.4, 0.2, 2.4, 62), createPose(22, 2.6, 0.25, 2.0, 62)),
                targetShot(STRIKE, SHOCKWAVE, createPose(14, 3.0, 0.5, 1.5, 60), createPose(8, 3.5, 0.6, 1.8, 62)),
                targetShot(SHOCKWAVE, 6.1, createPose(-95, 2.5, 3.9, 0, 64), createPose(-100, 2.9, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double auraOpacity = fadeInOut(t, 0, CLOUD_AT + 0.3, 0.2, 0.3);
        double roarStrength = fadeInOut(t, SHOUT, SHOUT + 0.5, 0.05, 0.4);
        Body user = scene.user;
        double[] headPos = scene.getMoveStart(0.05, 0.3);
        if (auraOpacity > 0) {
            drawOldGlow(painter, headPos, userSize * 0.3, YELLOW, 0.6 * auraOpacity);
            drawCrackle(scene, painter, user, t, 5, userSize * 0.09, auraOpacity, 201, WHITE, YELLOW);
            drawRising(scene, painter, user.feet(), user.width() * 0.7, user.height(), 24, 0.6, t, 0, CLOUD_AT, GLOW, 0.035 * userSize,
                    SPARKS, 202);
        }
        double roarProgress = easeOut((t - SHOUT) / 0.5);
        painter.drawSprite(RING, headPos, painter.limitGlowSize(headPos, userSize * (0.3 + 0.7 * roarProgress)),
                argb(YELLOW, 0.8 * roarStrength * painter.getNearFade(headPos)), true);
        painter.drawFlat(SHOCK, user.feet(0.05), userSize * (0.4 + 0.9 * roarProgress), 0, argb(YELLOW, 0.6 * roarStrength), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double cloudOpacity = fadeInOut(t, CLOUD_AT, STRIKE + 0.9, 0.4, 0.5);
        double[] skyPos = body.feet(targetSize * 3.4);
        double[] groundPos = body.feet(0.05);
        if (cloudOpacity > 0) {
            double cloudProgress = smooth(t - CLOUD_AT);
            for (int i = 0; i < 18; i++) {
                double angle = 2 * Math.PI * i / 18 + t * 0.6;
                double distance = targetSize * (0.4 + 0.9 * scene.hash(211, i)) * (1.6 - 0.6 * cloudProgress);
                painter.phase = scene.hash(214, i);
                painter.drawTurned(CLOUD, pointAround(skyPos, angle, distance, skyPos[1] + targetSize * 0.2 * (scene.hash(212, i) - 0.5)),
                        targetSize * (0.45 + 0.25 * scene.hash(213, i)), angle,
                        argb(i % 3 == 0 ? 0xA8A6B0 : 0x7C7A86, 0.92 * cloudOpacity), false);
            }
            painter.drawFlat(RING, add(skyPos, up(-targetSize * 0.25)), targetSize * 0.75 * cloudProgress, t * 0.6,
                    argb(0x2A2418, 0.8 * fadeInOut(t, CLOUD_AT + 0.3, BOLT_AT, 0.3, 0.2)), false);
            painter.drawLight(skyPos, targetSize * 0.7 * cloudProgress, YELLOW,
                    cloudOpacity * (0.6 + 0.4 * ((int) Math.floor(t * 10) % 2)) * 0.9);
            for (int i = 0; i < 4; i++) {
                double[] boltStart = pointAround(skyPos, scene.randomAngle(214, (int) Math.floor(t / 0.08) * 7L + i), targetSize * 0.8,
                        skyPos[1]);
                painter.drawRibbon(BOLT, boltStart, lerp(boltStart, skyPos, 0.7), targetSize * 0.06,
                        argb(YELLOW, 0.9 * cloudOpacity), true);
            }
        }

        double windOpacity = fadeInOut(t, WIND_AT, BOLT_AT + 0.4, 0.05, 0.3);
        double windProgress = easeOut((t - WIND_AT) / 0.5);
        if (windOpacity > 0) {
            for (int i = 0; i < 10; i++) {
                double angle = scene.getSliceAngle(i, 0.3, 215, 10);
                double[] base = body.pointAround(angle, targetSize * (0.5 + windProgress), body.y() + 0.05);
                double[] tip = {base[0] + Math.cos(angle) * targetSize * 0.35, body.y() + targetSize * (0.8 - 0.5 * windProgress),
                        base[2] + Math.sin(angle) * targetSize * 0.35};
                painter.drawRibbon(STREAK, base, tip, targetSize * 0.08, white(0.7 * windOpacity), true);
            }
        }

        double warningOpacity = fadeInOut(t, BOLT_AT - 0.1, STRIKE, 0.05, 0.05);
        double boltOpacity = fadeInOut(t, BOLT_AT, SHOCKWAVE + 0.3, 0.02, 0.4);
        painter.drawRibbon(STREAK, skyPos, groundPos, targetSize * 0.05, white(0.8 * warningOpacity), true);
        painter.drawFlat(RING, body.feet(targetSize * 1.1), targetSize * 0.45, t * 3, argb(YELLOW, 0.85 * warningOpacity), true);
        painter.drawLight(groundPos, targetSize * 0.85 * easeOut((t - BOLT_AT) / 0.25), YELLOW,
                0.9 * fadeInOut(t, BOLT_AT, STRIKE + 0.1, 0.02, 0.1));
        if (boltOpacity > 0) {
            boolean isStriking = t >= STRIKE;
            for (int i = 0; i < (isStriking ? 5 : 2); i++) {
                long id = (int) Math.floor(t / 0.06) * 5L + i;
                double jitterX = (scene.hash(221, id) - 0.5) * targetSize * 0.5;
                double jitterZ = (scene.hash(222, id) - 0.5) * targetSize * 0.5;
                double[] boltMiddle = {body.x() - jitterZ * 0.8, body.y() + targetSize * 1.6, body.z() + jitterX * 0.8};
                double widthShare = i == 0 ? 0.16 : 0.08;
                int strikeScale = isStriking ? 2 : 1;
                double boltWidth = targetSize * widthShare * strikeScale;
                painter.phase = 0.5 * i;
                painter.drawRibbon(BOLT, add(skyPos, new double[]{jitterX, 0, jitterZ}), boltMiddle, boltWidth,
                        argb(i == 0 ? WHITE : YELLOW, boltOpacity), true);
                painter.drawRibbon(BOLT, boltMiddle, groundPos, boltWidth, argb(i == 0 ? WHITE : YELLOW, boltOpacity), true);
            }
            if (isStriking) {
                painter.drawPillar(STREAK, groundPos, targetSize * 0.5, targetSize * 3.6, argb(YELLOW, 0.7 * boltOpacity), true);
            }
        }

        if (t >= BOLT_AT) painter.drawLightOn(body, 0.3, targetSize * 0.9, PALE, 1 - (t - BOLT_AT) / 0.4);
        double sinceStrike = t - STRIKE;
        double crackOpacity = fadeInOut(t, STRIKE, SHOCKWAVE + 0.6, 0.1, 0.5);
        if (sinceStrike >= 0) {
            painter.drawLightOn(body, 0.4, targetSize * 1.3, WHITE, getFlashStrength(sinceStrike, 0.06, 0.35));
            painter.drawFlat(CRACK, groundPos, targetSize * (0.6 + 1.2 * easeOut(sinceStrike / 0.4)), 1.1,
                    argb(YELLOW, 0.75 * crackOpacity), true);
            drawRays(scene, painter, body.atHeight(0.2), targetSize, sinceStrike, fadeInOut(t, STRIKE, STRIKE + 0.5, 0.02, 0.3), 10, 55, 2,
                    YELLOW, ORANGE, 225);
            drawRocks(scene, painter, body, sinceStrike, targetSize, 14, 0.09, 1.0, 0xFF3E3C44, 141);
            drawBurst(scene, painter, body.atHeight(0.2), targetSize * 3, targetSize * 5, 26, sinceStrike, 1.2, SHARD, targetSize * 0.1,
                    new int[]{YELLOW, PALE}, true, 231);
            drawCrackle(scene, painter, body, t, 10, targetSize * 0.08, crackOpacity, 232, WHITE, YELLOW);
        }

        drawOldShock(scene, painter, t - SHOCKWAVE, YELLOW, PALE, 3.8);
        double sinceShock = t - SHOCKWAVE;
        double shockRadius = targetSize * (0.6 + 3.6 * easeOut(sinceShock));
        double sparksOpacity = 1 - smooth((sinceShock - 0.8) / 0.5);
        if (scene.isHit && sinceShock >= 0 && sparksOpacity > 0) {
            for (int i = 0; i < 14; i++) {
                double angle = scene.getSliceAngle(i, 1, 241, (int) Math.floor(t / 0.07) * 14L + i, 14);
                double[] boltStart = {body.x() + Math.cos(angle) * shockRadius * 0.3, body.y() + 0.08,
                        body.z() + Math.sin(angle) * shockRadius * 0.3};
                painter.phase = scene.hash(136, i);
                painter.drawRibbon(BOLT, boltStart, body.pointAround(angle + 0.15, shockRadius, body.y() + 0.08), targetSize * 0.07,
                        argb(i % 2 == 0 ? YELLOW : PALE, 0.9 * toQuarters(sparksOpacity)), true);
            }
        }
    }
}
