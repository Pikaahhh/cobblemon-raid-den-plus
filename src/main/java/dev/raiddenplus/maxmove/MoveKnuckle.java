package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveKnuckle extends Move {
    static final double AURA = 2 / 60.0;
    static final double PUNCH = 41 / 60.0;
    static final double GLINT = 78 / 60.0;

    static final double FIST_START = 111 / 60.0;
    static final double HIT = 189 / 60.0;
    static final double SHOCKWAVE = 289 / 60.0;

    static final int ORANGE = 0xFF8A1E;
    static final int GOLD = 0xFFD040;
    static final int PALE = 0xFFF2B0;

    static final int[] RAINBOW = {0xFF5A5A, 0xFFB040, 0xFFF060, 0x7CFF8A, 0x6AD8FF, 0xB48CFF, 0xFF8AE0};
    static final int[] EMBERS = {GOLD, ORANGE, PALE};
    private static final double BLAST = 194 / 60.0;

    private static final int SKIN_Y = KIT_TOP + 2848;
    private static final int SHARDS_Y = SKIN_Y + 64;
    private static final int FIRE_Y = SKIN_Y + 128;
    private static final int FIRE_CORE_Y = SKIN_Y + 192;
    private static final int BLOW_Y = SKIN_Y + 256;
    private static final int CRATER_Y = SKIN_Y + 448;
    private static final double[] CRATER_FRAME_STARTS = {0, 0.05, 0.13, 0.35, 0.75, 1.15, SHOCKWAVE - BLAST + 0.02,
            SHOCKWAVE - BLAST + 0.35};
    private static final double[][] BLAST_PROFILE = {{1.55, 1}, {1.22, 0.55}, {1, 0}};
    private static final double[][] BEAM_WIDTH_KEYS = {{0, 0.1}, {0.08, 0.42}, {0.45, 0.36}, {0.9, 0.14}, {1.5, 0.06}, {2.2, 0.05},
            {2.7, 0.0}};
    private static final Rings FIRE_RINGS = new Rings(new double[][]{{0.05, 0xFFE890}, {0.17, 0xFF6900}, {0.45, 0xFF3200}},
            new double[][]{{0, 0xFFFF00}, {0.25, 0xFFB020}});

    // The blocks that make up the giant fist. Each one goes from and to in x, y and z, then how bright it is
    private static final double[][] FIST_BLOCKS = {{-0.92, 0.92, -0.12, 0.50, -1.35, -0.45, 0.86},
            {-0.60, 0.60, -0.02, 0.40, -1.80, -1.35, 0.72}, {-0.93, -0.53, -0.46, 0.38, -0.41, 0.00, 1.0},
            {-0.44, -0.04, -0.50, 0.50, -0.41, 0.13, 1.0}, {0.05, 0.45, -0.52, 0.54, -0.41, 0.17, 1.0},
            {0.54, 0.94, -0.48, 0.46, -0.41, 0.06, 1.0}, {-0.91, -0.55, -0.46, -0.16, -0.98, -0.45, 0.80},
            {-0.42, -0.06, -0.50, -0.16, -0.98, -0.45, 0.80}, {0.07, 0.43, -0.50, -0.16, -0.98, -0.45, 0.80},
            {0.56, 1.06, -0.60, -0.16, -1.20, -0.45, 0.92}, {0.10, 1.00, -0.80, -0.56, -0.36, -0.06, 0.95}};
    private static final double[] FACE_SHADES = {0.62, 0.62, 1.0, 0.46, 0.90, 0.62};
    private static final double SKIN_PIXELS_PER_BLOCK = 14;
    private static final double[] WALL_STARTS = {0, 0.10, 0.45, 0.85};
    private static final double[] WALL_HEIGHTS = {1.5, 1.0, 0.7, 0.7};
    private static final int[] BEAM_COLOURS = {WHITE, PALE, 0xFFC030};

    MoveKnuckle() {
        this(userShot(0, PUNCH - 0.03, createPose(12, 1.9, 0.3, 0.52, 58), createPose(8, 1.6, 0.35, 0.55, 58)),
                userShot(PUNCH - 0.03, GLINT, createPose(6, 2.1, 0.3, 0.55, 62), createPose(2, 2.35, 0.35, 0.55, 62)),
                targetShot(GLINT, HIT - 0.6, createPose(20, 4.4, 0.35, 2.7, 64), createPose(24, 4.6, 0.5, 2.3, 64)),
                targetShot(HIT - 0.6, HIT, createPose(22, 4.6, 1.3, 1.5, 62), createPose(20, 4.0, 1.3, 0.8, 62)),
                targetShot(HIT, SHOCKWAVE, createPose(18, 4.0, 2.0, 0.6, 64), createPose(10, 5.0, 2.4, 0.7, 64)),
                endingShot(SHOCKWAVE, 6.4));
    }

    MoveKnuckle(Shot... shots) {
        super("Max Knuckle", 6.4, PUNCH, flinchAt(HIT, SHOCKWAVE), shots, playAlways("knuckle", 10 / 60.0),
                playOnHit("knuckle_shock", 258 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        double userSize = scene.getUserSize();
        double sincePunch = t - PUNCH;
        if (t > GLINT + 0.3) return;

        drawWindUp(scene, painter, t, AURA, PUNCH, HEAT_FLOOR, 0xE85008, 0xFFD040, sincePunch < 0, 1.25);
        if (sincePunch < 0) return;
        double[] fist = scene.getMoveStart(0.15);
        double nearFade = painter.getNearFade(fist);
        double opacity = toQuarters((GLINT - t) / 0.2);
        double spread = easeOut(sincePunch / 0.45);
        painter.drawGlow(fist, userSize * 0.34, PALE, fadeInOut(t, PUNCH, PUNCH + 0.35, 0.03, 0.25));
        for (int i = 0; i < 2; i++) {
            double progress = (sincePunch - 0.10 * i) / 0.4;
            if (progress >= 0 && progress < 1) {
                drawCorona(painter, fist, painter.limitGlowSize(fist, userSize * (0.25 + 0.75 * easeOut(progress))), t + i,
                        argb(i == 0 ? PALE : ORANGE, toQuarters(1.2 - progress) * nearFade));
            }
        }

        for (int i = 0; i < 26; i++) {
            double[] dir = normalise(add(scene.getUprightAxes(1, scene.getSliceAngle(i, 1, 311, 26))[0],
                    mul(scene.forward, 0.1 + 0.5 * scene.hash(312, i))));
            double length = userSize * (0.75 + 0.85 * scene.hash(313, i));
            double[] tip = add(fist, mul(dir, length * spread));
            double halfSize = userSize * (0.10 + 0.09 * scene.hash(314, i)) * (4 - Math.floor(clamp01(sincePunch / 0.6) * 3.99)) / 4;
            double angle = Math.floor(sincePunch * 12) * 0.35 * (i % 4 == 0 ? 1 : -1) + i;
            if (i % 2 == 0) {
                drawSquare(painter, tip, halfSize, angle, 64 * (i / 2 % 4), SHARDS_Y, 64, opacity * toQuarters(painter.getNearFade(tip)));
            } else {
                painter.drawRibbon(STREAK, add(fist, mul(dir, length * 0.35 * spread)), add(fist, mul(dir, length * 1.25 * spread)),
                        userSize * 0.045, argb(i % 3 == 0 ? WHITE : RAINBOW[i / 2 % 7],
                        0.95 * fadeInOut(t, PUNCH, PUNCH + 0.5, 0.03, 0.3) * painter.getNearFade(tip)), true);
            }
        }
        drawBurst(scene, painter, fist, userSize * 2.6, userSize * 1.5, 20, sincePunch, 0.6, SPARK, userSize * 0.04, RAINBOW, true, 315);
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceBlast = t - BLAST;
        double lift = targetSize * 0.002;
        drawFallingFist(scene, painter, body, t, targetSize);
        if (t < HIT) return;
        painter.drawLightOn(body, 0.3, targetSize * 1.8, PALE, sinceBlast < 0 ? (t - HIT) / (BLAST - HIT) : 1 - sinceBlast / 0.4);
        if (sinceBlast < 0) return;
        double[] foot = body.feet(0.02, lift);
        double[] mid = painter.getPosInFront(body, 0.3);
        if (sinceBlast < 0.4) {
            drawCorona(painter, mid, painter.limitGlowSize(mid, targetSize * (0.8 + 2.4 * easeOut(sinceBlast / 0.35))), t,
                    argb(PALE, toQuarters(1.1 - sinceBlast / 0.4) * painter.getNearFade(mid)));
        }

        drawMark(painter, foot, targetSize * 4.8, 0.3, CRATER_Y, getStep(CRATER_FRAME_STARTS, sinceBlast),
                toQuarters(1 - smooth((t - SHOCKWAVE - 1.1) / 0.4)));
        for (int i = 0; i < 4; i++) {
            double progress = (sinceBlast - WALL_STARTS[i]) / (i < 2 ? 0.75 : 0.65);
            if (progress < 0 || progress >= 1) continue;
            double radius = targetSize * (lerp(0.7, 2.2 + 0.45 * i, easeOut(progress)) - (i > 1 ? 0.6 : 0));
            double height = targetSize * WALL_HEIGHTS[i]
                    * (progress < 0.12 ? 0.4 + 5 * progress : 1.06 - 0.5 * progress);
            drawCurvedWall(painter, BLAST_PROFILE, foot, radius, height, i * 2.4, BLOW_Y + 32 * (int) (progress * 6), 32, 32, 1,
                    white(toQuarters(1.5 - progress)));
        }

        if (t < SHOCKWAVE + 0.1) {
            for (int i = 0; i < 3; i++) {
                drawWave(painter, add(foot, up(lift)), targetSize * 4.2, (sinceBlast - 0.3 * i) * 1.5, FIRE_RINGS, i * 1.3,
                        toQuarters((SHOCKWAVE + 0.1 - t) / 0.2));
            }
        }
        drawBeams(scene, painter, body, t, targetSize);
        if (sinceBlast < 1.3) {
            for (int i = 0; i < 16; i++) {
                double speed = targetSize * (2.0 + 1.8 * scene.hash(332, i));
                double y = targetSize * (2.6 + 2.6 * scene.hash(333, i)) * sinceBlast - targetSize * 3.6 * sinceBlast * sinceBlast;
                if (y < -0.1) continue;
                double[] pos = body.pointAround(scene.getSliceAngle(i, 1, 331, 16), speed * sinceBlast + targetSize * 0.4,
                        body.y() + y + targetSize * 0.1);
                drawSquare(painter, pos, targetSize * (0.16 + 0.16 * scene.hash(334, i)),
                        Math.floor(sinceBlast * 12) * 0.5 * (i % 2 == 0 ? 1 : -1) + i, 64 * (i % 4), SHARDS_Y, 64,
                        toQuarters(painter.getNearFade(pos)));
            }
        }

        drawRocks(scene, painter, body, sinceBlast, targetSize, 10, 0.1, 1.0, 0xFF6E6058, 335);
        drawRising(scene, painter, foot, targetSize * 2.6, targetSize * 1.6, 30, 0.8, t, BLAST + 0.3, SHOCKWAVE + 0.3, SPARK,
                targetSize * 0.055, EMBERS, 351);
        drawShock(scene, painter, t - SHOCKWAVE, 3.6, 0xFFFF46, SPARK, 0xFFD040, FIRE_RINGS);
    }

    private static void drawFallingFist(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double[] start = add(body.feet(targetSize * 4.2),
                add(mul(scene.sideways, -targetSize * 2.6), mul(scene.forward, targetSize * 0.6)));
        double glint = fadeInOut(t, GLINT, FIST_START + 0.1, 0.08, 0.2);
        if (glint > 0) {
            painter.drawTurned(FLASH, start, targetSize * 0.8 * glint, Math.floor(t * 12) * 0.2, UNTINTED, true);
            drawCorona(painter, start, targetSize * 0.45 * glint, t, argb(GOLD, toQuarters(glint)));
            painter.drawLight(start, targetSize * 0.4, GOLD, glint);
        }

        if (t < FIST_START || t >= HIT + 0.06) return;

        double progress = Math.min(1, (t - FIST_START) / (HIT - FIST_START));
        double halfSize = targetSize * (0.75 + 0.45 * smooth(progress));
        double[] to = add(body.atHeight(0.25), mul(scene.sideways, targetSize * 0.1));
        double[] direction = normalise(sub(to, start));
        double[] pos = lerp(start, to, easeIn(progress) * 0.75 + progress * 0.25);
        drawFist(painter, pos, halfSize, direction, t);
        double trailLength = Math.min(lengthOf(sub(pos, start)) + halfSize * 1.2, halfSize * 5.5);
        int pieces = (int) Math.max(4, Math.min(16, Math.round(trailLength / (halfSize * 0.36))));
        double[][] trail = createLine(sub(pos, mul(direction, halfSize * 0.85)),
                sub(pos, mul(direction, halfSize * 0.85 + trailLength)), pieces);
        TubeRadius trailRadius = (i, texel, around) -> {
            double trailProgress = (double) i / pieces;
            double puff = 0.10 * Math.sin(texel / STRIP_LENGTH * 2 * Math.PI * 5 + Math.round(around * 4) * 1.6);
            return halfSize * (trailProgress < 0.16 ? 0.70 + 2.4 * trailProgress
                    : 1.08 - Math.pow((trailProgress - 0.16) / 0.84, 1.3)) * (1 + puff);
        };
        drawTube(painter, trail, (i, texel, around) -> trailRadius.getRadius(i, texel, around) * 0.72, FIRE_CORE_Y, t * 150,
                t * 2, UNTINTED);
        drawTube(painter, trail, trailRadius, FIRE_Y, t * 110, -t * 2, UNTINTED);
        double[] across = normalise(cross(direction, up(1))), up = cross(across, direction);
        for (int i = 0; i < 20; i++) {
            double cycles = t * 2.4 + scene.hash(321, i);
            double streakProgress = fraction(cycles);
            double distance = halfSize * (1.25 + 0.5 * scene.hash(323, i));
            double[] offset = getTurnedAxes(across, up, distance,
                    scene.getSliceAngle(i, 1, 322, (long) Math.floor(cycles) * 32 + i, 20))[0];
            double[] streakStart = add(sub(pos, mul(direction, halfSize * (4 * streakProgress - 1.2))), offset);
            if (dot(offset, normalise(sub(painter.cameraPos, pos))) <= halfSize * 0.35) {
                painter.drawRibbon(STREAK, streakStart, sub(streakStart, mul(direction, halfSize * 3.0)), halfSize * 0.07,
                        argb(i % 3 == 2 ? WHITE : 0x50D0FF, 0.9 * toQuarters(1.3 - streakProgress)), true);
            }
        }
    }

    private static void drawFist(Painter painter, double[] pos, double halfSize, double[] direction, double t) {
        double yaw = Math.atan2(-direction[0], direction[2]);
        double pitch = Math.atan2(-direction[1], Math.sqrt(direction[0] * direction[0] + direction[2] * direction[2]));
        double[][] axes = getTiltedAxes(yaw, pitch);
        for (double[] block : FIST_BLOCKS) {
            double[] mid = new double[3];
            double[] size = new double[3];
            for (int axis = 0; axis < 3; axis++) {
                mid[axis] = (block[axis * 2] + block[axis * 2 + 1]) / 2;
                size[axis] = (block[axis * 2 + 1] - block[axis * 2]) / 2;
            }
            double[] blockCentre = add(pos, mul(add(add(mul(axes[0], mid[0]), mul(axes[1], mid[1])), mul(axes[2], mid[2])), halfSize));
            painter.drawOutline(SOLID, blockCentre, (size[0] + 0.07) * halfSize, (size[1] + 0.07) * halfSize, (size[2] + 0.07) * halfSize,
                    yaw, pitch, 0xFFFFB030);
            for (int side = 0; side < 6; side++) {
                int axis = side / 2;
                int i = axis == 0 ? 2 : 0;
                int j = axis == 1 ? 2 : 1;
                double[] outward = mul(axes[axis], (side % 2 == 0 ? 1 : -1) * size[axis] * halfSize);
                double[] faceCentre = add(blockCentre, outward);
                if (dot(outward, sub(painter.cameraPos, faceCentre)) <= 0) continue;
                double brightness;
                if (side == 4 && block == FIST_BLOCKS[0]) brightness = 0.35;
                else brightness = FACE_SHADES[side];
                double x = 64 * getLoopFrame(t, 10, 4) + getSkinStart(mid[i] * SKIN_PIXELS_PER_BLOCK + 32, size[i] * SKIN_PIXELS_PER_BLOCK);
                double y = SKIN_Y + getSkinStart(mid[j] * SKIN_PIXELS_PER_BLOCK + 40, size[j] * SKIN_PIXELS_PER_BLOCK);
                drawPlane(painter, faceCentre, mul(axes[i], size[i] * halfSize), mul(axes[j], -size[j] * halfSize), x, y,
                        size[i] * 2 * SKIN_PIXELS_PER_BLOCK, size[j] * 2 * SKIN_PIXELS_PER_BLOCK, darken(UNTINTED, block[6] * brightness));
            }
        }
    }

    private static double getSkinStart(double mid, double halfSize) {
        double start = mid - halfSize;
        return Math.min(start - Math.floor(start / 64) * 64, 64 - halfSize * 2);
    }

    private static void drawBeams(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceBlast = t - BLAST;
        double radius = targetSize * interpolateKeys(BEAM_WIDTH_KEYS, sinceBlast);
        double[] from = body.feet(targetSize * 0.05);
        if (sinceBlast < 1.35) {
            for (int i = 0; i < 10; i++) {
                double bornAt = 0.22 * scene.hash(341, i);
                double progress = (sinceBlast - bornAt) / (1.05 - bornAt);
                if (progress < 0 || progress >= 1) continue;
                double angle = scene.getSliceAngle(i, 0.6, 342, 10) + sinceBlast * 0.25;
                double tilt = 0.12 + 0.62 * scene.hash(343, i);
                double[] dir = {Math.cos(angle) * Math.sin(tilt), Math.cos(tilt), Math.sin(angle) * Math.sin(tilt)};
                double[] side = normalise(cross(dir, sub(painter.cameraPos, from)));
                double length = targetSize * (4.0 + 2.5 * scene.hash(344, i)) * easeOut(progress * 4);
                double widthFactor = (0.07 + 0.07 * scene.hash(345, i)) * (progress < 0.5 ? 1 : 1 - smooth((progress - 0.5) / 0.5));
                double[][] leftEdge = new double[13][];
                double[][] rightEdge = new double[13][];
                for (int j = 0; j <= 12; j++) {
                    double distance = targetSize * 0.15 + length * j / 12;
                    double[] mid = add(from, mul(dir, distance));
                    double[] offset = mul(side, targetSize * 0.03 + distance * widthFactor);
                    leftEdge[j] = add(mid, offset);
                    rightEdge[j] = sub(mid, offset);
                }
                drawBand(painter, leftEdge, rightEdge, FIRE_CORE_Y + 16 * (i % 4), 12, t * 120,
                        argb(BEAM_COLOURS[i % 3], 1));
            }
        }

        if (radius > targetSize * 0.004) {
            drawTube(painter, createLine(from, add(from, up(targetSize * 7)), 24), (i, x, around) -> radius * (1 + 0.12 * Math.sin(x * 0.4)),
                    FIRE_CORE_Y, t * 160, 0, sinceBlast < 0.5 ? UNTINTED : 0xFFFFF0A0);
        }
    }
}
