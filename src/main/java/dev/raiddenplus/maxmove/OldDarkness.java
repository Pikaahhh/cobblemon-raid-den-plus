package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.drawCrackle;
import static dev.raiddenplus.maxmove.OldMaxMoves.drawOldGlow;

final class OldDarkness extends MoveDarkness {
    private static final double BURST = 151 / 60.0;
    private static final double GONE = 3.9;
    private static final int CRIMSON = 0xC0183A;

    OldDarkness() {
        super(4.0, userShot(0, WORM + 0.1, createPose(-10, 1.3, 0.45, 0.6, 60), createPose(-6, 1.2, 0.45, 0.6, 60)),
                userShot(WORM + 0.1, COIL + 0.1, createPose(-60, 1.4, 0.12, 0.2, 64, 0.45), createPose(-55, 1.5, 0.12, 0.2, 64, 0.7)),
                targetShot(COIL + 0.1, BURST, createPose(20, 3.8, 0.35, 0.6, 62), createPose(16, 3.5, 0.35, 0.6, 62)),
                targetShot(BURST, 4.0, createPose(10, 2.8, 0.3, 0.6, 62), createPose(6, 3.1, 0.35, 0.6, 62)));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double smokeOpacity = fadeInOut(t, SMOKE, COIL, 0.15, 0.4);
        for (int ring = 0; ring < 2; ring++) {
            double since = t - SMOKE - 0.08 * ring;
            double[] pos = scene.getPosInFront(0.56 - 0.12 * ring, 0.1, ring == 0 ? -0.2 : 0.25, 0.25);
            if (since >= 0 && since <= 0.4) {
                painter.drawSprite(RING, pos, painter.limitGlowSize(pos,
                        userSize * (0.12 + 0.18 * easeOut(since / 0.3)) * (ring == 0 ? 1 : 0.6)),
                        white(0.9 * toQuarters(1 - since / 0.4) * painter.getNearFade(pos)), true);
            }
        }

        for (int i = 0; i < 6 && smokeOpacity > 0; i++) {
            double cycles = (t - SMOKE) / 0.35 + scene.hash(1603, i);
            double age = fraction(cycles);
            long cycleId = (long) Math.floor(cycles) * 7 + i;
            double[] pos = scene.getPosInFront(0.25 + 0.5 * scene.hash(1604, cycleId), 0.05, (scene.hash(1605, cycleId) - 0.5) * 1.2, 0.25);
            painter.drawTurned(MaxMoveFx.BURST | STILL, pos, userSize * 0.16 * (3 - Math.floor(age * 3)) / 3,
                    scene.randomAngle(1606, cycleId), argb(BLACK, 0.9 * smokeOpacity), false);
        }

        drawCrackle(scene, painter, scene.user, t, 4, userSize * 0.03, 0.85 * smokeOpacity, 1602, RED, CRIMSON);
        drawOldGlow(painter, scene.getMoveStart(0.05), userSize * 0.2, RED, 0.35 * smokeOpacity);
        if (t >= WORM && t < DOME + 0.3) drawWorm(scene, painter, scene.getTarget(), t);
    }

    private static void drawWorm(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double head = smooth((t - WORM) / (COIL - WORM));
        double fade = 1 - smooth((t - DOME) / 0.3);
        double startRadius = scene.getUserSize() * 0.12;
        double endRadius = Math.min(Math.max(startRadius, targetSize * 0.25), startRadius + scene.distance * 0.02);
        double[] from = scene.getPosInFront(0, 0.2, 0), to = body.feet();
        from[1] = scene.user.y();
        double length = lengthOf(sub(to, from));
        int count = (int) Math.max(24, Math.min(80, length / (startRadius * 0.6)));
        for (int i = 0; i <= count; i++) {
            double progress = (double) i / count * head;
            double radius = lerp(startRadius, endRadius, progress);
            double[] pos = add(add(lerp(from, to, progress),
                    mul(scene.sideways, Math.sin(progress * 9 - t * 6) * Math.min(length * 0.06, radius * 2.5))), up(radius * 0.8));
            drawBead(painter, pos, radius, fade * painter.getNearFade(pos), i);
        }

        if (t < COIL) return;
        for (int i = 0; i <= 40; i++) {
            double angle = i / 40.0 * 2 * Math.PI * 1.5 * smooth((t - COIL) / 0.5) + t * 2;
            drawBead(painter, body.pointAround(angle, targetSize * (1.3 - 0.2 * i / 40.0),
                    body.y() + endRadius * 0.8 + targetSize * 0.6 * i / 40.0), endRadius, fade, i);
        }
    }

