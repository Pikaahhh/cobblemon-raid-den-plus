package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MaxMoveKit.*;
import static dev.raiddenplus.maxmove.MoveMindstorm.drawBeam;
import static dev.raiddenplus.maxmove.MoveShapes.*;

class MoveStarfall extends Move {
    static final double SKY = 29 / 60.0;
    static final double GLINTS = 45 / 60.0;
    static final double STARS = 54 / 60.0;
    static final double MELT = 98 / 60.0;
    static final double AURA = 115 / 60.0;
    static final double BASE = 124 / 60.0;
    static final double COLUMN = 174 / 60.0;
    static final double SHOCKWAVE = 277 / 60.0;

    static final int YELLOW = 0xFFF050;
    static final int PINK = 0xFF7CD8;
    static final int CYAN = 0x7CF0FF;

    static final int[] RAINBOW = {0xFF5A8C, 0xFFD040, 0x7CFF8C, CYAN, 0xB48CFF};
    private static final int GOLD = 0xFFC828;
    private static final int MINT = 0x80FFB0;

    private static final int STAR_Y = 640 * CELL_SIZE + 1088;
    private static final int OUTLINE_Y = STAR_Y + 64;
    private static final int SPRAY_Y = STAR_Y + 192;
    private static final int SPLASHES_Y = STAR_Y + 320;
    private static final int HOOP_Y = STAR_Y + 832;
    private static final int HOOP_LIGHT_Y = STAR_Y + 848;
    private static final int GLINT_Y = STAR_Y + 864;
    private static final int MIST_Y = STAR_Y + 928;
    private static final int RAY_STRIP_Y = STAR_Y + 1056;
    private static final int SHINE_Y = STAR_Y + 1072;
    private static final int SHINE_CORE_Y = STAR_Y + 1136;
    private static final double[][] SPRAY_PROFILE = {{1.45, 1}, {1.16, 0.5}, {1, 0}};
    private static final double[][] COLUMN_WIDTH_KEYS = {{0, 0.3}, {0.12, 1.15}, {0.35, 0.95}, {0.7, 0.78}, {1.7, 0.72}};
    private static final double[][] COLUMN_COLOURS = {{0, 0xFF9CA8}, {0.12, 0xFFA8D0}, {0.3, 0xF4CCFF}, {0.5, 0xC8ECFF}, {0.7, 0xFFF4CC},
            {1, 0xF0D0FF}};
    private static final Rings SHOCKWAVE_RINGS = new Rings(new double[][]{{0, 0xFF5CC8}, {0.2, 0xFF70D8}, {0.5, 0xB070FF}},
            new double[][]{{0, 0xFFF0A0}, {0.3, 0xC0FFF0}});
    private static final double[] STAR_ANGLES = {0, -0.95, 0.80, -0.35, 0.28, 1.05};
    private static final int[] STAR_COLOURS = {YELLOW, CYAN, PINK, MINT, GOLD};
    private static final int[] RING_COLOURS = {GOLD, 0x9C90FF, MINT, PINK, YELLOW};

    MoveStarfall() {
        this(userShot(0, GLINTS - 0.05, createPose(-10, 2.1, 0.25, 0.6, 60), createPose(-5, 2.0, 0.25, 0.7, 60)),
                targetShot(GLINTS - 0.05, 1.25, createPose(25, 3.8, 0.5, 4.3, 66), createPose(23, 3.9, 0.5, 4.1, 66)),
                targetShot(1.25, COLUMN - 0.05, createPose(25, 4.5, 1.0, 1.5, 64), createPose(18, 4.6, 1.2, 1.0, 64)),
                targetShot(COLUMN - 0.05, SHOCKWAVE, createPose(12, 4.4, 1.1, 1.2, 66), createPose(4, 5.4, 1.6, 1.8, 66)),
                endingShot(SHOCKWAVE, 5.9));
    }

    MoveStarfall(Shot... shots) {
        super("Max Starfall", 5.9, SKY, flinchAt(MELT, SHOCKWAVE), shots, playAlways("starfall", 30 / 60.0),
                playOnHit("starfall_shock", 250 / 60.0));
    }

