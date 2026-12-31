package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldShock;

final class OldAirstream extends MoveAirstream {
    private static final int PALE = 0xDCEEFF;
    private static final int SKY = 0x9CCCFF;
    private static final int DUST = 0x8C8A92;
    private static final int NAVY = 0x1C3470;
    private static final int CYAN = 0x7CE4FF;

    OldAirstream() {
        super(userShot(0, LET_GO, createPose(4, 1.6, 0.4, 0.6, 58), createPose(2, 1.45, 0.42, 0.62, 58)),
                userShot(LET_GO, 1.55, createPose(128, 1.3, 0.45, 0.4, 62, 0.45), createPose(134, 1.4, 0.5, 0.35, 62, 0.6)),
                targetShot(1.55, STORM, createPose(30, 3.6, 0.25, 0.6, 60), createPose(34, 3.4, 0.25, 0.6, 60)),
                targetShot(STORM, SHOCKWAVE, createPose(62, 2.7, 0.3, 0.8, 62), createPose(70, 3.0, 0.35, 0.9, 62)),
                targetShot(SHOCKWAVE, 6.4, createPose(-95, 2.4, 3.9, 0, 64), createPose(-100, 2.8, 4.3, 0, 64)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double spiralStrength = fadeInOut(t, 0, LET_GO + 0.25, 0.2, 0.25);
        double radius = userSize * (0.25 + 0.3 * smooth(t / LET_GO));
        double[] front = scene.getMoveStart(0.2, 0.5);
        painter.drawPlane(SWIRL, front, scene.getUprightAxes(radius, -t * 5), white(0.85 * spiralStrength), true);
        painter.drawPlane(RING, front, scene.getUprightAxes(radius * 1.15, 0), argb(SKY, 0.6 * spiralStrength), true);
        if (spiralStrength > 0) {
            for (int i = 0; i < 6; i++) {
                double angle = t * 4 + i * Math.PI / 3;
                double armRadius = radius * (1.8 - 0.6 * ((t * 1.5 + i * 0.2) % 1));
                double[] innerOffset = add(mul(scene.sideways, Math.cos(angle + 0.9) * armRadius * 0.8),
                        up(Math.sin(angle + 0.9) * armRadius * 0.8));
                painter.drawRibbon(WIND, scene.getUprightPoint(front, armRadius, angle), add(front, innerOffset), userSize * 0.05,
                        argb(PALE, 0.6 * spiralStrength), true);
            }
        }
        if (t >= LET_GO && t < BURST + 0.5) drawTunnel(scene, painter, t, front);
    }

    private static void drawTunnel(Scene scene, Painter painter, double t, double[] front) {
        Body body = scene.getTarget();
        double reach = smooth((t - LET_GO) / (STORM - LET_GO));
        double fade = 1 - smooth((t - BURST) / 0.5);
        double[] aimPos = body.atHeight(0.4);
        double[] headPos = lerp(front, aimPos, reach);
        double startRadius = scene.getUserSize() * 0.35;
        double endRadius = Math.max(startRadius, scene.getTargetSize(body) * 0.6);
        double headRadius = lerp(startRadius, endRadius, reach);
        double nearRadius = lerp(startRadius, endRadius, 0.2 * reach);
        int count = (int) Math.max(3, lengthOf(sub(headPos, front)) / (lerp(startRadius, headRadius, 0.5) * 0.5));
        for (int i = 0; i < count; i++) {
            double progress = (i + (t * 4) % 1) / count;
            int cell = i % 2 == 0 ? SWIRL : RING;
            int rgb = i % 3 == 0 ? SKY : WHITE;
            painter.drawPlane(cell, lerp(front, headPos, progress),
                    scene.getUprightAxes(lerp(startRadius, endRadius, progress * reach) * (0.7 + 0.5 * progress), t * 6 + i),
                    argb(rgb, 0.55 * fade), true);
        }

        for (int i = 0; i < 6; i++) {
            double angle = t * 8 + i * Math.PI / 3;
            painter.drawRibbon(STREAK, scene.getUprightPoint(lerp(front, headPos, 0.2), nearRadius, angle),
                    scene.getUprightPoint(headPos, headRadius, angle + 1.2), lerp(nearRadius, headRadius, 0.5) * 0.08,
                    argb(PALE, 0.5 * fade), true);
        }

        for (int i = 0; i < 20; i++) {
            double startProgress = (t * 1.4 + scene.hash(604, i)) % 1 * reach;
            double endProgress = Math.min(reach, startProgress + 0.25);
            double angle = scene.randomAngle(605, i) + t * 7;
            double fromRadius = lerp(startRadius, endRadius, startProgress) * (0.55 + 0.4 * scene.hash(606, i));
            double toRadius = lerp(startRadius, endRadius, endProgress) * (0.55 + 0.4 * scene.hash(606, i));
            if (endProgress - startProgress >= 0.03) {
                painter.drawRibbon(WIND, scene.getUprightPoint(lerp(front, aimPos, startProgress), fromRadius, angle),
                        scene.getUprightPoint(lerp(front, aimPos, endProgress), toRadius, angle + 1.3), (fromRadius + toRadius) * 0.14,
                        argb(i % 3 == 0 ? PALE : WHITE, 0.75 * fade), false);
            }
        }

        for (int i = 0; i < 16; i++) {
            double progress = scene.hash(601, i) * reach;
            double age = ((t - LET_GO) * 1.5 + scene.hash(602, i)) % 1;
            double width = lerp(startRadius, endRadius, progress);
            double[] pos = lerp(front, headPos, progress);
            pos[1] = Math.min(pos[1], scene.user.y()) + width * 0.5 * age + width * 0.2;
            pos = add(pos, mul(scene.sideways, (scene.hash(603, i) < 0.5 ? -1 : 1) * width * (0.8 + 0.6 * scene.hash(607, i))));
            painter.drawTurned(PUFF, pos, width * (0.5 + 0.4 * age), age * 3,
                    argb(i % 3 == 0 ? DARK : DUST, 0.85 * fade * (1 - age * 0.7)), false);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double stormStrength = fadeInOut(t, STORM, SHOCKWAVE, 0.2, 0.5);
        double sinceHit = t - BIG_HIT;
        double sinceShockwave = t - SHOCKWAVE;
        double[] feet = body.feet(0.05);
        if (stormStrength > 0) drawStorm(scene, painter, body, t, targetSize, stormStrength);
        if (sinceHit >= 0) {
            painter.drawLightOn(body, 0.4, targetSize * 1.1, WHITE, getFlashStrength(sinceHit, 0.06, 0.3));
            drawBurst(scene, painter, body.atHeight(0.4), targetSize * 3.4, targetSize * 2, 22, t - BURST, 1.2, PUFF, targetSize * 0.3,
                    new int[]{DUST, PALE}, false, 621);
            double ringProgress = sinceHit / 0.6;
            double progress = sinceHit / 0.5;
            painter.drawFlat(SHOCK, feet, targetSize * (0.5 + 2.0 * easeOut(ringProgress)), 0, white(0.7 * (1 - ringProgress)), true);
            if (progress < 1) {
                for (int i = 0; i < 12; i++) {
                    int slash = i / 6;
                    int piece = i % 6;
                    double angle = (slash == 0 ? 0.6 : 3.8) + progress * 2.4 - piece * 0.18;
                    double radius = targetSize * (1.2 + 0.2 * slash);
                    painter.drawRibbon(STREAK, scene.getUprightPoint(body.atHeight(0.45), radius, angle),
                            scene.getUprightPoint(body.atHeight(0.45), radius, angle - 0.18), targetSize * 0.07 * (1 - piece / 6.0),
                            argb(slash == 0 ? NAVY : CYAN, 0.9 * toQuarters(1 - progress)), slash == 1);
                }
            }
        }

        drawOldShock(scene, painter, sinceShockwave, SKY, WHITE, 3.6);
        double opacity = toQuarters(1 - smooth((sinceShockwave - 0.8) / 0.6));
        double spread = easeOut(sinceShockwave / 1.1);
        if (!scene.isHit || sinceShockwave < 0 || opacity <= 0) return;
        painter.drawFlat(RING, feet, targetSize * (0.4 + 1.6 * spread), 0, white(0.7 * opacity), true);
        for (int i = 0; i < 16; i++) {
            double angle = scene.getSliceAngle(i, 1, 631, 16);
            painter.drawTurned(PUFF, body.pointAround(angle, targetSize * (0.8 + (3.2 + 0.8 * scene.hash(632, i)) * spread),
                    body.y() + targetSize * (0.2 + 0.15 * scene.hash(633, i))), targetSize * 0.4, angle,
                    argb(i % 5 == 0 ? DARK : DUST, 0.85 * opacity), false);
        }
    }

    private static void drawStorm(Scene scene, Painter painter, Body body, double t, double targetSize, double alpha) {
        double radius = targetSize * 1.1;
        double[] axis = body.feet(radius * 0.8);
        for (int i = 0; i < 6; i++) {
            int cell = i % 2 == 0 ? SWIRL : RING;
            int rgb = i % 3 == 0 ? SKY : WHITE;
            painter.drawPlane(cell, add(axis, mul(scene.forward, ((i + (t * 4) % 1) / 6 - 0.5) * targetSize * 2.6)),
                    scene.getUprightAxes(radius * (0.9 + 0.2 * (i % 2)), t * 6 + i), argb(rgb, 0.55 * alpha), true);
        }

        for (int i = 0; i < 10; i++) {
            double progress = (t * 1.4 + scene.hash(613, i)) % 1 - 0.6;
            double angle = scene.randomAngle(614, i) + t * 7;
            double windRadius = radius * (0.6 + 0.4 * scene.hash(615, i));
            painter.drawRibbon(WIND, scene.getUprightPoint(add(axis, mul(scene.forward, progress * targetSize * 2.6)), windRadius, angle),
                    scene.getUprightPoint(add(axis, mul(scene.forward, (progress + 0.3) * targetSize * 2.6)), windRadius, angle + 1.3),
                    windRadius * 0.28, argb(i % 3 == 0 ? PALE : WHITE, 0.75 * alpha), false);
        }

        for (int i = 0; i < 14; i++) {
            double along = ((t * 0.6 + scene.hash(611, i)) % 1 * 2.6 - 1.0) * targetSize;
            double angle = -t * 5 + i;
            double sideways = radius * 0.8 + targetSize * 0.4 * scene.hash(612, i);
            double[] pos = add(add(body.feet(0.05), mul(scene.forward, along)), mul(scene.sideways, i % 2 == 0 ? sideways : -sideways));
            painter.drawTurned(PUFF, add(pos, up(targetSize * (0.15 + 0.25 * scene.hash(616, i)))), targetSize * 0.4, along * 2,
                    argb(i % 5 == 0 ? DARK : DUST, 0.85 * alpha), false);
            double[] offset = add(mul(scene.sideways, Math.cos(angle) * radius * 0.8), up(Math.sin(angle) * radius * 0.8));
            if (i % 2 == 0) {
                painter.drawTurned(SHARD, add(add(axis, mul(scene.forward, along * 0.8)), offset), targetSize * 0.06, angle * 2,
                        argb(DARK, alpha), false);
            }
        }
    }
}
