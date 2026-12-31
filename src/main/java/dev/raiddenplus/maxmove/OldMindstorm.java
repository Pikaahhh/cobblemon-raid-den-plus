package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldMindstorm extends MoveMindstorm {
    OldMindstorm() {
        super(userShot(0, SHOT, createPose(0, 1.05, 0.7, 0.72, 58), createPose(0, 1.2, 0.68, 0.72, 58)),
                userShot(SHOT, DOWN, createPose(35, 1.4, 0.5, 1.0, 66, 0.12), createPose(40, 1.5, 0.5, 1.4, 66, 0.2)),
                targetShot(DOWN, BEAMS, createPose(25, 4.0, 1.2, 1.0, 62), createPose(20, 3.6, 0.9, 0.8, 62)),
                targetShot(BEAMS, SHOCKWAVE, createPose(14, 2.8, 0.15, 1.4, 66), createPose(10, 3.1, 0.2, 2.0, 66)),
                targetShot(SHOCKWAVE, 6.1, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double vortexOpacity = fadeInOut(t, CHARGE, SHOT + 0.1, 0.25, 0.15);
        double circleOpacity = fadeInOut(t, CIRCLE, SHOT + 0.3, 0.15, 0.25);
        double[] headPos = scene.getMoveStart(0.2);
        double radius = userSize * (0.12 + 0.1 * smooth(t / SHOT));
        double sparkleStrength = fadeInOut(t, CHARGE, CIRCLE + 0.1, 0.1, 0.1) * painter.getNearFade(headPos);
        painter.drawPlane(VORTEX, headPos, scene.getUprightAxes(radius, -t * 4), argb(0x4A1048, 0.85 * vortexOpacity), false);
        painter.drawPlane(PSYCHIC, headPos, scene.getUprightAxes(radius * 1.3, 0), argb(PINK, 0.25 * vortexOpacity), true);
        painter.drawTurned(FLASH, headPos, painter.limitGlowSize(headPos, userSize * 0.14), t * 2,
                white(toQuarters(sparkleStrength)), true);
        if (circleOpacity > 0) {
            double[][] axes = scene.getUprightAxes(Math.max(scene.user.width() * 0.55, userSize * 0.3) * easeOut((t - CIRCLE) / 0.3),
                    t * 3);
            painter.drawPlane(RING, headPos, axes, argb(PALE, 0.7 * circleOpacity), true);
            painter.drawPlane(RING, headPos, mul(axes[0], 1.12), mul(axes[1], 1.12), argb(HOT_PINK, 0.6 * circleOpacity), true);
            drawBurst(scene, painter, headPos, userSize * 1.2, 0, 12, t - CIRCLE, 0.8, SPARK, userSize * 0.025, RAINBOW, true, 1501);
        }
        if (t > BEAMS) return;
        for (int i = 0; i < 8; i++) if (t >= SHOT + 0.07 * i) drawRing(scene, painter, scene.getTarget(), t, headPos, i);
    }

    private static void drawRing(Scene scene, Painter painter, Body body, double t, double[] headPos, int i) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double launchTime = SHOT + 0.07 * i;
        double landTime = DOWN + 0.08 * i + 0.25;
        double progress = smooth((t - launchTime) / (landTime - launchTime));
        double earlierProgress = Math.min(progress, 0.98);
        double opacity = toQuarters(t <= landTime ? 1 : 1 - smooth((t - BEAMS + 0.4) / 0.4));
        double radius = lerp(userSize * 0.5, targetSize * (1.6 - 0.05 * i), progress);
        double[] arcTop = add(lerp(headPos, body.atHeight(0.5), 0.6), up(Math.max(userSize, targetSize) * 2.5));
        double[] landingPos = body.feet(targetSize * (0.8 + 0.35 * i));
        double[] pos = getCurvePoint(headPos, arcTop, landingPos, progress);
        double[] direction = normalise(sub(getCurvePoint(headPos, arcTop, landingPos, earlierProgress + 0.02),
                getCurvePoint(headPos, arcTop, landingPos, earlierProgress)));
        double[] acrossAxis = normalise(cross(direction, up(1)));
        double[] upAxis = normalise(cross(acrossAxis, direction));
        painter.drawPlane(RING, pos, mul(acrossAxis, radius), mul(upAxis, radius), argb(i % 2 == 0 ? PINK : HOT_PINK, 0.8 * opacity), true);
        painter.drawPlane(PSYCHIC, pos, mul(acrossAxis, radius * 0.8), mul(upAxis, radius * 0.8),
                argb(PALE, (t <= landTime ? 0.35 : 0.2) * opacity), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double ringOpacity = fadeInOut(t, RINGS_LAND, SHOCKWAVE, 0.3, 0.3);
        double growth = easeOut((t - RINGS_LAND) / 0.6);
        double sinceBeams = t - BEAMS;
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        if (ringOpacity > 0) {
            for (int k = 0; k < 5; k++) {
                painter.phase = 0.25 * k;
                painter.drawFlat(PSYCHIC, body.feet(0.05, 0.01 * k), targetSize * (1.1 + 0.22 * k) * growth, t * (k % 2 == 0 ? 1 : -1),
                        argb(RAINBOW[k], 0.85 * ringOpacity), false);
            }
            painter.drawFlat(DISC, groundPos, targetSize * growth, 0, argb(PINK, 0.2 * ringOpacity), true);
            drawRising(scene, painter, groundPos, targetSize * 1.9, targetSize * 1.6, 26, 0.8, t, RINGS_LAND, SHOCKWAVE, SPARK,
                    targetSize * 0.05, new int[]{WHITE, CYAN, PALE}, 1511);
        }

        if (sinceBeams >= 0 && sinceShock < 0.3) {
            double beamOpacity = 1 - smooth((sinceShock + 0.05) / 0.3);
            painter.drawLightOn(body, 0.4, targetSize * 1.2, PALE, getFlashStrength(sinceBeams, 0.06, 0.35));
            for (int i = 0; i < 16; i++) {
                painter.drawPillar(STREAK, body.pointAround(scene.randomAngle(1521, i), targetSize * (0.2 + 1.3 * scene.hash(1522, i)),
                        body.y()), targetSize * (0.12 + 0.1 * scene.hash(1523, i)),
                        targetSize * (3 + 3 * scene.hash(1524, i)) * easeOut((sinceBeams - 0.04 * (i % 5)) / 0.3),
                        argb(RAINBOW[i % 5], 0.75 * beamOpacity), true);
            }
            painter.drawPillar(BEAM, groundPos, targetSize * 0.7, targetSize * 6 * easeOut(sinceBeams / 0.3),
                    argb(0x6CF8C8, 0.6 * beamOpacity), true);
        }

        drawOldShock(scene, painter, sinceShock, PINK, CYAN, 3.6);
        double shockRadius = targetSize * (0.6 + 3.4 * easeOut(sinceShock));
        double opacity = toQuarters(1 - smooth((sinceShock - 0.8) / 0.5));
        if (!scene.isHit || sinceShock < 0) return;
        painter.drawFlat(DISC, groundPos, shockRadius, 0, argb(PINK, 0.3 * opacity), true);
        for (int k = 0; k < 3; k++) {
            painter.drawFlat(PSYCHIC, body.feet(0.05, 0.02 * k), shockRadius * (1 + 0.06 * k), 0,
                    argb(RAINBOW[k + 1], 0.8 * opacity), false);
        }
    }
}
