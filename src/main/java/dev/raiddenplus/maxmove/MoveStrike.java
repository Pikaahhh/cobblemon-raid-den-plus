package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveStrike extends Move {
    static final double CHARGE = 6 / 60.0;
    static final double AURA = 11 / 60.0;
    static final double STAMP = 31 / 60.0;
    static final double GROUND = 117 / 60.0;
    static final double ORB = 185 / 60.0;
    static final double COLUMN = 205 / 60.0;
    static final double SHARDS = 210 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int YELLOW = 0xFFE040;
    static final int CYAN = 0x70E8FF;
    static final int PINK = 0xFF78D8;
    static final int[] SPARKS = {YELLOW, CYAN, PINK, WHITE};

    private static final int CRACKS_Y = KIT_TOP + 1920;
    private static final int BEAM_Y = CRACKS_Y + 512;
    private static final int SPIKES_Y = CRACKS_Y + 640;
    private static final int GOLD_RIBBON_Y = CRACKS_Y + 896;
    static final int BEAM_CORE_Y = CRACKS_Y + 576;
    static final int CYAN_RIBBON_Y = CRACKS_Y + 912;
    private static final double[] CRACK_FRAME_STARTS = {0, 0.14, 0.34, 0.54, 0.80, ORB - GROUND - 0.06, ORB - GROUND + 0.06,
            SHOCKWAVE - GROUND + 0.05};
    private static final double[][] COLUMN_SHAPE_KEYS = {{0, 0.30}, {0.04, 0.62}, {0.09, 0.81}, {0.2, 0.88}, {0.45, 0.95}, {0.7, 1.0},
            {1, 1.04}};
    private static final double[][] COLUMN_THINNING_KEYS = {{0, 0.8}, {0.08, 0.22}, {0.21, 0.09}, {0.6, 0.05}, {0.85, 0.02}};
    private static final double[][] SPIKE_PROFILE = {{1.14, 1}, {1.04, 0.45}, {1, 0}};
    private static final Rings ROLLING_RINGS = new Rings(new double[][]{{0, WHITE}, {0.17, 0x20E0FF}, {0.8, 0xFF40FF}},
            new double[][]{{0, 0xFF4000}, {0.49, 0xFFFF00}, {0.76, 0xFF4000}});
    private static final Rings SHOCKWAVE_RINGS = new Rings(
            new double[][]{{0, 0x00FFFF}, {0.1, 0x00FFFF}, {0.21, 0x44FFB0}, {0.34, 0xFF60FF}, {0.52, 0xFFE040}},
            new double[][]{{0, 0xFF7F00}, {0.17, 0xFFFF00}, {0.34, 0xFFFF46}});

    MoveStrike() {
        this(userShot(0, STAMP, createPose(-20, 2.0, 0.22, 0.52, 58), createPose(-14, 1.9, 0.25, 0.52, 58)),
                userShot(STAMP, GROUND, createPose(-12, 2.2, 0.35, 0.45, 60), createPose(-24, 2.9, 0.7, 0.4, 62)),
                targetShot(GROUND, ORB + 0.12, createPose(30, 3.0, 3.9, 0, 60), createPose(40, 2.7, 3.5, 0, 60)),
                targetShot(ORB + 0.12, SHOCKWAVE, createPose(26, 3.9, 2.3, 0.9, 64), createPose(14, 4.9, 2.1, 1.35, 64)),
                endingShot(SHOCKWAVE, 6.3));
    }

    MoveStrike(Shot... shots) {
        super("Max Strike", 6.3, STAMP, flinchAt(ORB, SHOCKWAVE), shots, playOnHit("strike_shock", 6 / 60.0),
                playOnMiss("strike", 6 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        if (t < CHARGE || t > GROUND + 0.1) return;

        double userSize = scene.getUserSize();
        double flamesEnd = GROUND - 0.25;
        double sinceStamp = t - STAMP;
        double[] foot = scene.user.feet(0.02);
        drawWindUp(scene, painter, t, CHARGE, STAMP, HEAT_FLOOR, 0xF09010, 0xFFF07C, false, 1);
        drawFlames(scene, painter, t, AURA, flamesEnd, 0xFFA81C, 0xFFF07C, 8, 1.15, 701);
        drawFlames(scene, painter, t, AURA + 0.1, flamesEnd, 0x30B0E8, 0xD8FBFF, 4, 0.9, 704);
        drawCrackle(scene, painter, scene.user, t, 3, userSize * 0.035, 0.9 * fadeInOut(t, AURA, GROUND, 0.1, 0.2), 707, YELLOW, WHITE);
        if (sinceStamp < 0) return;
        drawGlowingFloor(painter, foot, userSize * 1.5 * easeOut(sinceStamp / 0.3), 0.6, HEAT_FLOOR,
                0.12 + 0.75 * sinceStamp / (GROUND - STAMP), 0xC02890, 0xFFB8EC, toQuarters((GROUND - t) / 0.2));
        painter.drawLight(add(foot, up(userSize * 0.1)), painter.limitGlowSize(foot, userSize * 0.7), WHITE,
                getFlashStrength(sinceStamp, 0.05, 0.25));
        for (int i = 0; i < 5; i++) {
            drawSpikes(painter, foot, userSize * 0.40, userSize * 1.55, userSize * 0.28, (sinceStamp - 0.26 * i) / 0.75, i * 2.2);
        }
        for (int i = 0; i < 12; i++) {
            double age = (sinceStamp - (0.35 + 0.75 * scene.hash(711, i))) / 0.55;
            if (age < 0 || age >= 1) continue;
            painter.phase = scene.hash(715, i);
            painter.drawPillar(ICE, pointAround(foot, scene.getSliceAngle(i, 1, 712, 12), userSize * (0.85 + 0.75 * scene.hash(713, i)),
                    foot[1]), userSize * 0.075, userSize * (0.28 + 0.30 * scene.hash(714, i)) * (age < 0.2 ? age / 0.2 : 1),
                    argb(CYAN, toQuarters(2 * (1 - age))), false);
        }

        painter.phase = 0;
        drawBurst(scene, painter, add(foot, up(0.08 * userSize)), userSize * 2.6, userSize * 2.4, 18, sinceStamp, 0.7, SPARK,
                0.05 * userSize, SPARKS, true, 716);
    }

    private static void drawSpikes(Painter painter, double[] foot, double startRadius, double endRadius, double height, double progress,
            double turn) {
        if (progress >= 0 && progress < 1) {
            drawCurvedWall(painter, SPIKE_PROFILE, foot, lerp(startRadius, endRadius, easeOut(progress)), height * (0.8 + 0.4 * progress),
                    turn, SPIKES_Y + 32 * (int) Math.min(7, 1 + progress * 7), 32, 32, 1, white(toQuarters(1.5 - progress)));
        }
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        if (t < GROUND) return;

        double targetSize = scene.getTargetSize(body);
        double sinceGround = t - GROUND;
        double sinceOrb = t - ORB;
        double lift = targetSize * 0.002;
        double[] foot = body.feet(0.02, lift);
        int frame = getStep(CRACK_FRAME_STARTS, sinceGround);
        drawMark(painter, foot, targetSize * 4.6 * (frame == 0 ? 0.9 : 1), 0.4, CRACKS_Y, frame,
                toQuarters(1 - smooth((t - SHOCKWAVE - 0.9) / 0.5)));
        drawRising(scene, painter, foot, targetSize * 2.6, targetSize * 0.9, sinceOrb < 0 ? 34 : 22, 0.5, t, GROUND + 0.35, SHOCKWAVE - 0.3,
                SPARK, targetSize * 0.055, new int[]{CYAN, YELLOW, PINK, WHITE}, 721);
        if (t >= GROUND + 0.2 && sinceOrb < 0) {
            double charge = smooth((t - GROUND - 0.2) / (ORB - GROUND - 0.2));
            Body orb = new Body(body.x(), body.y(), body.z(), targetSize * (0.4 + 0.8 * charge), targetSize * (0.8 + 1.4 * charge));
            drawCrackle(scene, painter, orb, t, 5, targetSize * 0.05, 0.95, 722, PINK, WHITE);
            painter.drawLightOn(body, 0.1, targetSize * (0.3 + 0.7 * charge * charge), 0xFFB8EC, 0.35 + 0.5 * charge);
        }

        if (sinceOrb >= 0) {
            double[] pos = painter.getPosInFront(body, 0.35);
            painter.drawLightOn(body, 0.35, targetSize * 1.7, WHITE, getFlashStrength(sinceOrb, 0.06, 0.35));
            drawCorona(painter, pos, painter.limitGlowSize(pos, targetSize * (0.6 + 2.2 * easeOut(sinceOrb / 0.35))), t,
                    argb(0xFFD8F4, toQuarters(1 - sinceOrb / 0.4) * painter.getNearFade(pos)));
            drawBurst(scene, painter, body.atHeight(0.3), targetSize * 6, 0, 22, sinceOrb, 0.4, STREAK, targetSize * 0.22,
                    new int[]{WHITE, PINK, YELLOW, CYAN}, true, 723);
            for (int i = 0; i < 7 && ORB + 0.26 * i < SHOCKWAVE - 0.35; i++) {
                drawSpikes(painter, foot, targetSize, targetSize * (1.9 + 0.25 * (i % 3)), targetSize * (0.85 - 0.1 * (i % 3)),
                        (sinceOrb - 0.26 * i) / 0.7, i * 1.7);
            }
            drawRocks(scene, painter, body, sinceOrb, targetSize, 7, 0.1, 1.0, 0xFF8A7C90, 724);
        }

        if (t >= SHARDS && t < SHOCKWAVE + 0.1) {
            for (int i = 0; i < 4; i++) {
                drawWave(painter, add(foot, up(lift)), targetSize * 3.6, (t - SHARDS - 0.32 * i) * 1.3, ROLLING_RINGS, i * 1.3,
                        toQuarters((SHOCKWAVE + 0.1 - t) / 0.2));
            }
        }
        drawColumn(scene, painter, body, t, targetSize);
        drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0xFFFFD2, SPARK, 0xE0FCFF, SHOCKWAVE_RINGS);
    }

    private static void drawColumn(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceColumn = t - COLUMN;
        double sinceShockwave = t - SHOCKWAVE;
        if (sinceColumn < 0 || sinceShockwave > 1.1) return;

        double radius;
        if (sinceShockwave >= 0) {
            radius = targetSize * 1.05 * interpolateKeys(COLUMN_THINNING_KEYS, sinceShockwave);
        } else {
            radius = targetSize * 1.05 * (0.55 + 0.45 * easeOut(sinceColumn / 0.5)) * (1 + 0.04 * Math.sin(Math.floor(t * 20) * 2.1));
        }

        double height = targetSize * (sinceShockwave >= 0 ? 9 : lerp(0.7, 7.5, smooth((sinceColumn - 0.08) / 0.55)));
        int pieces = Math.max(3, (int) Math.round(height / Math.max(height / 40, Math.max(radius, targetSize * 0.25) * 0.40)));
        TubeRadius radiusAt = (i, texel, around) -> {
            if (sinceShockwave >= 0) return radius;
            double heightShare = (double) i / pieces;
            double closing = 1 - smooth((sinceColumn - 0.35) / 0.3);
            return radius * interpolateKeys(COLUMN_SHAPE_KEYS, heightShare * height / (targetSize * 7.5)) * lerp(1,
                    Math.sqrt(clamp01((1 - heightShare) * height / radius * 1.6)), closing)
                    * Math.min(1, 0.25 + Math.sqrt(heightShare * height / Math.max(1e-6, radius)) * 1.1);
        };
        double[][] points = createLine(body.feet(0.03), body.feet(height), pieces);
        double spin = Math.floor(t * 30) * 0.05;
        int colour = white(sinceShockwave < 0 ? 1 : toQuarters((1.1 - sinceShockwave) / 0.3));
        drawTube(painter, points, (i, texel, around) -> radiusAt.getRadius(i, texel, around) * 0.66, BEAM_CORE_Y, t * 170, spin, colour);
        drawTube(painter, points, radiusAt, BEAM_Y, t * 110, -spin, colour);
        if (sinceShockwave >= 0) return;
        painter.drawLightOn(body, 0.2, targetSize * 1.5, YELLOW, 0.5 * toQuarters(sinceColumn / 0.2));
        for (int i = 0; i < 7; i++) {
            double cycles = sinceColumn / 0.8 - i / 7.0;
            double progress = fraction(cycles);
            if (cycles < 0) continue;
            long cycleId = (long) Math.floor(cycles) * 16 + i;
            double ribbonHeight = targetSize * (0.25 + 0.5 * scene.hash(731, cycleId) + 2.6 * progress);
            double halfSize = targetSize * 0.26 * Math.sin(Math.PI * Math.min(1, 0.15 + progress));
            drawCurlingRibbon(painter, body, ribbonHeight, radius * (1.10 + 0.55 * progress), scene.randomAngle(733, cycleId) + t * 7,
                    2.2 + 1.2 * scene.hash(732, cycleId), halfSize, targetSize * 0.8, i % 3 == 2 ? CYAN_RIBBON_Y : GOLD_RIBBON_Y, t,
                    toQuarters(2.2 * (1 - progress)));
        }

        for (int i = 0; i < 18; i++) {
            double cycles = sinceColumn / 0.6 - scene.hash(741, i);
            double progress = fraction(cycles);
            double angle = scene.randomAngle(742, (long) Math.floor(cycles) * 32 + i) + 3 * progress;
            if (cycles >= 0) {
                int rgb = 0xFFB81C;
                if (i % 3 == 0) rgb = CYAN;
                else if (i % 3 == 1) rgb = YELLOW;
                painter.drawTurned(SHARD, body.pointAround(angle, radius * (1.15 + 0.6 * progress),
                        body.y() + targetSize * (0.2 + 4.2 * progress)), targetSize * 0.13 * (3 - Math.floor(progress * 3)) / 3,
                        Math.floor(angle * 4 + progress * 8) * 0.4, argb(rgb, 1), false);
            }
        }
    }

    static void drawCurlingRibbon(Painter painter, Body body, double height, double radius, double startAngle, double angleSpan,
            double maxHalfWidth, double rise, int stripY, double t, double alpha) {
        drawBand(painter, 16, stripY, 12, t * 60, white(alpha), progress -> {
            double angle = startAngle + angleSpan * progress;
            double halfWidth = maxHalfWidth * Math.sin(Math.PI * Math.pow(progress, 0.6));
            double distance = radius * (1 + 0.25 * (1 - progress));
            double y = body.y() + height + rise * (progress - 0.5);
            return new double[][]{body.pointAround(angle, distance, y + halfWidth),
                    body.pointAround(angle, distance + halfWidth * 0.4, Math.max(body.y() + 0.05, y - halfWidth))};
        });
    }
}
