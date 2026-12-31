package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldSteelspike extends MoveSteelspike {
    private static final int[] GLITTER = {WHITE, 0xFFF0A0, WHITE, 0xFFE070, 0xC8FFF0};
    private static final int[] SPIKE_TINTS = {UNTINTED, 0xFFD8DCE6, 0xFF9098A8};

    OldSteelspike() {
        super(userShot(0, FEET, createPose(0, 1.6, 0.35, 0.55, 58), createPose(0, 1.5, 0.36, 0.56, 58)),
                userShot(FEET, LINE, createPose(-40, 1.5, 0.12, 0.3, 62), createPose(-44, 1.6, 0.12, 0.3, 62)),
                userShot(LINE, CROSS, createPose(-28, 1.2, 0.12, 0.15, 64, 0.55), createPose(-24, 1.2, 0.12, 0.15, 64, 0.75)),
                targetShot(CROSS, SHOCKWAVE, createPose(15, 2.9, 0.3, 0.9, 62), createPose(10, 3.3, 0.35, 1.1, 62)),
                targetShot(SHOCKWAVE, 6.0, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double auraOpacity = fadeInOut(t, AURA, LINE, 0.15, 0.4);
        double bodySize = Math.max(scene.user.height(), scene.user.width());
        Body user = scene.user;
        painter.drawSprite(BUBBLE | STILL, user.atHeight(0.5), bodySize * 0.7, argb(0x9CEBD0, 0.35 * auraOpacity), true);
        for (int i = 0; i < 16 && auraOpacity > 0; i++) {
            double age = getLifeProgress(t, AURA + (LINE - AURA - 0.3) * scene.hash(1104, i), 0.3);
            double radius = bodySize * (0.5 + 0.6 * age);
            double[] direction = getDirection(scene.randomAngle(1105, i), (scene.hash(1106, i) - 0.4) * 1.6);
            double[] streakStart = add(user.atHeight(0.5), mul(direction, radius));
            if (age >= 0) {
                painter.drawRibbon(STREAK, streakStart, add(user.atHeight(0.5), mul(direction, radius + userSize * 0.35)), userSize * 0.008,
                        white(0.8 * auraOpacity * painter.getNearFade(streakStart)), true);
            }
        }

        for (int i = 0; i < 18 && auraOpacity > 0; i++) {
            double age = getLifeProgress(t, (LINE - 0.35) * scene.hash(1101, i), 0.35);
            double radius = bodySize * 0.68;
            double[] direction = getDirection(scene.randomAngle(1102, i), (scene.hash(1103, i) - 0.3) * 2);
            double[] pos = {user.x() + direction[0] * radius, user.y() + user.height() * 0.5 + direction[1] * radius * 0.9,
                    user.z() + direction[2] * radius};
            if (age >= 0) {
                painter.drawTurned(FLASH, pos, userSize * 0.06 * (1 - Math.abs(age - 0.5) * 2), age * 3, argb(GLITTER[i % 5], 0.95), true);
            }
        }

        drawSpikes(scene, painter, user.feet(), user.width() * 0.55 + userSize * 0.1, user.width() * 0.55 + userSize * 0.55, 12,
                userSize * 0.4, t - FEET, LINE + 0.6 - FEET, 1101);
        if (t >= LINE && t < SHOCKWAVE) drawSpikeLine(scene, painter, scene.getTarget(), t);
    }

    private static void drawSpikeLine(Scene scene, Painter painter, Body body, double t) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double lineProgress = smooth((t - LINE) / (CROSS - LINE));
        double opacity = 1 - smooth((t - SHOCKWAVE + 0.3) / 0.3);
        double[] from = scene.getPosInFront(0, 0.3, 0), to = body.feet();
        from[1] = scene.user.y();
        int clusterCount = (int) Math.max(4, lengthOf(sub(to, from)) / Math.max(0.8, Math.min(userSize, targetSize) * 0.45));
        for (int i = 0; i < clusterCount; i++) {
            double lineShare = (i + 0.5) / clusterCount;
            double sinceRise = (lineProgress - lineShare) * (CROSS - LINE);
            if (sinceRise < 0) continue;
            double size = Math.min(lerp(userSize * 0.25, targetSize * 0.5, lineShare), userSize * 0.25 + scene.distance * 0.04)
                    * easeOut(sinceRise / 0.2) * opacity;
            double[] pos = add(lerp(from, to, lineShare), mul(scene.sideways, (scene.hash(1111, i) - 0.5) * size * 1.5));
            for (int j = 0; j < 3; j++) {
                long id = i * 3L + j;
                painter.phase = scene.hash(1115, id);
                painter.drawPillar(SPIKE, add(pos, new double[]{(scene.hash(1112, id) - 0.5) * size, 0,
                        (scene.hash(1113, id) - 0.5) * size}), size * 0.3, size * (0.8 + 0.7 * scene.hash(1114, id)),
                        SPIKE_TINTS[j], false);
            }
            painter.drawFlat(SPLAT | STILL, add(pos, up(0.04)), size * 0.9, scene.hash(1116, i) * 6, argb(GREY, 0.9 * opacity), false);
        }
    }

    private static void drawSpikes(Scene scene, Painter painter, double[] centre, double minRadius, double maxRadius, int count,
            double height, double since, double lifetime, long salt) {
        double opacity = 1 - smooth((since - lifetime + 0.35) / 0.35);
        if (since >= 0 && since <= lifetime) {
            for (int i = 0; i < count; i++) {
                double angle = scene.getSliceAngle(i, 0.4, salt, count);
                double growth = easeOut((since - 0.04 * (i % 4)) / 0.2);
                if (growth <= 0) continue;
                double[] base = pointAround(centre, angle, lerp(minRadius, maxRadius, scene.hash(salt + 1, i)), centre[1]);
                painter.phase = scene.hash(salt + 3, i);
                painter.drawPillar(SPIKE, base, height * 0.22, height * (0.6 + 0.6 * scene.hash(salt + 2, i)) * growth * opacity,
                        SPIKE_TINTS[i % 3], false);
                painter.drawFlat(SPLAT | STILL, add(base, up(0.04)), height * 0.3 * growth, angle * 3, argb(GREY, 0.9 * opacity), false);
            }
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double opacity = 1 - smooth((t - SHOCKWAVE + 0.2) / 0.35);
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        if (t >= CROSS && opacity > 0) {
            double growth = easeOut((t - CROSS) / 0.25);
            double secondGrowth = easeOut((t - GREAT_SPIKES) / 0.25);
            for (int k = 0; k < 2; k++) {
                double sideSign = k == 0 ? 1 : -1;
                double[] base = add(groundPos, mul(scene.sideways, sideSign * targetSize * 0.3));
                double[] tip = add(add(groundPos, mul(scene.sideways, -sideSign * targetSize * 1.3)),
                        up(targetSize * (2.2 + 1.2 * secondGrowth) * growth));
                double[] acrossAxis = normalise(cross(normalise(sub(tip, base)), sub(painter.cameraPos, base)));
                painter.drawPlane(SPIKE, lerp(base, tip, 0.5), mul(acrossAxis, targetSize * (0.6 + 0.3 * secondGrowth)),
                        mul(sub(tip, base), 0.5), argb(SPIKE_TINTS[k], opacity), false);
            }
            drawSpikes(scene, painter, body.feet(), targetSize * 0.6, targetSize * 1.6, 14, targetSize * 0.9, t - GREAT_SPIKES,
                    SHOCKWAVE - GREAT_SPIKES, 1121);
            painter.drawLightOn(body, 0.4, targetSize, WHITE, getFlashStrength(t - CROSS, 0.06, 0.3));
            painter.drawLightOn(body, 0.5, targetSize * 1.3, WHITE, getFlashStrength(t - GREAT_SPIKES, 0.06, 0.35));
            drawRising(scene, painter, body.feet(), targetSize * 1.6, targetSize * 3.5, 20, 0.6, t, GREAT_SPIKES, SHOCKWAVE, STREAK,
                    targetSize * 0.12, new int[]{WHITE, 0xE0E8FF}, 1131);
        }

        drawOldShock(scene, painter, sinceShock, BLUEISH, WHITE, 3.6);
        double shockRadius = targetSize * (0.8 + 3.2 * easeOut(sinceShock));
        double ringOpacity = 1 - smooth((sinceShock - 0.8) / 0.4);
        if (!scene.isHit || sinceShock < 0) return;
        if (ringOpacity > 0) {
            for (int i = 0; i < 36; i++) {
                painter.phase = scene.hash(1144, i);
                painter.drawPillar(SPIKE, body.pointAround(scene.getSliceAngle(i, 0.5, 1141, 36),
                        shockRadius * (0.92 + 0.12 * scene.hash(1142, i)), body.y()), targetSize * 0.13,
                        targetSize * (0.35 + 0.3 * scene.hash(1143, i)) * ringOpacity, SPIKE_TINTS[i % 3], false);
            }
        }
        painter.drawFlat(DISC, groundPos, shockRadius * 0.3, 0, argb(DARKSTEEL, 0.25 * toQuarters(ringOpacity)), true);
    }
}