    @Override
    void drawUser(Scene scene, Painter painter, double t) {
        drawWindUp(scene, painter, t, 0.04, GLINTS - 0.25, FLOW_FLOOR, 0xE060C8, 0xFFF4A0, true, 1);
        if (t >= GLINTS + 0.2) return;
        for (int i = 0; i < 12; i++) {
            double progress = (t - 0.10 - 0.45 * scene.hash(1301, i)) / 0.45;
            if (progress >= 0 && progress < 1) {
                drawLittleStar(painter, scene.user.pointAround(scene.randomAngle(1302, i),
                        getWaistRadius(scene) * (0.9 + 0.5 * scene.hash(1303, i)),
                        scene.user.y() + scene.user.height() * (0.2 + 1.5 * progress)), scene.getUserSize() * 0.09, t * 5 + i, 1);
            }
        }
    }

    // Drawn closer to the camera or the big one lands inside the target
    private static void drawStar(Painter painter, double[] pos, double halfSize, double roll, double heightScale, double clearance) {
        double shift = Math.min(0.5, clearance / Math.max(1e-6, lengthOf(sub(painter.cameraPos, pos))));
        double size = halfSize * (1 - shift) * 64 / 48;
        double cos = Math.cos(roll);
        double sin = Math.sin(roll);
        pos = lerp(pos, painter.cameraPos, shift);
        drawPlane(painter, pos, add(mul(painter.right, cos * size), mul(painter.up, sin * size * heightScale)),
                add(mul(painter.right, -sin * size), mul(painter.up, cos * size * heightScale)), 0, STAR_Y, 64, 64,
                white(toQuarters(painter.getNearFade(pos))));
    }

    private static void drawLittleStar(Painter painter, double[] pos, double halfSize, double angle, double alpha) {
        drawSquare(painter, pos, halfSize * 1.35, Math.floor(angle * 2) / 2, 192, STAR_Y, 32, alpha * toQuarters(painter.getNearFade(pos)));
    }

    private static void drawFallingStar(Scene scene, Painter painter, Body body, double t, double targetSize, int i) {
        boolean isFirstWave = i < 4;
        double showsAt = GLINTS + (isFirstWave ? 0.04 * i : 0.35 + 0.05 * i);
        double appearsAt = Math.max(STARS, showsAt + 0.16);
        double landsAt = MELT + (isFirstWave ? 0.05 * i : 0.14 + 0.07 * i);
        double sinceShown = t - showsAt;
        double sinceLanding = t - landsAt;
        double timeLeft = COLUMN + 0.35 - t;
        double angle = Math.atan2(scene.forward[2], scene.forward[0]) + 2.0 * STAR_ANGLES[i]
                + 0.2 * scene.hash(1321, i);
        double halfSize = targetSize * (i == 0 ? 0.80 : 0.50 + 0.22 * scene.hash(1323, i));
        double clearance = i == 0 ? body.width() * 0.75 : 0;
        double[] spot = body.pointAround(angle, i == 0 ? 0 : targetSize * (1.9 + 0.8 * scene.hash(1322, i)), body.y());
        double[] skyPos = {spot[0] + (scene.hash(1325, i) - 0.5) * targetSize,
                spot[1] + targetSize * (4.2 + 1.3 * scene.hash(1324, i)), spot[2]};
        if (sinceShown >= 0 && sinceShown < 0.30) {
            drawSquare(painter, skyPos, halfSize * 1.9, 0, 64 * (int) Math.min(3, sinceShown * 13), GLINT_Y, 64, 1);
        }
        if (t >= appearsAt && sinceLanding < 0) {
            double fallsAt = landsAt - 0.42;
            double fallProgress = (t - fallsAt) / (landsAt - fallsAt);
            double[] pos;
            if (fallProgress < 0) pos = skyPos;
            else pos = lerp(skyPos, add(spot, up(halfSize * 0.85)), fallProgress * fallProgress);
            drawStar(painter, pos, halfSize * easeOut((t - appearsAt) / 0.18) * (1.7 - 0.7 * clamp01(fallProgress)),
                    sinceLanding * (i % 2 == 0 ? 2.2 : -2.2), 1, clearance * clamp01(fallProgress));
            if (fallProgress > 0.1) drawOutlines(painter, pos, halfSize, fallProgress, 1);
        }

        if (sinceLanding < 0) return;
        if (sinceLanding < 0.30) {
            double heightScale = 1 - 0.78 * smooth(sinceLanding / 0.30);
            drawStar(painter, add(spot, up(halfSize * 0.85 * heightScale)),
                    halfSize * (1 + 0.25 * Math.sin(Math.PI * Math.min(1, sinceLanding / 0.2))), 0, heightScale, clearance);
            drawOutlines(painter, add(spot, up(halfSize)), halfSize, 1, toQuarters(1.2 - sinceLanding / 0.30));
        }

        if (timeLeft <= 0) return;
        int frame = (int) Math.min(3, sinceLanding * 7);
        if (i > 0) {
            drawPlane(painter, new double[]{spot[0], spot[1] + 0.03 + targetSize * 0.004, spot[2]},
                    new double[][]{{halfSize * 1.45, 0, 0}, {0, 0, -halfSize * 1.45}}, 128 + 64 * (frame % 2), OUTLINE_Y + 64 * (frame / 2),
                    64, toQuarters(timeLeft / 0.2));
        }

        if (sinceLanding < 0.55) {
            drawCurvedWall(painter, SPRAY_PROFILE, spot, halfSize * (0.55 + 0.9 * easeOut(sinceLanding / 0.5)),
                    halfSize * 1.15 * (sinceLanding < 0.1 ? 0.4 + 6 * sinceLanding : 1), i * 1.3,
                    SPRAY_Y + 32 * (int) Math.min(3, sinceLanding * 7.5), 32, 16, 1, white(toQuarters(1.6 - sinceLanding / 0.4)));
        }
        double sinceBeam = sinceLanding - Math.max(0.16, AURA - landsAt - 0.1 + 0.05 * i);
        if (sinceBeam <= 0 || i == 0) return;
        double beamWidth = halfSize * 0.42 * (0.3 + 0.7 * easeOut(sinceBeam / 0.2)) * (1 + 0.06 * Math.sin(Math.floor(t * 16) * 2.3 + i))
                * smooth(timeLeft / 0.3);
        double[] foot = add(spot, up(0.03));
        double[] top = add(foot, up(targetSize * 8 * easeOut(sinceBeam / 0.25)));
        drawBeam(painter, foot, top, beamWidth, 1, t * 130 + 30 * i, i % 2 == 0 ? 0xD070FF : PINK);
        drawBeamCore(painter, foot, top, beamWidth, t * 160 + 30 * i);
    }