    private static void drawBead(Painter painter, double[] pos, double radius, double fade, int i) {
        painter.drawSprite(GLOW, pos, radius * 1.7, argb(RED, 0.12 * fade), true);
        painter.drawSprite(DISC, pos, radius * 1.15, argb(CRIMSON, 0.85 * fade), false);
        painter.drawSprite(DISC, pos, radius * 0.95, argb(RED, 0.8 * fade), false);
        if (i % 3 == 0) painter.drawSprite(DISC, add(pos, mul(painter.up, radius * 0.3)), radius * 0.4, argb(MAGENTA, 0.75 * fade), true);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceBurst = t - BURST;
        double opacity = 1 - smooth((t - GONE + 0.5) / 0.5);
        double[] feet = body.feet(0.05);
        if (t >= DOME && t < GONE) {
            double radius = targetSize * 1.5 * easeOut((t - DOME) / 0.35);
            double crackProgress = smooth(t - BURST - 0.25);
            painter.drawDome(SOLID, body.feet(0.02), radius, radius * 0.85, 0,
                    argb(BLACK, 0.9 * toQuarters((1 - crackProgress) * opacity)), false);
            painter.drawDome(CRACK, body.feet(0.02), radius * 1.01, radius * 0.86, Math.floor(t * 10) * 0.05,
                    argb(BLUE, 0.75 * toQuarters(opacity)), true);
            painter.drawFlat(RING, feet, radius, t, argb(RED, 0.9 * opacity), true);
            painter.drawFlat(RING, feet, radius * 1.05, -t, argb(CRIMSON, 0.8 * opacity), true);
            drawCrackle(scene, painter, new Body(body.x(), body.y(), body.z(), Math.max(body.height(), targetSize * 1.2),
                    Math.max(body.width(), targetSize * 1.6)), t, 4, targetSize * 0.04, 0.9 * opacity, 1611, ICEBLUE, BLUE);
        }

        if (sinceBurst < 0) return;
        double flashStrength = getFlashStrength(sinceBurst, 0.06, 0.35);
        double[] raysPos = painter.getPosInFront(body, 0.4);
        painter.drawLightOn(body, 0.4, targetSize * 1.2, RED, flashStrength);
        painter.drawTurned(RAYS, raysPos, painter.limitGlowSize(raysPos,
                targetSize * 1.8 * painter.getSizeRatio(body.atHeight(0.4), raysPos)), 0,
                argb(RED, toQuarters(flashStrength) * painter.getNearFade(raysPos)), true);
        drawBurst(scene, painter, body.atHeight(0.4), targetSize * 3.6, 0, 18, sinceBurst, 0.6, STREAK, targetSize * 0.12,
                new int[]{RED, PINK}, true, 1621);
        painter.drawFlat(DISC, feet, targetSize * 2.4 * easeOut(sinceBurst / 0.4), 0, argb(BLACK, 0.7 * opacity), false);
        painter.drawFlat(CRACK, feet, targetSize * 2.2 * easeOut(sinceBurst / 0.4), 0.4, argb(BLUE, 0.85 * opacity), true);
        drawBurst(scene, painter, body.atHeight(0.5), targetSize * 2.6, targetSize * 2, 22, sinceBurst, 1.2, SHARD, targetSize * 0.1,
                new int[]{BLACK, DARK}, false, 1622);
        drawRising(scene, painter, feet, targetSize * 1.6, targetSize * 1.2, 22, 0.6, t, BURST, GONE - 0.3, SPARK, targetSize * 0.05,
                new int[]{BLUE, ICEBLUE}, 1623);
        painter.drawLightOn(body, 0.2, targetSize * 0.9, RED, 0.4 * opacity);
    }
}
