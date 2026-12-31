package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveMindstorm extends Move {
    static final double CHARGE = 1 / 60.0;
    static final double CIRCLE = 42 / 60.0;
    static final double SHOT = 73 / 60.0;
    static final double DOWN = 112 / 60.0;
    static final double RINGS_LAND = 132 / 60.0;
    static final double BEAMS = 215 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int PINK = 0xFF4CC8;
    static final int HOT_PINK = 0xFF78E0;
    static final int PALE = 0xFFD0F4;
    static final int CYAN = 0x5CF0FF;
    static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, CYAN, 0xB48CFF};
    private static final int YELLOW = 0xFFE850;

    private static final int TORUS_Y = 640 * CELL_SIZE;
    private static final int FLOOR_Y = TORUS_Y + 64;
    private static final int FRINGE_Y = TORUS_Y + 576;
    private static final int SHAFT_Y = TORUS_Y + 704;
    private static final int SHAFT_LIGHT_Y = TORUS_Y + 768;
    private static final int LINES_Y = TORUS_Y + 832;
    private static final int WHIRL_Y = TORUS_Y + 960;
    private static final int SPARKLE_Y = TORUS_Y + 1024;

    private static final double[][] FRINGE_PROFILE = {{1.10, 1}, {1.03, 0.45}, {1, 0}};
    private static final double[][] LINES_PROFILE = {{1.03, 1}, {1, 0}};
    private static final double[][] FAN_PROFILE = {{1.65, 1}, {1.25, 0.5}, {1, 0}};
    private static final double[][] SHAFT_COLOURS = {{0, YELLOW}, {0.10, 0xA0FF50}, {0.25, 0x30F080}, {0.40, 0x30E0F0}, {0.52, 0xFF50E8},
            {0.68, 0xFF40D0}, {0.80, 0x6080FF}, {0.92, 0x40F0A0}, {1, 0x40F0A0}};
    private static final Rings FIELD_RINGS = new Rings(new double[][]{{0, PINK}}, new double[][]{{0, PALE}});
    private static final Rings SHOCKWAVE_RINGS = new Rings(
            new double[][]{{0, 0x00FFFF}, {0.1, 0x00FFFF}, {0.21, 0x44FFB0}, {0.34, 0xFF50FF}, {0.52, 0xFFE040}},
            new double[][]{{0, 0xFF7F00}, {0.17, 0xFFFF00}, {0.34, 0xFFFF46}});

    MoveMindstorm() {
        this(userShot(0, SHOT - 0.02, createPose(6, 2.3, 0.35, 0.78, 60), createPose(3, 2.5, 0.35, 0.95, 60)),
                userShot(SHOT - 0.02, DOWN, createPose(30, 2.6, 0.5, 1.05, 66, 0.1), createPose(36, 3.0, 0.6, 1.25, 66, 0.2)),
                targetShot(DOWN, BEAMS, createPose(26, 5.2, 1.4, 1.5, 64), createPose(18, 4.9, 1.6, 1.2, 64)),
                targetShot(BEAMS, SHOCKWAVE, createPose(14, 4.6, 1.2, 1.2, 66), createPose(8, 5.2, 1.5, 1.7, 66)),
                endingShot(SHOCKWAVE, 6.1));
    }

    MoveMindstorm(Shot... shots) {
        super("Max Mindstorm", 6.1, SHOT, flinchAt(RINGS_LAND, SHOCKWAVE), shots, playAlways("mindstorm", 4 / 60.0),
                playOnHit("mindstorm_shock", 250 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double[] abovePos = add(scene.user.feet(scene.user.height(), scene.getUserSize() * 0.28),
                mul(mul(scene.forward, scene.getUserSize()), 0.25));
        if (t <= DOWN + 0.2) drawCharge(scene, painter, t, abovePos);
        if (t > BEAMS + 0.4) return;
        for (int i = 0; i < 6; i++) {
            if (t >= SHOT + 0.10 * i) drawRing(scene, painter, scene.getTarget(), t, abovePos, i);
        }
    }

    private static void drawCharge(Scene scene, Painter painter, double t, double[] abovePos) {
        double userSize = scene.getUserSize();
        double opacity = toQuarters((SHOT + 0.45 - t) / 0.3);
        double sinceCircle = t - CIRCLE;
        drawWindUp(scene, painter, t, CHARGE, SHOT, FLOW_FLOOR, 0xE03CC0, 0xFFC8F4, false, 1);
        double[] behind = add(abovePos, mul(scene.forward, -userSize * 0.12));
        drawPlane(painter, behind, scene.getUprightAxes(userSize * 0.46 * easeOut((t - CHARGE) / 0.45), -Math.floor(t * 20) * 0.16),
                64 * getLoopFrame(t, 10, 4), WHIRL_Y, 64, opacity * painter.getNearFade(behind));
        if (t < CIRCLE + 0.35) {
            double[] pos = lerp(scene.getMoveStart(0.15), abovePos, smooth((t - 0.1) / (CIRCLE - 0.15)));
            double strength = fadeInOut(t, CHARGE, CIRCLE + 0.35, 0.1, 0.15);
            drawSquare(painter, pos, painter.limitGlowSize(pos, userSize * (0.34 + 0.16 * smooth(t / CIRCLE)) * strength),
                    Math.floor(t * 12) * 0.4, 64 * getLoopFrame(t, 12, 4), SPARKLE_Y, 64, painter.getNearFade(pos));
            painter.drawLight(pos, painter.limitGlowSize(pos, userSize * 0.22 * strength), HOT_PINK, 0.6 * strength);
        }

        drawBurst(scene, painter, abovePos, userSize * 1.9, 0, 26, sinceCircle, 0.7, STREAK, userSize * 0.05,
                new int[]{WHITE, CYAN, YELLOW, HOT_PINK}, true, 1501);
        if (sinceCircle < 0 || opacity <= 0) return;
        double radius = userSize * 0.52 * (easeOut(sinceCircle / 0.3) + 0.12 * Math.sin(Math.min(1, sinceCircle / 0.45) * Math.PI));
        drawTorus(painter, abovePos, radius, radius * 0.17, add(scene.forward, up(-0.12)), Math.floor(t * 30) * 0.12, TORUS_Y,
                white(opacity));
        drawCorona(painter, abovePos, painter.limitGlowSize(abovePos, userSize * (0.5 + 0.8 * easeOut(sinceCircle / 0.3))), t,
                argb(PALE, toQuarters(1 - sinceCircle / 0.3) * painter.getNearFade(abovePos)));
    }

    private static void drawRing(Scene scene, Painter painter, Body body, double t, double[] from, int i) {
        double userSize = scene.getUserSize();
        double targetSize = scene.getTargetSize(body);
        double shotAt = SHOT + 0.10 * i;
        double landsAt = DOWN + 0.30 + 0.07 * i;
        double progress = smooth((t - shotAt) / (landsAt - shotAt));
        double sinceLanding = t - landsAt;
        double[] top = add(lerp(from, body.atHeight(0.5), 0.5), up(Math.max(userSize * 2.2, targetSize * 1.3)));
        double[] end = body.feet(targetSize * (1.15 + 0.72 * i));
        double[] flatAxis = {0.10 + 0.16 * Math.sin(t * 2.2 + i * 1.1), 1, 0.22 + 0.12 * Math.cos(t * 1.9 + i * 0.9)};
        double[] flightDirection = normalise(sub(getCurvePoint(from, top, end, Math.min(1, progress + 0.03)),
                getCurvePoint(from, top, end, Math.max(0, progress - 0.03))));
        double radius = lerp(userSize * 0.52, targetSize * (2.25 - 0.25 * i), progress) * (1 + 0.03 * Math.sin(t * 5 + i));
        double fadeOut = smooth((t - BEAMS + 0.10 - 0.05 * i) / 0.35);
        drawTorus(painter, add(getCurvePoint(from, top, end, progress), up(targetSize * 1.6 * fadeOut)), radius * (1 - 0.8 * fadeOut),
                radius * lerp(0.17, 0.125, progress), normalise(lerp(flightDirection, flatAxis, smooth((progress - 0.45) / 0.5))),
                Math.floor(t * 30) * 0.09 * (i % 2 == 0 ? 1 : -1) + i, TORUS_Y + 32 * (i % 2), white(toQuarters(1.25 - fadeOut)));
        if (sinceLanding >= 0 && sinceLanding < 0.35 && i == 0) {
            drawWave(painter, body.feet(0.03), targetSize * 3.4, sinceLanding * 2.5, FIELD_RINGS, 0, toQuarters(1.2 - sinceLanding / 0.35));
        }
    }

    private static int getFloorFrame(double t) {
        double sinceLanding = t - RINGS_LAND;
        int flicker = getLoopFrame(t, 7, 2);
        if (sinceLanding < 0.36) {
            if (sinceLanding < 0.08) return 0;
            return sinceLanding < 0.20 ? 1 : 2;
        }
        if (t >= BEAMS && t < SHOCKWAVE) {
            return flicker == 0 ? 5 : 3;
        }
        if (t < SHOCKWAVE + 0.6) return 3 + flicker;
        return t < SHOCKWAVE + 0.95 ? 6 : 7;
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double floorSize = targetSize * 4.1;
        double sinceLanding = t - RINGS_LAND;
        if (sinceLanding < 0) return;

        double[] foot = body.feet(0.02, targetSize * 0.002);
        drawMark(painter, foot, floorSize, Math.floor(t * 12) * 0.035, FLOOR_Y, getFloorFrame(t),
                toQuarters(1 - smooth((t - SHOCKWAVE - 1.0) / 0.3)));
        painter.drawLightOn(body, 0.2, targetSize * 1.5, PALE, getFlashStrength(sinceLanding, 0.06, 0.35));
        double rise = smooth((sinceLanding - 0.25) / 0.2);
        if (rise > 0) {
            drawCurvedWall(painter, FRINGE_PROFILE, foot, floorSize * 0.80, targetSize * 0.62 * rise, Math.floor(t * 12) * 0.035,
                    FRINGE_Y + 32 * getLoopFrame(t, 9, 4), 32, 32, 1, white(toQuarters((SHOCKWAVE + 0.15 - t) / 0.15)));
        }

        for (int i = 0; i < 3 && t < SHOCKWAVE + 0.15; i++) {
            double cycles = (sinceLanding - 0.3) / 0.7 - i / 3.0;
            double progress = fraction(cycles);
            if (cycles < 0 || t - progress * 0.7 > SHOCKWAVE - 0.4) continue;
            long cycleId = (long) Math.floor(cycles) * 3 + i;
            drawCurvedWall(painter, LINES_PROFILE, add(foot, up(targetSize * 1.3 * progress * progress)),
                    floorSize * (0.30 + 0.16 * (cycleId % 3)), targetSize * (t < BEAMS ? 1.5 : 2.4) * easeOut(progress * 2.5), cycleId * 1.7,
                    LINES_Y + 64 * (int) (cycleId & 1), 64, 32, 2, white(toQuarters(2.4 * (1 - progress))));
        }

        drawRising(scene, painter, foot, floorSize * 0.8, targetSize * 2.2, 34, 0.8, t, RINGS_LAND + 0.1, SHOCKWAVE + 0.5, SPARK,
                targetSize * 0.06, new int[]{WHITE, CYAN, YELLOW, PALE}, 1511);
        if (t >= BEAMS) drawColumn(scene, painter, body, t, targetSize);
        drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0xFFFFD2, SPARK, 0xFFE0F8, SHOCKWAVE_RINGS);
    }

    static void drawBeam(Painter painter, double[] from, double[] to, double halfWidth, double flare, double slide, int rgb) {
        double length = lengthOf(sub(to, from));
        if (halfWidth <= 0 || length <= 0) return;
        double[] side = normalise(cross(sub(to, from), sub(painter.cameraPos, mul(add(from, to), 0.5))));
        int pieces = (int) Math.max(3, Math.min(12, Math.round(length / (halfWidth * 2))));
        double[][] leftEdge = createLine(from, to, pieces);
        double[][] rightEdge = createLine(from, to, pieces);
        for (int i = 0; i <= pieces; i++) {
            double[] offset = mul(side, halfWidth * lerp(1, flare, (double) i / pieces));
            leftEdge[i] = add(leftEdge[i], offset);
            rightEdge[i] = sub(rightEdge[i], offset);
        }
        drawBand(painter, leftEdge, rightEdge, SHAFT_Y + 4, 16, slide, argb(rgb, 1));
        drawBand(painter, leftEdge, rightEdge, SHAFT_LIGHT_Y + 4, 16, slide, UNTINTED);
    }

    private static void drawColumn(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceBeams = t - BEAMS;
        double sinceShockwave = t - SHOCKWAVE;
        double thinning = sinceShockwave < 0 ? 1 : 1 - smooth(sinceShockwave / 0.3);
        double flashStrength = getFlashStrength(sinceBeams, 0.06, 0.4);
        double[] foot = body.feet(0.03);
        double[] mid = painter.getPosInFront(body, 0.4);
        painter.drawLightOn(body, 0.4, targetSize * 1.6, WHITE, flashStrength);
        drawCorona(painter, mid, painter.limitGlowSize(mid, targetSize * (0.6 + 2.2 * easeOut(sinceBeams / 0.4))), t,
                argb(YELLOW, toQuarters(flashStrength) * painter.getNearFade(mid)));
        if (thinning <= 0) return;
        double radius = targetSize * 0.74 * (0.4 + 0.6 * easeOut(sinceBeams / 0.35)) * (1 + 0.05 * Math.sin(Math.floor(t * 20) * 2.1))
                * thinning;
        drawShaft(painter, foot, targetSize * 8.5 * easeOut(sinceBeams / 0.3), radius, t,
                getKeyedColour(SHAFT_COLOURS, clamp01(sinceBeams / (SHOCKWAVE - BEAMS))));
        for (int i = 0; i < 6; i++) {
            double[] dir = getDirection(scene.getSliceAngle(i, 0.5, 1521, 6), 0);
            double[] from = add(foot, mul(dir, targetSize * (0.9 + 0.5 * scene.hash(1522, i))));
            double height = targetSize * (3.2 + 2.6 * scene.hash(1524, i)) * easeOut((sinceBeams - 0.05 * i) / 0.3);
            double[] to = add(from, add(mul(mul(dir, height), 0.10 + 0.14 * scene.hash(1523, i)), up(height)));
            drawBeam(painter, from, to, targetSize * (0.13 + 0.08 * scene.hash(1525, i)) * thinning, 1.5, t * 150 + 40 * i, RAINBOW[i % 5]);
        }

        for (int i = 0; i < 3 && sinceShockwave < 0; i++) {
            double cycles = sinceBeams / 0.5 - i / 3.0;
            double progress = fraction(cycles);
            long cycleId = (long) Math.floor(cycles) * 3 + i;
            if (cycles >= 0) {
                drawCurvedWall(painter, FAN_PROFILE, foot, targetSize * (0.75 + 0.45 * (cycleId % 3)),
                        targetSize * (2.2 + 1.2 * (cycleId % 2)) * easeOut(progress * 2), cycleId * 2.3, LINES_Y + 64 * (int) (cycleId & 1),
                        64, 32, 2, white(toQuarters(2.2 * (1 - progress))));
            }
        }

        if (sinceShockwave < 0) {
            for (int i = 0; i < 4; i++) {
                double cycles = sinceBeams / 0.7 - i / 4.0;
                double progress = fraction(cycles);
                if (cycles >= 0) {
                    MoveStrike.drawCurlingRibbon(painter, body, targetSize * (0.8 + 3.6 * progress), targetSize * (1.0 + 0.9 * progress),
                            i * 1.9 + t * 5, 2.4, targetSize * 0.22 * Math.sin(Math.PI * Math.min(1, 0.15 + progress)), targetSize * 0.9,
                            MoveStrike.CYAN_RIBBON_Y, t, toQuarters(2.2 * (1 - progress)));
                }
            }
        }
        drawBurst(scene, painter, body.atHeight(0.3), targetSize * 5, 0, 24, sinceBeams, 0.5, STREAK, targetSize * 0.12, RAINBOW,
                true, 1531);
    }

    private static void drawShaft(Painter painter, double[] foot, double height, double radius, double t, int rgb) {
        if (height <= 0) return;
        int pieces = (int) Math.max(3, Math.min(30, Math.round(height / Math.max(radius * 0.42, height / 30))));
        double[][] points = createLine(foot, add(foot, up(height)), pieces);
        TubeRadius radiusAt = (i, texel, around) -> radius * lerp(1, 1.15, (double) i / pieces);
        drawTube(painter, points, (i, texel, around) -> radiusAt.getRadius(i, texel, around) * 0.60, MoveStrike.BEAM_CORE_Y, t * 170, 0,
                argb(mixRgb(rgb, WHITE, 0.55), 1));
        drawTube(painter, points, radiusAt, SHAFT_Y, t * 120, -Math.floor(t * 30) * 0.05, argb(rgb, 1));
        drawTube(painter, points, radiusAt, SHAFT_LIGHT_Y, t * 150, -Math.floor(t * 30) * 0.05, UNTINTED);
    }
}