    private static void drawBeamCore(Painter painter, double[] from, double[] to, double width, double slide) {
        double length = lengthOf(sub(to, from));
        double halfWidth = width * 0.66;
        if (width <= 0 || length <= 0) return;
        int pieces = (int) Math.max(3, Math.min(12, Math.round(length / (width * 2))));
        double[] side = mul(normalise(cross(sub(to, from), sub(painter.cameraPos, mul(add(from, to), 0.5)))), halfWidth);
        double[] outward = mul(getDirectionToEye(painter, from), halfWidth * 0.5);
        drawBand(painter, createLine(add(add(from, outward), side), add(add(to, outward), side), pieces),
                createLine(add(sub(from, side), outward), add(sub(to, side), outward), pieces), RAY_STRIP_Y, 16, slide, UNTINTED);
    }

    private static void drawOutlines(Painter painter, double[] pos, double halfSize, double spread, double alpha) {
        for (int j = 0; j < 4; j++) {
            drawSquare(painter, add(pos, up(halfSize * (1.35 + 0.95 * j) * spread)), halfSize * (0.62 - 0.09 * j), 0, 128, STAR_Y, 64,
                    argb(j % 2 == 0 ? WHITE : CYAN, alpha * toQuarters(1.05 - 0.2 * j)), false);
        }
    }

    private static int getSplashFrame(double t) {
        double sinceMelt = t - MELT;
        int flicker = getLoopFrame(t, 6, 2);
        if (sinceMelt < 0.10) return 0;
        if (sinceMelt < 0.25 || t >= COLUMN && t - COLUMN < 0.10) return 1;
        if (t < COLUMN) return 2 + flicker;
        if (t < SHOCKWAVE + 0.1) return 3 + flicker;
        if (t < SHOCKWAVE + 0.3) return 5;
        return t < SHOCKWAVE + 0.5 ? 6 : 7;
    }

