package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldQuake extends MoveQuake {
    private static final int DUST = 0x9C9250;
    private static final int DARK_DUST = 0x625A2C;
    private static final int ROCK_COLOUR = 0xFF8A7A48;
    private static final int PINK = 0xFF3C9C;
    private static final int GOLD = 0xFFD070;
    private static final int[] DUST_COLOURS = {DUST, DARK_DUST};

    OldQuake() {
        super(userShot(0, WAVE_AT, createPose(-6, 1.25, 0.3, 0.5, 60), createPose(-4, 1.15, 0.3, 0.5, 60)),
                userShot(WAVE_AT, ARRIVES, createPose(62, 1.4, 0.15, 0.25, 62, 0.45), createPose(58, 1.5, 0.15, 0.25, 62, 0.65)),
                targetShot(ARRIVES, BLAST, createPose(25, 3.8, 0.6, 0.8, 60), createPose(22, 3.5, 0.55, 0.9, 60)),
                targetShot(BLAST, SHOCKWAVE, createPose(14, 2.9, 0.3, 1.2, 62), createPose(10, 3.4, 0.4, 1.4, 62)),
                targetShot(SHOCKWAVE, 7.0, createPose(-95, 2.5, 3.9, 0, 64), createPose(-100, 2.9, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t >= STAMP) drawStamp(scene, painter, t);
        if (t >= WAVE_AT && t < PILLARS + 0.4) drawWave(scene, painter, scene.getTarget(), t);
    }

    private static void drawStamp(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double sinceStamp = t - STAMP;
        double raysOpacity = fadeInOut(t, STAMP - 0.1, STAMP + 0.4, 0.02, 0.2);
        Body user = scene.user;
        drawBurst(scene, painter, user.feet(userSize * 0.08), userSize * 1.6, -userSize * 0.2, 24, sinceStamp, 1.6, PUFF, userSize * 0.16,
                DUST_COLOURS, false, 901);
        drawBillows(scene, painter, user, userSize, sinceStamp, 905);
        if (raysOpacity > 0) {
            for (int i = 0; i < 6; i++) {
                double angle = scene.getSliceAngle(i, 0.5, 991, 6);
                double[] streakStart = user.pointAround(angle, user.width() * 0.6, user.y() + userSize * 0.1);
                double[] streakEnd = add(streakStart, new double[]{Math.cos(angle) * userSize * 0.5, userSize * 1.1,
                        Math.sin(angle) * userSize * 0.5});
                painter.drawRibbon(STREAK, streakStart, streakEnd, userSize * 0.025,
                        argb(i % 2 == 0 ? WHITE : GOLD, 0.9 * raysOpacity * painter.getNearFade(lerp(streakStart, streakEnd, 0.5))), true);
            }
        }

        painter.drawFlat(SHOCK, user.feet(0.05), userSize * (0.4 + 1.1 * easeOut(sinceStamp / 0.7)), 0,
                argb(DUST, 0.7 * (1 - sinceStamp / 0.7)), true);
        if (sinceStamp >= 1.0) return;
        for (int i = 0; i < 10; i++) {
            double y = userSize * (1.2 + 0.8 * scene.hash(904, i)) * sinceStamp - 0.5 * userSize * 4 * sinceStamp * sinceStamp;
            double halfSize = userSize * (0.05 + 0.04 * scene.hash(905, i));
            if (y >= 0 || sinceStamp <= 0.3) {
                painter.drawBlock(ROCK, user.pointAround(scene.randomAngle(902, i),
                        user.width() * 0.5 + userSize * (0.2 + 0.25 * scene.hash(903, i)) * sinceStamp,
                        user.y() + Math.max(0, y) + halfSize), halfSize, halfSize, halfSize, sinceStamp * 3 + i, sinceStamp * 2,
                        ROCK_COLOUR);
            }
        }
    }

    private static void drawWave(Scene scene, Painter painter, Body body, double t) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double waveProgress = smooth((t - WAVE_AT) / (ARRIVES - WAVE_AT));
        double[] from = scene.getPosInFront(0, 0.2, 0), to = body.feet();
        from[1] = scene.user.y();
        int rockCount = (int) Math.max(4, lengthOf(sub(to, from)) / Math.max(0.6, Math.min(userSize, targetSize) * 0.35));
        for (int i = 0; i < rockCount; i++) {
            double waveShare = (i + 0.5) / rockCount;
            double behindFront = waveProgress - waveShare;
            if (behindFront < 0 || behindFront > 0.35) continue;

            double rise = behindFront < 0.08 ? behindFront / 0.08 : 1 - (behindFront - 0.08) / 0.27;
            double size = Math.min(lerp(userSize * 0.12, targetSize * 0.3, waveShare), userSize * 0.12 + scene.distance * 0.03);
            double[] pos = add(add(lerp(from, to, waveShare), mul(scene.sideways, (scene.hash(911, i) - 0.5) * size * 2)),
                    up(size * (rise * 1.4 - 0.4)));
            painter.drawBlock(ROCK, pos, size, size * (0.8 + 0.6 * rise), size, i * 0.7, 0.3 * (scene.hash(912, i) - 0.5), ROCK_COLOUR);
            if (rise > 0.5) painter.drawSprite(PUFF, add(pos, up(size)), size * 1.4, argb(DUST, 0.6 * rise), false);
            if (rise > 0.6) {
                painter.drawPillar(STREAK, new double[]{pos[0], scene.user.y(), pos[2]}, size * 0.4, size * 2.4,
                        argb(PINK, 0.5 * toQuarters(rise)), true);
            }
        }
    }

    private static void drawBillows(Scene scene, Painter painter, Body body, double bodySize, double since, long salt) {
        double opacity = toQuarters(1 - smooth((since - 0.8) / 0.8));
        if (since < 0 || since > 1.7) return;
        for (int i = 0; i < 14; i++) {
            double angle = scene.getSliceAngle(i, 0.5, salt, 14);
            double size = bodySize * (0.35 + 0.35 * easeOut(since / 0.8)) * (0.8 + 0.4 * scene.hash(salt + 2, i));
            painter.drawTurned(PUFF, body.pointAround(angle, body.width() * 0.5
                    + bodySize * (0.3 + 1.5 * easeOut(since / 1.4)) * (0.8 + 0.4 * scene.hash(salt + 1, i)), body.y() + size * 0.55), size,
                    angle + since * 0.8, argb(i % 3 == 0 ? DARK_DUST : DUST, 0.9 * opacity), false);
        }
        for (int i = 0; i < 6; i++) {
            double angle = scene.randomAngle(salt + 4, i);
            double height = bodySize * (0.3 + 1.1 * easeOut(since / 1.2)) * (0.6 + 0.6 * scene.hash(salt + 3, i));
            painter.drawTurned(PUFF, add(body.feet(height), mul(mul(getDirection(angle, 0), bodySize), 0.4)),
                    bodySize * (0.4 + 0.3 * easeOut(since)), angle - since, argb(DUST_COLOURS[i % 2], 0.85 * opacity), false);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double heapOpacity = fadeInOut(t, ARRIVES, SHOCKWAVE, 0.15, 0.4);
        double sinceBlast = t - BLAST;
        double sinceShock = t - SHOCKWAVE;
        double[] groundPos = body.feet(0.05);
        painter.drawFlat(CRACK, groundPos, targetSize * (0.8 + 0.8 * easeOut((t - ARRIVES) / 0.6)), 0.7,
                argb(PINK, 0.85 * heapOpacity), true);
        if (heapOpacity > 0) {
            for (int i = 0; i < 9; i++) {
                double angle = scene.getSliceAngle(i, 0.4, 921, 9);
                double distance = targetSize * (0.6 + 0.5 * scene.hash(922, i));
                double growth = easeOut((t - PILLARS) / 0.25);
                double halfHeight = targetSize * (0.25 + (0.5 + 0.6 * scene.hash(923, i)) * growth);
                double halfWidth = targetSize * (0.18 + 0.08 * scene.hash(924, i));
                painter.drawBlock(ROCK, body.pointAround(angle, distance, body.y() + halfHeight - targetSize * 0.1), halfWidth, halfHeight,
                        halfWidth, angle, 0.25 * (scene.hash(925, i) - 0.5), ROCK_COLOUR);
                if (growth > 0) {
                    painter.drawPillar(STREAK, body.pointAround(angle, distance, body.y()), halfWidth * 0.6, halfHeight * 2.2,
                            argb(PINK, 0.55 * heapOpacity), true);
                }
            }
        }

        painter.drawLightOn(body, 0.2, targetSize * 0.7, PINK, 0.5 * heapOpacity);
        drawBillows(scene, painter, body, targetSize, t - PILLARS, 961);
        if (sinceBlast >= 0) {
            painter.drawLightOn(body, 0.4, targetSize * 1.3, GOLD, getFlashStrength(sinceBlast, 0.06, 0.35));
            for (int k = 0; k < 4; k++) drawBlast(scene, painter, body, targetSize, t - BLAST_TIMES[k], k);
            drawRising(scene, painter, body.feet(), targetSize * 1.6, targetSize * 2.5, 16, 1.0, t, BLAST, SHOCKWAVE, SPARK,
                    targetSize * 0.04, new int[]{0xFFA030, GOLD}, 971);
        }

        drawOldShock(scene, painter, sinceShock, DUST, GOLD, 3.8);
        if (!scene.isHit || sinceShock < 0) return;

        double shockRadius = targetSize * (0.6 + 3.6 * easeOut(sinceShock / 1.1));
        double opacity = toQuarters(1 - smooth((sinceShock - 0.9) / 0.6));
        if (opacity > 0) {
            for (int i = 0; i < 26; i++) {
                double angle = scene.getSliceAngle(i, 1, 951, 26);
                painter.drawTurned(PUFF, body.pointAround(angle, shockRadius, body.y() + targetSize * 0.15), targetSize * 0.35, angle,
                        argb(DUST_COLOURS[i % 2], 0.8 * opacity), false);
            }
        }
        painter.drawFlat(DISC, groundPos, shockRadius * 0.4, 0, argb(0x3A2A18, 0.5 * opacity), false);
    }

    private static void drawBlast(Scene scene, Painter painter, Body body, double targetSize, double since, int blastIndex) {
        if (since < 0 || since > 1.6) return;
        for (int i = 0; i < 5; i++) {
            double angle = scene.randomAngle(931 + blastIndex, i);
            double speed = targetSize * (1.6 + 1.2 * scene.hash(932 + blastIndex, i));
            double halfSize = targetSize * (0.14 + 0.1 * scene.hash(934 + blastIndex, i));
            double y = targetSize * (3 + 2 * scene.hash(933 + blastIndex, i)) * since - 0.5 * targetSize * 7 * since * since;
            if (y >= -0.2 || since <= 0.3) {
                painter.drawBlock(ROCK, new double[]{body.x() + Math.cos(angle) * speed * since, body.y() + Math.max(0, y) + halfSize,
                        body.z() + Math.sin(angle) * speed * since}, halfSize, halfSize, halfSize, since * 3 + i, since * 2, 0xFF5A4038);
            }
        }
        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 2.4, -targetSize * 0.3, 8, since, 1.4, PUFF, targetSize * 0.4,
                DUST_COLOURS, false, 941 + blastIndex);
    }
}
