package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveDarkness extends Move {
    static final double SMOKE = 6 / 60.0;
    static final double WORM = 41 / 60.0;
    static final double COIL = 87 / 60.0;
    static final double DOME = 122 / 60.0;

    static final int BLACK = 0x120814;
    static final int DARK = 0x2A0E2E;
    static final int RED = 0xFF2A4A;
    static final int PINK = 0xFF6AB0;
    static final int BLUE = 0x3C7CFF;
    static final int ICEBLUE = 0x9CD8FF;
    static final int MAGENTA = 0xFF40C0;

    private static final double SWELL = 151 / 60.0;
    private static final double BURST = 186 / 60.0;
    private static final double WAVE = 210 / 60.0;
    private static final double GONE = 289 / 60.0;
    private static final double APPROACH_SHARE = 0.6;

    private static final int DOMES_Y = SHARED_ROWS * CELL_SIZE;
    private static final int DOME_TOPS_Y = DOMES_Y + 512;
    private static final int CROWNS_Y = DOMES_Y + 768;
    private static final int CROWN_TOPS_Y = DOMES_Y + 1024;
    private static final int BANDS_Y = DOMES_Y + 1152;
    private static final int WAVES_Y = DOMES_Y + 1408;
    private static final int WORM_SKIN_Y = DOMES_Y + 1664;
    private static final int WORM_SHINE_Y = DOMES_Y + 1696;
    private static final int HOOPS_Y = DOMES_Y + 1728;
    private static final int FLOORS_Y = DOMES_Y + 1984;
    private static final int INKS_Y = DOMES_Y + 2496;
    private static final int SHADOW_Y = DOMES_Y + 2560;

    private static final double[] FLOOR_FRAME_STARTS = {0, 3, 7, 12, 34, 60, 76, 90};
    private static final double[][] DOME_SIZE_KEYS = {{0, 0.21}, {0.06, 0.8}, {0.18, 0.94}, {0.28, 1.03}, {1, 1.11}};
    private static final double[][] SPIKE_RADIUS_KEYS = {{0, 0.51}, {0.09, 0.88}, {0.24, 1.42}, {0.47, 1.98}, {1, 2.63}};
    private static final double[][] SPIKE_HEIGHT_KEYS = {{0, 0.51}, {0.09, 0.88}, {0.24, 1.13}, {0.47, 1.51}, {1, 2.24}};
    private static final double[][] WALL_PROFILE = {{0.805, 0.588}, {0.884, 0.453}, {0.944, 0.308}, {0.980, 0.156}, {0.995, 0}};
    private static final double[][] SPIKE_PROFILE = {{1.06, 0.6}, {1.02, 0.47}, {0.99, 0.33}, {0.975, 0.17}, {0.97, 0}};

    MoveDarkness() {
        this(4.9, userShot(0, WORM + 0.1, createPose(-10, 1.3, 0.45, 0.6, 60), createPose(-6, 1.2, 0.45, 0.6, 60)),
                userShot(WORM + 0.1, COIL + 0.1, createPose(-50, 2.5, 0.75, 0.25, 62, 0.4), createPose(-42, 2.4, 0.8, 0.1, 62, 0.65)),
                targetShot(COIL + 0.1, BURST, createPose(12, 3.5, 0.6, 0.55, 62), createPose(8, 4.0, 0.75, 0.75, 62)),
                targetShot(BURST, 4.9, createPose(8, 4.4, 1.5, 0.55, 64), createPose(2, 5.4, 1.75, 0.35, 64)));
    }

    MoveDarkness(double length, Shot... shots) {
        super("Max Darkness", length, WORM, flinchAt(DOME), shots, playAlways("darkness", 10 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t >= SMOKE && t <= COIL) drawSmoke(scene, painter, t);
        if (t >= WORM && t < BURST) {
            for (int sign = -1; sign <= 1; sign += 2) drawWorm(scene, painter, scene.getTarget(), t, sign);
        }
    }

    private static double[] getHandPos(Scene scene, int sign) {
        return scene.getPosInFront(0.55, 0.12, sign * 0.36, 0.25);
    }

    private static void drawSmoke(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double sinceSmoke = t - SMOKE;
        double opacity = toQuarters(1 - smooth((t - COIL + 0.25) / 0.25));
        double ringProgress = sinceSmoke / 0.45;
        for (int sign = -1; sign <= 1; sign += 2) {
            double[] pos = getHandPos(scene, sign);
            double nearFade = toQuarters(painter.getNearFade(pos));
            double size = painter.limitGlowSize(pos, userSize * 0.3);
            for (int puff = 0; puff < 2; puff++) {
                double cycles = sinceSmoke / 0.2 - 0.5 * puff;
                double age = fraction(cycles);
                double startSize = 0.8;
                double growthLeft = 0.25;
                if (cycles < 1) {
                    startSize = 0.5;
                    growthLeft = 0.5;
                }
                double growth = startSize + growthLeft * toQuarters(Math.min(1, age / 0.4));
                long cycleId = (long) Math.floor(cycles) * 4 + puff * 2 + (sign > 0 ? 1 : 0);
                if (cycles >= 0) {
                    drawSolidCard(painter, pos, size * growth * (age > 0.8 ? 0.7 : 1),
                            Math.PI / 4 * Math.floor(8 * scene.hash(1606, cycleId)), 64 * (int) (age * 4), INKS_Y, 64, opacity);
                }
            }
            int ringColour = RED;
            if (ringProgress < 0.3) ringColour = WHITE;
            else if (ringProgress < 0.6) ringColour = mixRgb(RED, WHITE, 0.4);
            if (ringProgress < 1) {
                painter.drawSprite(RING, pos, size * (0.4 + 0.9 * easeOut(ringProgress * 1.6)),
                        argb(ringColour, toQuarters(1.2 - ringProgress) * nearFade), true);
            }
            if (ringProgress < 0.5) {
                painter.drawSprite(RING, pos, size * (0.37 + 0.85 * easeOut(ringProgress * 1.6)), white(0.75 * nearFade), true);
            }
            drawCrackle(scene, painter, new Body(pos[0], pos[1] - size * 1.1, pos[2], size * 2.2, size * 2.2), t, 3, size * 0.11,
                    0.95 * opacity * nearFade, 1608 + 8L * sign, RED, PINK);
            drawBurst(scene, painter, pos, userSize * 1.1, 0, 14, sinceSmoke - 2 / 60.0, 0.4, SHARD, size * 0.22,
                    new int[]{BLACK, DARK, BLACK, RED}, false, 1607 + sign);
        }
        drawCrackle(scene, painter, scene.user, t, 3, userSize * 0.035, 0.9 * opacity, 1602, RED, PINK);
    }

    private static double[] getWormPos(Scene scene, Body body, double startThickness, double endThickness, double progress, int sign,
            double t) {
        double targetSize = scene.getTargetSize(body);
        double shrink = 1 - 0.6 * smooth((t - DOME) / 0.14);
        double radius = (Math.max(body.width() * 0.5, targetSize * 0.35) + endThickness * 1.4) * shrink;
        if (progress < APPROACH_SHARE) {
            double[] handPos = getHandPos(scene, sign);
            double[] coilStart = add(body.feet(endThickness * 0.95), mul(mul(scene.sideways, sign), radius));
            double bendDistance = Math.max(lengthOf(sub(coilStart, handPos)), 1) * 0.5;
            double[] mid = add(add(coilStart, mul(scene.forward, -bendDistance)), mul(mul(mul(scene.sideways, sign), bendDistance), 0.4));
            mid[1] = Math.min(handPos[1], body.y()) + startThickness * 0.5;
            return getCurvePoint(handPos, mid, coilStart, progress / APPROACH_SHARE);
        }
        double coilProgress = (progress - APPROACH_SHARE) / (1 - APPROACH_SHARE);
        double angle = coilProgress * 2 * Math.PI * 1.05;
        return add(add(body.feet(endThickness * 0.95, coilProgress * Math.min(targetSize * 0.45, endThickness * 2.2) * shrink),
                mul(scene.sideways, Math.cos(angle) * radius * sign)), mul(scene.forward, Math.sin(angle) * radius));
    }

    private static void drawWorm(Scene scene, Painter painter, Body body, double t, int sign) {
        double startThickness = scene.getUserSize() * 0.11;
        double endThickness = Math.min(Math.max(startThickness, scene.getTargetSize(body) * 0.2), startThickness + scene.distance * 0.02);
        double head;
        if (t < COIL) head = APPROACH_SHARE * smooth((t - WORM) / (COIL - WORM));
        else head = APPROACH_SHARE + (1 - APPROACH_SHARE) * smooth((t - COIL) / (DOME - COIL));
        double tail = 0.97 * Math.pow(clamp01((t - DOME) / 0.65), 1.5);
        if (head <= tail + 0.01) return;
        int last = 56;
        double[][] points = new double[last + 1][];
        double[] radii = new double[last + 1];
        double[] pixelsAlong = new double[last + 1];
        for (int i = 0; i <= last; i++) {
            double progress = tail + (head - tail) * i / last;
            double sway = Math.sin(progress * 22 - t * 9);
            radii[i] = lerp(startThickness, endThickness, Math.min(1, progress / APPROACH_SHARE));
            points[i] = add(getWormPos(scene, body, startThickness, endThickness, progress, sign, t),
                    mul(scene.sideways, sway * radii[i] * 0.5 * Math.min(1, progress * 8) * Math.max(0, 1 - progress / APPROACH_SHARE)));
            if (i > 0) pixelsAlong[i] = pixelsAlong[i - 1] + lengthOf(sub(points[i], points[i - 1])) / (Math.PI * radii[i]) * 32;
        }

        double totalPixels = pixelsAlong[last];
        // Squashes the picture if the tube's too long because one piece can't fit more than 16 pixels
        double squeeze = Math.min(1, 15.0 * last / Math.max(1, totalPixels));
        for (int i = 0; i <= last; i++) {
            double frontDistance = (totalPixels - pixelsAlong[i]) / 64;
            double backDistance = tail > 0 ? pixelsAlong[i] / 64 : 9;
            radii[i] *= Math.sqrt(clamp01(frontDistance / 0.5 + 0.02)) * (0.15 + 0.85 * Math.sqrt(clamp01(backDistance / 0.9)));
            radii[i] = Math.min(radii[i], 0.11 * lengthOf(sub(points[i], painter.cameraPos))); // Keeps it from covering the whole screen
            pixelsAlong[i] *= squeeze;
        }

        drawHalfTube(painter, points, radii, pixelsAlong, 1, WORM_SKIN_Y, t * 18, false);
        drawHalfTube(painter, points, radii, pixelsAlong, 1.04, WORM_SHINE_Y, t * 40, false);
        if (t < DOME) painter.drawLight(points[last], endThickness * 1.5, MAGENTA, 0.25);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < DOME || t >= GONE) return;

        double targetSize = scene.getTargetSize(body);
        double domeSize = targetSize * 1.2;
        double sinceBurst = t - BURST;
        double opacity = toQuarters(1 - smooth((t - GONE + 0.4) / 0.4));
        double[] foot = body.feet(0.02);
        double shadowSize;
        if (sinceBurst < 0) shadowSize = 2.1 * easeOut((t - DOME) * 60 / 30);
        else shadowSize = lerp(2.1, 3.4, easeOut(sinceBurst / 0.4));
        drawFlat(painter, foot, domeSize * shadowSize, 0, 0, SHADOW_Y, 64, opacity);
        if (t < BURST + 0.05) drawDome(scene, painter, body, t, targetSize, foot);
        if (sinceBurst < 0) return;
        for (int i = 0; i < 3; i++) {
            drawGroundFrame(painter, body.feet(0.02, (0.015 + targetSize * 0.002) * (1 + 0.4 * i)),
                    targetSize * 6.2 * (1 - 0.23 * i) * (1 + 0.08 * clamp01(sinceBurst / 1.3)), 2.1 * i, FLOORS_Y,
                    getStep(FLOOR_FRAME_STARTS, sinceBurst * 60 - 3 * i), opacity);
        }

        double flashStrength = getFlashStrength(sinceBurst, 0.06, 0.3);
        double crownRadius = domeSize * 1.43;
        double[] raysPos = painter.getPosInFront(body, 0.4);
        painter.drawLightOn(body, 0.4, targetSize * 1.1, RED, flashStrength * 0.75);
        painter.drawTurned(RAYS, raysPos, painter.limitGlowSize(raysPos,
                targetSize * 2.2 * painter.getSizeRatio(body.atHeight(0.4), raysPos)), 0,
                argb(RED, toQuarters(flashStrength) * painter.getNearFade(raysPos)), true);
        drawBurst(scene, painter, body.atHeight(0.4), targetSize * 5.5, 0, 22, sinceBurst - 2 / 60.0, 0.45, STREAK, targetSize * 0.2,
                new int[]{MAGENTA, RED, PINK}, true, 1621);
        drawBurst(scene, painter, body.atHeight(0.5), targetSize * 3.4, targetSize * 2, 22, sinceBurst, 0.7, SHARD, targetSize * 0.12,
                new int[]{BLACK, DARK}, false, 1622);
        drawTatters(painter, foot, crownRadius, crownRadius * 1.45, sinceBurst / 0.42, 0, 1);
        drawTatters(painter, foot, crownRadius * 0.95, crownRadius * 1.75, (sinceBurst - 0.06) / 0.45, 1, 1);
        drawTatters(painter, foot, domeSize, domeSize * 1.45, (sinceBurst - 0.1) / 0.9, 2, opacity);
        for (int i = 0; i < 3; i++) {
            double progress = (sinceBurst * 60 - 2 - 22 * i) / 70;
            double turn = i * 2.4 - Math.floor(progress * 70) * 2 * Math.PI / 256;
            if (progress >= 0 && progress < 1) {
                drawProfileWall(painter, WALL_PROFILE, foot, domeSize * (1.6 - 0.22 * i) * lerp(1, 1.38, progress),
                        domeSize * lerp(0.3, 0.75, progress), turn, HOOPS_Y + 32 * (int) (progress * 8),
                        white(opacity * toQuarters((1 - progress) / 0.3)), false, BOTH_SIDES);
            }
        }

        for (int i = 0; i < 4; i++) {
            double progress = ((t - WAVE) * 60 - 17 * i) / 50;
            double turn = 2 * Math.PI * Math.floor(256 * scene.hash(1630, i)) / 256 - Math.floor(progress * 50) * 2 * Math.PI / 512;
            if (progress >= 0 && progress < 1) {
                drawProfileWall(painter, SPIKE_PROFILE, foot, domeSize * 1.2 * interpolateKeys(SPIKE_RADIUS_KEYS, progress),
                        targetSize * 0.7 * Math.min(1.3, interpolateKeys(SPIKE_HEIGHT_KEYS, progress)), turn,
                        WAVES_Y + 32 * (int) (progress * 8), white(opacity), false, BOTH_SIDES);
            }
        }
        drawRising(scene, painter, foot, targetSize * 2.2, targetSize * 1.4, 14, 0.6, t, BURST + 0.1, GONE - 0.6, SPARK, targetSize * 0.06,
                new int[]{BLUE, ICEBLUE, MAGENTA}, 1623);
    }

    private static void drawDome(Scene scene, Painter painter, Body body, double t, double targetSize, double[] foot) {
        double frames = (t - DOME) * 60;
        double swell = smooth((t - SWELL) / (BURST - SWELL));
        double rimStrength = clamp01((frames - 4) / 14);
        double pulse = t < SWELL ? 0 : (1 - toQuarters(fraction((t - SWELL) * 60 / 7))) * 0.07;
        double radius = targetSize * 1.2 * interpolateKeys(DOME_SIZE_KEYS, Math.min(1, frames / 160)) * (1 + 0.32 * swell + pulse);
        double height = radius * (1 + 0.08 * swell + pulse * 0.6);
        if (rimStrength > 0) {
            drawHalo(painter, foot, radius * (1.03 + 0.07 * rimStrength), height * (1.03 + 0.07 * rimStrength),
                    frames < 26 ? mixRgb(MAGENTA, RED, toQuarters((frames - 12) / 14)) : RED, 0.85 * rimStrength);
        }

        int domeFrame = (int) Math.min(15, frames / 5);
        int bandY = BANDS_Y + 32 * (int) Math.min(7, frames / 10);
        drawShell(painter, foot, radius, height, 0, DOMES_Y + 32 * domeFrame, 64 * (domeFrame % 4), DOME_TOPS_Y + 64 * (domeFrame / 4),
                UNTINTED, NEAR_SIDE);
        double spin = -Math.floor(frames * 0.7) * 2 * Math.PI / 256;
        double climb = lerp(0.45, 1.25, clamp01(frames / 64));
        drawProfileWall(painter, WALL_PROFILE, foot, radius * 1.03, height * climb, spin, bandY, UNTINTED, false, NEAR_SIDE);
        drawProfileWall(painter, WALL_PROFILE, foot, radius * 1.05, height * climb, spin, bandY, white(0.2), true, NEAR_SIDE);
        drawCrackle(scene, painter, new Body(body.x(), body.y(), body.z(), height, radius * 2.05), t, 3, targetSize * 0.04,
                0.9 * rimStrength, 1611, ICEBLUE, frames < 30 ? MAGENTA : BLUE);
    }

    private static void drawTatters(Painter painter, double[] foot, double startRadius, double endRadius, double progress, int layer,
            double alpha) {
        if (progress < 0 || progress >= 1) return;
        int frame = (int) (progress * 8);
        double radius = lerp(startRadius, endRadius, easeOut(progress));
        double heightShare = layer == 2 ? 0.95 : 1.05;
        int visibleSides = progress < 0.5 ? BOTH_SIDES : FAR_SIDE;
        drawShell(painter, foot, radius, radius * heightShare, layer * 0.7 - Math.floor(progress * 30) * 2 * Math.PI / 256,
                CROWNS_Y + 32 * frame, 64 * (frame % 4), CROWN_TOPS_Y + 64 * (frame / 4), white(alpha), visibleSides);
    }

    private static void drawProfileWall(Painter painter, double[][] profile, double[] foot, double radius, double height, double turn, int y,
            int argb, boolean glowing, int visibleSides) {
        drawGrid(painter, 32, 4, (i, j) -> pointAround(foot, turn + 2 * Math.PI * i / 32, radius * profile[j][0],
                foot[1] + height * profile[j][1]), 0, y, 8,
                8, argb, glowing,
                (i, j, corners) -> {
            double angle = (turn + 2 * Math.PI * i / 32 + (turn + 2 * Math.PI * (i + 1) / 32)) / 2;
            double slope = radius * profile[j + 1][0] - radius * profile[j][0];
            double[] mid = getMiddle(corners);
            double[] outward = {Math.cos(angle), slope / Math.max(1e-6, corners[10] - corners[1]), Math.sin(angle)};
            if (isSideVisible(painter, mid, outward, visibleSides)) return toQuarters(painter.getNearFade(mid));
            return 0;
        });
    }
}