    @Override
    void drawTarget(Scene scene, Painter painter, Body body, double t) {
        double targetSize = scene.getTargetSize(body);
        double sinceColumn = t - COLUMN;
        for (int i = 0; i < 6; i++) drawFallingStar(scene, painter, body, t, targetSize, i);
        if (t < MELT) return;

        drawMark(painter, body.feet(0.02, targetSize * 0.002),
                targetSize * 3.7 * (sinceColumn >= 0 && sinceColumn < 0.3 ? 1 + 0.10 * Math.sin(sinceColumn / 0.3 * Math.PI) : 1), 0.3,
                SPLASHES_Y, getSplashFrame(t), toQuarters(1 - smooth((t - SHOCKWAVE - 0.55) / 0.3)));
        painter.drawLightOn(body, 0.3, targetSize * 1.3, YELLOW, getFlashStrength(t - MELT, 0.05, 0.3) * 0.9);
        if (t < SHOCKWAVE + 0.2) {
            for (int i = 0; i < 20; i++) {
                double cycles = (t - AURA + 0.2) / 1.1 - scene.hash(1331, i);
                double progress = fraction(cycles);
                if (cycles < 0) continue;
                long cycleId = (long) Math.floor(cycles) * 32 + i;
                double[] pos = body.pointAround(scene.randomAngle(1332, cycleId), targetSize * (0.8 + 2.2 * scene.hash(1333, cycleId)),
                        body.y() + targetSize * (0.1 + 4.2 * progress));
                double size = targetSize * (0.10 + 0.10 * scene.hash(1334, cycleId)) * (progress > 0.8 ? 0.5 : 1);
                if (i % 2 == 0) drawLittleStar(painter, pos, size, t * 4 + i, 1);
                else {
                    int rgb = CYAN;
                    if (i % 4 == 1) rgb = YELLOW;
                    else if (i % 8 == 3) rgb = PINK;
                    painter.drawTurned(SHARD, pos, size * 0.8, Math.floor(t * 8 + i) * 0.6,
                        argb(rgb, 1), false);
                }
            }
        }

        for (int i = 0; i < 2 && t < COLUMN + 0.1; i++) {
            double cycles = (t - BASE) / 0.55 - 0.5 * i;
            double progress = fraction(cycles);
            if (cycles >= 0) {
                double tilt = -0.08;
                int rgb = PINK;
                if (i == 0) {
                    tilt = 0.08;
                    rgb = CYAN;
                }
                drawStarHoop(painter, body, targetSize * (0.35 + 0.25 * i), targetSize * lerp(3.1, 1.2, progress), targetSize * 0.10, tilt,
                        t * 6, rgb, toQuarters(1.5 - progress));
            }
        }

        if (sinceColumn >= 0) drawColumn(scene, painter, body, t, targetSize);
        drawMist(scene, painter, body, t, targetSize);
        drawShock(scene, painter, t - SHOCKWAVE, 3.6, WHITE, STAR, 0xFFF4A0, SHOCKWAVE_RINGS);
    }

    private static void drawColumn(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double sinceColumn = t - COLUMN;
        double sinceShockwave = t - SHOCKWAVE;
        double thinning = sinceShockwave < 0 ? 1 : 1 - smooth(sinceShockwave / 0.45);
        double flashStrength = getFlashStrength(sinceColumn, 0.06, 0.4);
        double[] foot = body.feet(0.03);
        double[] mid = painter.getPosInFront(body, 0.4);
        painter.drawLightOn(body, 0.4, targetSize * 1.7, WHITE, flashStrength);
        drawCorona(painter, mid, painter.limitGlowSize(mid, targetSize * (0.6 + 2.2 * easeOut(sinceColumn / 0.4))), t,
                argb(0xFFD0E8, toQuarters(flashStrength) * painter.getNearFade(mid)));
        if (thinning <= 0) return;
        double radius = targetSize * interpolateKeys(COLUMN_WIDTH_KEYS, sinceColumn) * (1 + 0.04 * Math.sin(Math.floor(t * 20) * 2.1))
                * thinning;
        double height = targetSize * 8.5 * easeOut(sinceColumn / 0.25);
        double[][] points = createLine(foot, add(foot, up(height)),
                (int) Math.max(3, Math.min(24, Math.round(height / Math.max(radius * 0.42, height / 24)))));
        int rgb = getKeyedColour(COLUMN_COLOURS, clamp01(sinceColumn / (SHOCKWAVE - COLUMN)));
        drawTube(painter, points, (i, texel, around) -> radius * 0.82, SHINE_CORE_Y, t * 170, 0, argb(mixRgb(rgb, WHITE, 0.75), 1));
        drawTube(painter, points, (i, texel, around) -> radius, SHINE_Y, t * 120, -Math.floor(t * 30) * 0.05, argb(rgb, 1));
        if (sinceShockwave >= 0) return;
        for (int i = 0; i < 6; i++) {
            double[] dir = getDirection(scene.getSliceAngle(i, 0.5, 1341, 6) + sinceColumn * 0.3, 0);
            double[] from = add(foot, mul(mul(dir, targetSize), 0.7));
            double beamHeight = targetSize * (3.5 + 2.5 * scene.hash(1343, i)) * easeOut((sinceColumn - 0.05 * i) / 0.3);
            double[] to = add(from, add(mul(mul(dir, beamHeight), 0.22 + 0.25 * scene.hash(1342, i)), up(beamHeight)));
            drawBeam(painter, from, to, targetSize * 0.10, 1.4, t * 140 + 40 * i, RAINBOW[i % 5]);
        }

        for (int i = 0; i < 5; i++) {
            double progress = (sinceColumn - 0.28 * i) / 0.75;
            if (progress >= 0 && progress < 1) {
                drawStarHoop(painter, body, targetSize * (0.5 + 0.9 * (i % 3)), targetSize * (1.0 + 2.3 * easeOut(progress)),
                        targetSize * 0.15 * (1.15 - 0.6 * progress), i % 2 == 0 ? 0.16 : -0.16, t * 5 + i,
                        STAR_COLOURS[i], toQuarters(1.8 * (1 - progress)));
            }
        }

        for (int i = 0; i < 5; i++) {
            double progress = sinceColumn - 0.10 - 0.30 * i;
            if (progress >= 0 && progress < 1) {
                int spinWay = -1;
                double tilt = -0.60;
                if (i % 2 == 0) {
                    spinWay = 1;
                    tilt = 0.60;
                }
                drawTiltedStar(painter, body.feet(targetSize * (1.2 + 0.75 * (i % 3) + 1.2 * progress)),
                        targetSize * (0.7 + 2.0 * easeOut(progress)), i * 0.7 + t * 0.9 * spinWay, tilt,
                        argb(RING_COLOURS[i], toQuarters(2 * (1 - progress))));
            }
        }
    }

