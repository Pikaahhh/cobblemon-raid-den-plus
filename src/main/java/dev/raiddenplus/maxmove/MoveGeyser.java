package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveGeyser extends Move {
    static final double BUBBLES = 11 / 60.0;
    static final double MUZZLE = 78 / 60.0;
    static final double JET_START = 105 / 60.0;

    static final double JET_DIVES = 151 / 60.0;
    static final double HIT = 202 / 60.0;
    static final double BOOM = 242 / 60.0;
    static final double SHOCKWAVE = 337 / 60.0;

    static final int CYAN = 0x5AD8FF;
    static final int BLUE = 0x2C8CFF;
    static final int PALE = 0xD8F6FF;
    static final int[] WATER = {CYAN, PALE, BLUE, WHITE};

    private static final int SPRAY_Y = 330 * CELL_SIZE;
    private static final int JET_Y = SPRAY_Y + 256;
    private static final int JET_LIGHT_Y = SPRAY_Y + 288;
    private static final int CUPS_Y = SPRAY_Y + 320;
    private static final int ORBS_Y = SPRAY_Y + 416;
    private static final int SMALL_SPRITES_Y = SPRAY_Y + 480;
    private static final int GROUND_Y = SPRAY_Y + 512;
    private static final double[][] BUBBLE_SIZE_KEYS = {{0, 0.12}, {0.41, 0.3}, {0.58, 0.84}, {0.75, 1}, {1, 1}};
    private static final double[][] CUP_SIZE_KEYS = {{0, 0.41}, {0.1, 0.72}, {0.28, 0.9}, {1, 1.05}};
    private static final double[][][] SPRAY_PROFILES = {{{1.05, 2.9}, {0.8, 2.0}, {0.62, 1.0}, {0.5, 0}},
            {{1.9, 2.2}, {1.35, 1.5}, {0.95, 0.75}, {0.7, 0}}, {{2.5, 1.25}, {1.9, 0.85}, {1.35, 0.4}, {0.95, 0}}};

    MoveGeyser() {
        this(userShot(0, MUZZLE, createPose(24, 2.4, 0.45, 0.5, 50), createPose(20, 2.15, 0.5, 0.5, 47)),
                userShot(MUZZLE, JET_DIVES, createPose(66, 1.9, 0.5, 0.6, 58, 0.06), createPose(74, 2.3, 0.5, 0.7, 60, 0.12)),
                targetShot(JET_DIVES, HIT + 0.05, createPose(46, 4.6, 0.4, 1.3, 64), createPose(40, 4.3, 0.45, 1.0, 62)),
                targetShot(HIT + 0.05, SHOCKWAVE, createPose(34, 4.1, 0.8, 0.9, 62), createPose(22, 5.0, 1.4, 1.1, 64)),
                targetShot(SHOCKWAVE, 7.1, createPose(18, 5.0, 1.6, 0.5, 62), createPose(12, 6.0, 1.9, 0.4, 64)));
    }

    MoveGeyser(Shot... shots) {
        super("Max Geyser", 7.1, MUZZLE, flinchAt(HIT, SHOCKWAVE), shots, playAlways("geyser", 4 / 60.0),
                playOnHit("geyser_shock", SHOCKWAVE));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double[] mouth = scene.getMoveStart(0.2, 0.3);
        if (t < JET_START + 0.9) drawMuzzle(scene, painter, t, mouth);
        if (t >= JET_START && t < HIT + 0.75) drawJet(scene, painter, t, mouth);
    }

    private static void drawMuzzle(Scene scene, Painter painter, double t, double[] mouth) {
        double userSize = scene.getUserSize();
        double charge = smooth(t / MUZZLE);
        double radius = userSize * (0.07 + 0.17 * charge);
        double sinceMuzzle = t - MUZZLE;
        if (t < JET_START + 0.15) {
            double pulse;
            if (sinceMuzzle < 0) pulse = 1 + 0.05 * Math.floor(Math.sin(t * 18) * 1.5 + 0.5);
            else pulse = 1.12 - 0.5 * smooth((t - JET_START) / 0.15);
            painter.drawGlow(mouth, radius * 1.9, BLUE, 0.45 + 0.35 * charge);
            drawSprite(painter, mouth, radius * pulse, 0, 64 * ((int) (t * 9) % 4), ORBS_Y, 64, UNTINTED);
        }

        if (sinceMuzzle < 0) {
            for (int i = 0; i < 70; i++) {
                double progress = getLifeProgress(t, MUZZLE * 0.95 * scene.hash(91, i), 0.24);
                if (progress < 0) continue;
                double[] outward = getTurnedAxes(painter.right, painter.up, 1, scene.randomAngle(92, i))[0];
                double[] pos = add(mouth, mul(outward, radius + userSize * (0.45 + 0.8 * scene.hash(93, i)) * (1 - progress * progress)));
                if (pos[1] > scene.user.y()) {
                    painter.drawRibbon(SOLID, pos, add(pos, mul(outward, userSize * (0.10 + 0.12 * scene.hash(94, i)))), userSize * 0.006,
                            argb(WATER[i % 4], toQuarters(progress * 3)), false);
                }
            }
        }

        if (t < MUZZLE + 0.12) {
            for (int i = 0; i < 120; i++) {
                double progress = (t - (BUBBLES + 0.62 * scene.hash(101, i))) / 0.9;
                double pullIn = easeIn((sinceMuzzle + 0.12) / 0.24);
                if (progress < 0) continue;
                double[] dir = getDirection(scene.randomAngle(102, i), Math.asin(2 * scene.hash(103, i) - 1));
                double distance = userSize * (0.42 + 0.75 * scene.hash(104, i)) * (0.85 + 0.15 * progress) * (1 - pullIn);
                double[] pos = add(mouth, new double[]{dir[0] * distance, dir[1] * distance * 0.8 + userSize * 0.06 * progress,
                        dir[2] * distance});
                if (pos[1] < scene.user.y() + userSize * 0.05) continue;
                double size = painter.limitGlowSize(pos,
                        userSize * (i % 9 == 0 ? 0.10 : 0.022 + 0.036 * scene.hash(105, i)) * interpolateKeys(BUBBLE_SIZE_KEYS, progress));
                double wobble = 0.06 * Math.sin(t * 14 + i);
                drawSprite(painter, pos, size * (1 + wobble), size * (1 - wobble), 0, 32 * (i % 2), SMALL_SPRITES_Y, 32,
                        white(toQuarters(1 - pullIn * 0.5)));
            }
        }

        double flare = toQuarters(getFlashStrength(sinceMuzzle, 0.06, 0.36)) * painter.getNearFade(mouth);
        painter.drawTurned(RAYS, mouth, painter.limitGlowSize(mouth, userSize * 0.75), 0.4, argb(CYAN, flare), true);
        painter.drawTurned(FLASH, mouth, painter.limitGlowSize(mouth, userSize * 0.5), 0, white(flare), true);
        for (int i = 0; i < 4 && sinceMuzzle >= 0 && sinceMuzzle < 0.6; i++) {
            double ringRadius = userSize * (0.40 - 0.07 * i) * (0.6 + 0.4 * easeOut(sinceMuzzle / 0.2));
            double alpha = toQuarters((0.6 - sinceMuzzle) / 0.2);
            double[] pos = add(mouth, mul(scene.forward, userSize * (0.08 + (0.22 + 0.24 * i) * easeOut(sinceMuzzle / 0.3))));
            painter.drawPlane(RING, pos, scene.getUprightAxes(ringRadius, 0), argb(i % 2 == 0 ? CYAN : PALE, alpha), true);
            if (i > 0) {
                drawPlane(painter, pos, mul(scene.forward, ringRadius * 0.20), up(ringRadius * 0.42), 64 * ((int) (t * 12 + i) % 4), ORBS_Y,
                        64, 64, white(alpha));
            }
        }

        double[] direction = getJetDirection(scene, scene.getTarget(), mouth, 0.02, 0.05);
        for (int i = 0; i < 5; i++) {
            double startDelay = i < 3 ? 0.05 * i : 0.16 * (i - 1);
            double life = i < 3 ? 0.5 : 0.42;
            double progress = getLifeProgress(t, JET_START - 0.02 + startDelay, life);
            if (progress < 0) continue;
            double ringRadius = userSize * (0.40 + 0.15 * (i % 3)) * interpolateKeys(CUP_SIZE_KEYS, progress) * (1 + 0.35 * progress);
            double depth = ringRadius * 0.55;
            double[] pos = add(mouth, mul(direction, userSize * (0.05 + 0.36 * i * 0.7 + 0.35 * easeOut(progress))));
            double[][] profile = {{ringRadius, -depth}, {ringRadius * 0.92, -depth * 0.45}, {ringRadius * 0.45, 0}};
            drawCup(painter, pos, direction, profile, i * 1.7 + 2 * progress, (int) (progress * 3), toQuarters((1 - progress) / 0.3));
        }
    }

    private static double[] getJetPos(Scene scene, Body body, double[] mouth, double progress) {
        double[] aimPos = body.atHeight(0.4);
        double[] firstBend = lerp(mouth, aimPos, 0.38);
        double[] secondBend = lerp(mouth, aimPos, 0.74);
        firstBend[1] = lerp(mouth[1], aimPos[1], 0.2) + scene.distance * 0.08;
        secondBend[1] = Math.max(mouth[1], aimPos[1]) + Math.max(scene.distance * 0.62, scene.getTargetSize(body) * 2.1);
        double remaining = 1 - progress;
        return add(add(add(mul(mouth, remaining * remaining * remaining), mul(firstBend, 3 * remaining * remaining * progress)),
                mul(secondBend, 3 * remaining * progress * progress)), mul(aimPos, progress * progress * progress));
    }

    private static double[] getJetDirection(Scene scene, Body body, double[] mouth, double startProgress, double endProgress) {
        return normalise(sub(getJetPos(scene, body, mouth, endProgress), getJetPos(scene, body, mouth, startProgress)));
    }

    private static void drawCup(Painter painter, double[] middle, double[] axis, double[][] profile, double turn, int frame, double alpha) {
        double[] side = normalise(Math.abs(axis[1]) > 0.95 ? new double[]{1, 0, 0} : cross(axis, up(1)));
        double[] up = cross(side, axis);
        for (int i = 0; i < 24; i++) {
            double startAngle = turn + 2 * Math.PI * i / 24;
            double endAngle = startAngle + 2 * Math.PI / 24;
            double pixelWidth = ATLAS_WIDTH / 24.0;
            double[] startDirection = add(mul(side, Math.cos(startAngle)), mul(up, Math.sin(startAngle)));
            double[] endDirection = add(mul(side, Math.cos(endAngle)), mul(up, Math.sin(endAngle)));
            for (int j = 0; j < 2; j++) {
                double[] top = add(middle, mul(axis, profile[j][1])), bottom = add(middle, mul(axis, profile[j + 1][1]));
                double[] corners = createQuad(add(bottom, mul(startDirection, profile[j + 1][0])),
                        add(bottom, mul(endDirection, profile[j + 1][0])), add(top, mul(endDirection, profile[j][0])),
                        add(top, mul(startDirection, profile[j][0])));
                int y = CUPS_Y + 32 * Math.min(2, frame) + j * 16;
                painter.drawAtlasPart(corners, i * pixelWidth, y, (i + 1) * pixelWidth, y + 16,
                        multiplyAlpha(white(alpha), getNearFade(painter, getMiddle(corners))), false);
            }
        }
    }

    private static void drawJet(Scene scene, Painter painter, double t, double[] mouth) {
        Body body = scene.getTarget();
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double startRadius = userSize * 0.23;
        double endRadius = Math.max(targetSize * 0.30, Math.min(targetSize * 0.36, startRadius + scene.distance * 0.10));
        double head;
        if (t < JET_DIVES) head = 0.62 * Math.pow((t - JET_START) / (JET_DIVES - JET_START), 1.4);
        else head = lerp(0.62, 1, Math.pow(clamp01((t - JET_DIVES) / (HIT - JET_DIVES)), 1.5));
        double tail = easeIn((t - HIT - 0.05) / 0.62);
        if (head <= tail + 0.01) return;
        int last = 44;
        double[][] points = new double[last + 1][];
        double[] radii = new double[last + 1];
        double[] pixelsAlong = new double[last + 1];
        for (int i = 0; i <= last; i++) {
            double progress = tail + (head - tail) * i / last;
            points[i] = getJetPos(scene, body, mouth, progress);
            radii[i] = lerp(startRadius, endRadius, progress) * (0.92 + 0.10 * Math.sin(progress * 40 - t * 30));
            if (i > 0) {
                pixelsAlong[i] = pixelsAlong[i - 1] + lengthOf(sub(points[i], points[i - 1]))
                        / (Math.PI * lerp(startRadius, endRadius, progress)) * 32;
            }
        }

        double squeeze = Math.min(1, 15.0 * last / Math.max(1, pixelsAlong[last]));
        double totalPixels = pixelsAlong[last];
        for (int i = 0; i <= last; i++) {
            double frontDistance = (totalPixels - pixelsAlong[i]) / 40;
            double backDistance = tail > 0 ? pixelsAlong[i] / 90 : 9;
            radii[i] *= Math.sqrt(clamp01(frontDistance / 0.6 + 0.04)) * (0.1 + 0.9 * Math.sqrt(clamp01(backDistance)));
            radii[i] = Math.min(radii[i], 0.13 * lengthOf(sub(points[i], painter.cameraPos)));
            pixelsAlong[i] *= squeeze;
        }

        drawHalfTube(painter, points, radii, pixelsAlong, 1, JET_Y, t * 90, true);
        drawHalfTube(painter, points, radii, pixelsAlong, 1.05, JET_LIGHT_Y, t * 190, true);
        if (t < HIT) {
            double[] direction = getJetDirection(scene, body, mouth, Math.max(0, head - 0.03), head);
            double headRadius = lerp(startRadius, endRadius, head);
            for (int i = 0; i < 3; i++) {
                double cupProgress = (t * 3.4 + i / 3.0) % 1;
                double radius = headRadius * (1.35 + 1.1 * cupProgress);
                double depth = radius * 0.8;
                double[][] profile = {{radius, -depth}, {radius * 0.86, -depth * 0.35}, {radius * 0.35, 0}};
                drawCup(painter, add(points[last], mul(direction, headRadius * (0.25 - 1.2 * cupProgress))), direction, profile,
                        i * 2 + t * 5, (int) (cupProgress * 3), toQuarters((1 - cupProgress) / 0.35));
            }
            if (t > JET_DIVES) painter.drawLight(points[last], painter.limitGlowSize(points[last], headRadius * 2.2), PALE, 0.5);
        }

        for (int i = 0; i < 26; i++) {
            double cycles = t * 1.7 + scene.hash(111, i);
            double progress = cycles % 1;
            double along = tail + (head - tail) * scene.hash(112, i + 26L * (long) cycles);
            double jetRadius = lerp(startRadius, endRadius, along);
            double angle = scene.randomAngle(113, i);
            double[] pos = add(getJetPos(scene, body, mouth, along),
                    add(mul(painter.right, Math.cos(angle) * jetRadius * (1 + 1.2 * progress)),
                    mul(painter.up, Math.sin(angle) * jetRadius * (1 + 1.2 * progress) - jetRadius * 1.5 * progress * progress)));
            painter.drawSprite(DROP, pos, painter.limitGlowSize(pos, jetRadius * 0.22 * (1 - 0.5 * progress)),
                    argb(WATER[i % 4], 0.9), false);
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < HIT) return;

        double targetSize = scene.getTargetSize(body);
        double widthScale = Math.max(1, body.width() * 0.55 / (targetSize * 0.5));
        double sinceHit = t - HIT;
        double sinceBoom = t - BOOM;
        double sinceShockwave = t - SHOCKWAVE;
        double[] feet = body.feet(0.02);
        double opacity = toQuarters(1 - (sinceShockwave - 0.1) / 0.4);
        if (opacity > 0) {
            int frame;
            if (sinceHit < 0.1) frame = 0;
            else frame = 1 + getStep(new double[]{0, 0.6, 1.3}, sinceBoom);
            double halfSize = targetSize * widthScale * (sinceHit < 0.1 ? 1.5
                    : 1.7 + 0.5 * easeOut(sinceHit / 0.4) + 1.1 * easeOut(sinceBoom / 0.45));
            drawGroundFrame(painter, feet, halfSize, 0.4, GROUND_Y, frame, opacity);
            if (frame == 1) {
                drawGroundFrame(painter, body.feet(0.02, 0.014 + targetSize * 0.0015), halfSize * 0.7, 2.2, GROUND_Y,
                        (int) (t * 12) % 2, opacity);
            }
            drawSpray(painter, t, targetSize, widthScale, feet, opacity);
            drawRocks(scene, painter, body, t, targetSize, widthScale);
        }

        painter.drawLightOn(body, 0.4, targetSize * 0.9, PALE, getFlashStrength(sinceHit, 0.05, 0.12));
        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 4.2, targetSize * 5, 26, sinceHit, 0.9, DROP, targetSize * 0.10, WATER,
                false, 121);
        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 6.5, targetSize * 8, 44, sinceBoom, 1.2, DROP, targetSize * 0.11, WATER,
                false, 122);
        if (body == scene.getTarget()) drawShock(scene, painter, sinceShockwave, 3.8, 0x96FFFF, DROP, 0xC8F6FF);
        if (!scene.isHit || sinceShockwave < 0) return;
        drawShockField(painter, body, targetSize, sinceShockwave, 0, GROUND_Y + 128, CUPS_Y, 3, 0.55);
        if (sinceShockwave < 1.4) drawBubbles(scene, painter, targetSize, feet, t);
        drawRain(scene, painter, body, t, targetSize);
    }

    static void drawBubbles(Scene scene, Painter painter, double targetSize, double[] feet, double t) {
        drawRising(scene, painter, feet, targetSize * (0.6 + 3.6 * easeOut(t - SHOCKWAVE)), targetSize * 1.2, 24, 0.8, t, SHOCKWAVE,
                SHOCKWAVE + 1.2, BUBBLE, targetSize * 0.06, new int[]{PALE, CYAN}, 131);
    }

    private static void drawSpray(Painter painter, double t, double targetSize, double widthScale, double[] feet, double opacity) {
        double sinceHit = t - HIT;
        double sinceBoom = t - BOOM;
        for (int i = 0; i < 3; i++) {
            double growth;
            if (sinceBoom >= 0.03 * i) growth = lerp(i == 0 ? 0.2 : 0.42, 1, easeOut((sinceBoom - 0.03 * i) / 0.22));
            else if (i == 0) growth = 0;
            else growth = 0.42 * easeOut((sinceHit - 0.02 * i) / 0.15) * (1 + 0.06 * Math.sin(t * 30 + i));
            if (growth <= 0) continue;
            double sink = smooth((sinceBoom - 0.85 - 0.08 * i) / 0.9);
            double width = widthScale * (0.75 + 0.25 * growth) * (1 + 0.10 * Math.max(0, sinceBoom));
            double height = growth * (1 - 0.62 * sink) * (0.6 + 0.4 * widthScale);
            double[][] profile = new double[4][];
            for (int j = 0; j < 4; j++) {
                profile[j] = new double[]{SPRAY_PROFILES[i][j][0] * targetSize * width * (1 + 0.16 * sink * (3 - j)),
                        SPRAY_PROFILES[i][j][1] * targetSize * height};
            }
            int sprayRow;
            if (sinceBoom > 1.15) sprayRow = 3;
            else if (sinceBoom > 0.75) sprayRow = 2;
            else sprayRow = (int) (t * 11 + i) % 2;
            drawWall(painter, feet, profile, i * 1.9 + Math.floor(t * 11) * 0.8, SPRAY_Y + 64 * sprayRow, 64, opacity);
        }

        for (int i = 0; i < 2; i++) {
            double progress = getLifeProgress(t, BOOM + 0.1 * i, 0.75);
            double radius = targetSize * widthScale * (1.2 + 2.3 * easeOut(progress));
            if (progress >= 0) {
                drawWall(painter, feet, new double[][]{{radius * 1.12, targetSize * 0.5 * (1 - 0.45 * progress)}, {radius, 0}}, i * 2,
                        CUPS_Y + 32 * Math.min(2, (int) (progress * 3)), 32, toQuarters((1 - progress) / 0.3));
            }
        }
    }

    private static void drawRocks(Scene scene, Painter painter, Body body, double t, double targetSize, double widthScale) {
        double sinceHit = t - HIT;
        double sinceBoom = t - BOOM;
        for (int i = 0; i < 8 && sinceBoom < 0; i++) {
            double angle = scene.getSliceAngle(i, 0.4, 141, 8);
            double size = targetSize * (0.30 + 0.20 * scene.hash(143, i));
            double rise = easeOut((sinceHit - 0.02 * i) / 0.3);
            if (rise > 0) {
                painter.drawBlock(ROCK, body.pointAround(angle, targetSize * widthScale * (0.75 + 0.35 * scene.hash(142, i)),
                        body.y() + size * (1.9 * rise - 0.9)), size * 0.75, size * 1.15, size * 0.6, angle, 0.35 + 0.3 * scene.hash(144, i),
                        0xFF8A93A8);
            }
        }

        if (sinceBoom < 0) return;
        for (int i = 0; i < 110; i++) {
            double progress = sinceBoom / (0.9 + 0.7 * scene.hash(145, i));
            double y = targetSize * (2.2 + 4.2 * scene.hash(148, i)) * sinceBoom - 0.5 * targetSize * 5.2 * sinceBoom * sinceBoom;
            if (progress >= 1 || y < 0) continue;
            double[] pos = body.pointAround(scene.randomAngle(146, i),
                    targetSize * widthScale * 0.4 + targetSize * widthScale * (0.9 + 2.5 * scene.hash(147,
                    i)) * (sinceBoom * (1 - 0.3 * progress)), body.y() + y);
            drawSprite(painter, pos, targetSize * (i % 7 == 0 ? 0.24 : 0.07 + 0.09 * scene.hash(149, i)),
                    Math.floor((scene.hash(150, i) + sinceBoom * 1.3) * 8) * Math.PI / 4, 128 + 32 * (i & 3), SMALL_SPRITES_Y,
                    32, UNTINTED);
        }
    }

    static void drawRain(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double alpha = fadeInOut(t, 6.0, 7.1, 0.3, 0.4);
        if (alpha <= 0) return;
        for (int i = 0; i < 40; i++) {
            double fallProgress = (t * 2.2 + scene.hash(153, i)) % 1;
            double[] top = body.pointAround(scene.randomAngle(151, i), targetSize * 4 * Math.sqrt(scene.hash(152, i)),
                    body.y() + targetSize * (4.5 - 4.5 * fallProgress));
            painter.drawRibbon(STREAK, top, add(top, up(-targetSize * 0.5)), targetSize * 0.03, argb(0xB8E4FF, 0.5 * alpha), true);
        }
    }
}