    private static void drawTiltedStar(Painter painter, double[] pos, double halfSize, double spin, double tilt, int argb) {
        double cos = Math.cos(spin) * halfSize;
        double sin = Math.sin(spin) * halfSize;
        drawGrid(painter, 8, 8, (i, j) -> {
            double u = 2.0 * i / 8 - 1, v = 2.0 * j / 8 - 1;
            return new double[]{pos[0] + u * cos - v * sin, pos[1] + (u * cos - v * sin) * tilt, pos[2] + u * sin + v * cos};
        }, 0, OUTLINE_Y, 16, 16, argb, false, (i, j, corners) -> {
            double distance = Math.hypot((2.0 * i + 1) / 8 - 1, (2.0 * j + 1) / 8 - 1);
            if (distance < 0.25 || distance > 1.12) return 0;
            return 1;
        });
    }

    private static void drawStarHoop(Painter painter, Body body, double height, double radius, double halfSize, double tilt, double spin,
            int rgb, double alpha) {
        double[][] top = new double[31][], bottom = new double[31][];
        for (int i = 0; i <= 30; i++) {
            double angle = 2 * Math.PI * i / 30;
            double y = body.y() + height + Math.cos(angle) * radius * tilt;
            top[i] = body.pointAround(angle, radius + halfSize * 0.5, y + halfSize);
            bottom[i] = body.pointAround(angle, radius - halfSize * 0.5, Math.max(body.y() + 0.04, y - halfSize));
        }
        drawBand(painter, top, bottom, HOOP_Y, 8, spin * 20, argb(rgb, alpha));
        drawBand(painter, top, bottom, HOOP_LIGHT_Y, 8, spin * 26, white(alpha));
    }

    private static void drawMist(Scene scene, Painter painter, Body body, double t, double targetSize) {
        double progress = (t - SHOCKWAVE) / 1.2;
        if (scene.isHit && progress >= 0 && progress < 1) {
            for (int i = 0; i < 24; i++) {
                double distance = targetSize * (0.8 + (2.4 + 1.5 * scene.hash(1352, i)) * easeOut(progress));
                double size = targetSize * (0.38 + 0.24 * scene.hash(1353, i)) * (0.6 + 0.4 * easeOut(progress * 2));
                double[] pos = body.pointAround(scene.getSliceAngle(i, 0.7, 1351, 24), distance,
                        body.y() + size * 0.7 + targetSize * 0.2 * progress);
                drawSquare(painter, pos, size, 0, 64 * (i & 3), MIST_Y + (progress > 0.6 ? 64 : 0), 64,
                        toQuarters((1 - progress) * 3) * toQuarters(painter.getNearFade(pos)));
                if (i % 2 == 0) {
                    drawLittleStar(painter, add(pos, up(size * (0.9 + 0.8 * progress))), targetSize * 0.10, t * 4 + i,
                            toQuarters((1 - progress) * 3));
                }
            }
        }
    }
}
