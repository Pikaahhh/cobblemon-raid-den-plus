package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.ModelParts;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.function.IntBinaryOperator;
import java.util.stream.Stream;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.DefeatScene.BURST;
import static dev.raiddenplus.megafight.DefeatScene.CHANGE;
import static dev.raiddenplus.megafight.DefeatScene.CHARGE_STARTS;
import static dev.raiddenplus.megafight.DefeatScene.FLASH;
import static dev.raiddenplus.megafight.EntranceScene.hash;

// Everything you see when a Rogue Mega gets beaten. Points are right, up, forward, in boss sizes
final class DefeatFx extends ScenePen {
    private static final int BALL_LARGEST = 51;
    private static final int STONE_FORMS = 92;
    private static final int GLOW_ENDS = 217;
    private static final double STONE_SIZE = 0.55 * 0.9375;

    private static final int WHITE = 0xFFFFFF;
    private static final int PALE = 0xFFDDF8;
    private static final int ROSE = 0xFF9AF0;
    private static final int PINK = 0xFF52E2;
    private static final int DEEP = 0xD62CC4;
    private static final int TEAL = 0x3FE0C0;
    private static final int MINT = 0xB6FFE9;
    private static final int SEA = 0x1C9C92;
    private static final int[] SPARK_COLOURS = {WHITE, ROSE, PINK};

    record Boss(double x, double y, double z, double facingX, double facingZ, double ahead, double back, double halfWidth, double height,
            double normalHeight, double normalHalfWidth) {
        double getHalfSize() {
            return Math.max(0.6, 0.5 * Math.max(height, Math.max(ahead + back, 2 * halfWidth)));
        }
    }

    private record Path(double[][] points, double length) {}

    // The beams of light that shoot out of the boss before it changes back. Angle, how far forward, start frame, colour, thickness
    private static final double[][] RAYS = {{-9, -0.25, 74, 0, 1.5}, {27, -0.15, 76, 1, 1.5}, {8, -0.05, 80, 2, 1}, {-31, -0.1, 84, 3, 1},
            {-83, -0.05, 82, 0, 1}, {94, -0.15, 85, 1, 1.5}, {-97, -0.2, 88, 1, 1}, {82, -0.05, 90, 0, 1}, {47, -0.3, 91, 2, 1},
            {-62, -0.2, 93, 0, 1.5}, {104, -0.05, 95, 3, 1}};
    private static final int[] RAY_COLOURS = {0xB9D2FF, 0xFFE9B0, 0xC4FFE0, 0xFFC4F6};
    private static final double[] RAY_STEPS = {0, 0.22, 0.42, 0.68, 1};
    // The little streaks that keep flowing out between the beams. Angle, how far forward, start frame, spread, how many
    private static final double[][] STREAMS = {{-24, -0.3, 77, 0.15, 80}, {14, -0.25, 82, 0.12, 56}, {98, 0.1, 86, 0.09, 50},
            {-49, -0.1, 91, 0.11, 44}};

    private static final double[][][] LEAVING_PATHS = {
            {{-1.7, 0.08, 0.5}, {-0.7, 0.1, 1.0}, {0.55, 0.45, 0.8}, {1.35, 1.3, 0.1}, {2.0, 2.3, -0.7}, {3.1, 3.4, -1.4},
                    {4.6, 4.6, -2.0}},
            {{1.5, 0.05, 0.3}, {0.8, 0.25, 0.9}, {-0.35, 0.8, 0.6}, {-1.5, 1.6, -0.2}, {-2.5, 2.6, -0.9}, {-2.6, 3.6, -1.4},
                    {-1.6, 4.0, -1.7}, {-0.8, 3.4, -1.5}},
            {{0.1, 0.1, -0.7}, {1.2, 0.1, -0.8}, {2.5, 0.25, -0.5}, {3.8, 0.8, -0.6}, {4.7, 1.9, -1.2}, {4.8, 3.4, -2.0}},
            {{-0.2, 0.15, -0.8}, {-1.0, 0.55, -1.1}, {-2.0, 1.35, -1.5}, {-3.2, 1.85, -1.6}, {-4.5, 1.8, -1.4}, {-6.2, 2.3, -1.6}},
            {{-0.7, 0.2, -0.75}, {-0.4, 1.15, -1.1}, {0.4, 2.0, -1.3}, {1.2, 2.1, -1.2}, {1.6, 1.45, -0.9}, {1.3, 0.75, -0.6}}};
    // The ribbons that fly off as it changes back. When the front starts and stops, when the end starts and stops, then the width
    private static final double[][] LEAVING_RIBBONS = {{-3, 18, 13, 60, 6}, {-1, 24, 15, 57, 6}, {-2, 16, 4, 36, 5}, {0, 20, 7, 42, 5},
            {3, 20, 9, 34, 3}};
    // The smoke that's left around it after. Position, size, how thick it is, start frame
    private static final double[][] PUFFS = {{-3.6, 0.35, -2.0, 1.1, 0.62, 4}, {-2.3, 0.2, -2.8, 0.85, 0.7, 7},
            {-0.8, 0.2, -3.4, 0.8, 0.55, 9}, {1.7, 0.3, -2.6, 1.0, 0.75, 8}, {3.5, 0.3, -2.0, 0.95, 0.6, 5}, {5.3, 0.25, -2.9, 0.9, 0.6, 7},
            {6.8, 0.5, -3.4, 1.3, 0.45, 8}, {-5.4, 0.25, -3.0, 0.9, 0.55, 8}, {-4.8, 0.8, -2.6, 1.4, 0.32, 6},
            {4.9, 0.7, -2.8, 1.3, 0.32, 7}, {-2.4, 2.0, -3.8, 2.3, 0.3, 4}, {2.0, 2.4, -4.0, 2.5, 0.3, 3}, {5.0, 3.0, -4.4, 2.0, 0.22, 6},
            {-5.6, 3.1, -4.4, 2.1, 0.22, 7}};

    private static final double[][][] COMING_PATHS = {
            {{-3.5, 0.7, 0.3}, {-2.7, 1.1, 0.1}, {-1.95, 1.12, -0.2}, {-1.35, 0.55, -0.4}, {-1.3, -0.2, -0.3}, {-1.7, -0.75, 0.1},
                    {-2.05, -0.62, 0.35}, {-1.75, -0.12, 0.4}, {-0.95, 0.2, 0.2}, {0, 0, 0}},
            {{-3.4, -0.85, 0.2}, {-1.8, -1.22, 0.35}, {0, -1.3, 0.2}, {1.55, -1.0, -0.2}, {2.5, -0.25, -0.7}, {2.35, 0.6, -0.9},
                    {1.5, 0.85, -0.7}, {0.6, 0.45, -0.3}, {0, 0, 0}},
            {{1.95, 2.3, -0.5}, {1.8, 1.1, -0.4}, {1.65, -0.1, -0.2}, {1.35, -0.95, 0.1}, {0.8, -1.1, 0.35}, {0.3, -0.75, 0.3},
                    {0.08, -0.3, 0.1}, {0, 0, 0}},
            {{-2.9, 1.5, -1.0}, {-1.7, 1.72, -1.3}, {-0.5, 1.3, -1.3}, {0.3, 0.55, -1.0}, {0.55, -0.15, -0.6}, {0.3, -0.42, -0.3},
                    {0, 0, 0}},
            {{0.75, 0.35, -1.5}, {1.1, 1.0, -1.6}, {1.75, 1.05, -1.6}, {2.3, 0.3, -1.5}, {2.05, -0.75, -1.3}, {1.2, -1.2, -1.0},
                    {0.4, -0.95, -0.6}, {0.1, -0.35, -0.2}, {0, 0, 0}}};
    private static final double[][] COMING_RIBBONS = {{-14, 34, 20, 50, 2, 1}, {-2, 35, 23, 48, 2, 1}, {3, 32, 23, 45, 2, 1},
            {-8, 29, 16, 42, 1.5, 0.9}, {-12, 33, 17, 47, 1, 0.45}};

    private static final String[] SYMBOL = {"        ######      ", "      #######       ", "     ######         ", "    ###  ##         ",
            "   #####  ##        ", "   ##  ######       ", "  ####   ######     ", "  #####     ####    ", "  ## ####     ###   ",
            "  ##   ####    ###  ", "  ###    ####   ##  ", "   ###     #### ##  ", "    ####     #####  ", "     ######   ####  ",
            "       ######  ##   ", "        ##  #####   ", "         ##  ###    ", "         ######     ", "       #######      ",
            "      ######        "};
    private static final int[] SYMBOL_COLOURS = {0x4A5BFF, 0x3C86FF, 0x36C4F4, 0x3DE8C8, 0x54EE86, 0x7CF050};
    private static final int[] BIT_COLOURS = {0xFFFFFF, 0xB6FFE9, 0xFFC4F6, 0xFFF0A8, 0xA8D8FF};

    private static final int PATH_STEPS = 240;
    private static final int CIRCLE_SIDES = 56;
    private static final double[] BALL_BANDS = {0, 0.4, 0.8, 0.91, 1};
    private static final Path[] PATHS = Stream.of(LEAVING_PATHS, COMING_PATHS).flatMap(Arrays::stream).map(DefeatFx::createPath)
            .toArray(Path[]::new);

    double stoneFall = 2.4;
    final Batch smokeBatch = new Batch();
    private final double[] corners = new double[12];
    private double originX, originY, originZ;
    private double rightX, rightZ;
    private double aheadX, aheadZ;
    private double scale = 1;
    private double stoneFacingX, stoneFacingZ;
    private double lastStoneFrame = Double.MAX_VALUE;
    private double ribbonOffset;

    @Override
    void begin(double[] eye) {
        super.begin(eye);
        smokeBatch.count = 0;
    }

    void drawArena(double frame, Boss boss, double[] eye) {
        begin(eye);
        if (frame >= CHARGE_STARTS && frame < CHANGE) drawBuildUp(frame, boss);
        else if (frame >= CHANGE && frame < DefeatScene.CLEAR) drawChangeBack(frame - CHANGE, boss);
        sortSquares();
    }

    private static double getPixelSize(double halfSize) {
        return PIXEL * Math.max(1, Math.round(halfSize * 0.62)) / halfSize;
    }

    private void drawBuildUp(double frame, Boss boss) {
        double halfSize = boss.getHalfSize();
        double middle = (boss.ahead - boss.back) / 2;
        double burst = (frame - BURST) / (CHANGE - BURST);
        setOrigin(boss.x + boss.facingX * middle, boss.y + boss.height * 0.5, boss.z + boss.facingZ * middle, boss.facingX,
                boss.facingZ, halfSize);
        drawCharge(frame, getPixelSize(halfSize), -boss.height * 0.5 / halfSize);
        if (burst <= 0) return;
        double radius = 0.3 + 0.75 * Math.pow(burst, 0.55);
        drawHalo(0, 0, 0, radius * 1.6, PINK, 0.9, frame, 0.25);
        drawBall(0, radius, 1);
    }

    private void drawChangeBack(double time, Boss boss) {
        double halfSize = Math.max(0.6, Math.max(0.85 * boss.normalHeight, 0.85 * boss.normalHalfWidth));
        double pixel = getPixelSize(halfSize);
        double bossMiddle = 0.5 * boss.normalHeight / halfSize;
        setOrigin(boss.x, boss.y, boss.z, boss.facingX, boss.facingZ, halfSize);
        drawSmoke(time);
        if (time < 9) {
            double fade = smooth((time + 1) / 9);
            double radius = 1.85 - 1.35 * fade;
            drawHalo(0, bossMiddle, 0, radius * 1.7, PINK, 0.9 * (1 - 0.6 * fade), time + CHANGE, 0.3);
            drawBall(bossMiddle, radius, 1 - clamp01((time - 4) / 5));
        }

        drawShockRing(time - 0.5, pixel, 2.7, 3);
        drawShockRing(time - 5, pixel, 1.9, 1);
        drawRisingStreaks(time, pixel);
        for (int i = 0; i < LEAVING_RIBBONS.length; i++) {
            double[] ribbon = LEAVING_RIBBONS[i];
            double thinning = ModelParts.curve(time, 0, 1.0, 9, 1.0, 22, 0.55, 40, 0.3);
            drawRibbons(i, 1 - Math.pow(1 - clamp01((time - ribbon[0]) / (ribbon[1] - ribbon[0])), 2.2),
                    smooth((time - ribbon[2]) / (ribbon[3] - ribbon[2])), Math.max(1, ribbon[4] * thinning), pixel, i,
                    0.4 + 0.6 * thinning, 0.17);
        }
        drawThrownSparks(time, pixel, bossMiddle);
    }

    private void drawCharge(double frame, double pixel, double floor) {
        double time = frame - CHARGE_STARTS;
        double growth = smooth(time / 30);
        drawHalo(0, 0.05, -0.3, 0.5 + 1.35 * growth, DEEP, 0.3 + 0.7 * growth, frame, 0.32);
        if (growth > 0.3) drawHalo(0, 0, -0.1, 0.35 + growth, PINK, 0.2 + 0.7 * growth, frame + 40, 0.25);
        for (int i = 0; i < RAYS.length; i++) {
            double[] ray = RAYS[i];
            double since = frame - ray[2];
            double near = 0.12;
            double reach = 5.6 * smooth(since / 11);
            double angle = Math.toRadians(ray[0] + (ray[0] < 0 ? -1 : 1) * 0.12 * since);
            if (reach <= near) continue;
            double brightness = Math.min(1, 0.45 + 0.07 * since) * (0.85 + 0.15 * hash(i, (int) (frame / 3)));
            for (int step = 0; step < 4; step++) {
                drawBeam(Math.sin(angle), Math.cos(angle), ray[1], near + (reach - near) * RAY_STEPS[step],
                        near + (reach - near) * RAY_STEPS[step + 1], ray[4] * pixel * (step < 2 ? 0.8 : 1), RAY_COLOURS[(int) ray[3]],
                        roundToQuarter(brightness * (0.9 - 0.2 * step)), floor);
            }
        }

        for (int i = 0; i < STREAMS.length; i++) drawStream(frame, i, pixel, floor);
        for (int j = 0; j < 22; j++) {
            long id = 9000 + j;
            double since = time - 22 * hash(id, 1);
            double height = (hash(id, 3) - 0.25) * 3.4 + since * 0.008;
            if (since < 0 || height < floor + pixel || isBlinkedOff(id, frame)) continue;
            double cubeSize = j % 5 == 0 ? 1.6 : 0.9;
            int rgb = j % 3 == 0 ? WHITE : ROSE;
            drawCube((hash(id, 2) - 0.5) * 6.4, height, -1.6 + 1.8 * hash(id, 4), cubeSize * pixel, rgb, roundToQuarter(since / 6));
        }
    }

    private void drawStream(double frame, int i, double pixel, double floor) {
        double[] stream = STREAMS[i];
        double right = Math.sin(Math.toRadians(stream[0]));
        double up = Math.cos(Math.toRadians(stream[0]));
        double ahead = stream[1];
        for (int j = 0; j < stream[4]; j++) {
            long id = 1000L * i + j;
            double cycles = (frame - stream[2]) * (0.028 + 0.022 * hash(id, 1)) + hash(id, 2) - 1;
            if (frame < stream[2] || cycles < 0) continue;
            double progress = cycles % 1;
            double distance = 0.5 + 3.4 * progress;
            double spread = stream[3] * (0.35 + progress) * 4;
            double asideX = (hash(id, 3) - 0.5) * spread;
            double asideY = (hash(id, 4) - 0.5) * spread;
            double asideZ = (hash(id, 5) - 0.5) * spread;
            if (up * distance + asideY < floor + pixel) continue;
            int colour = PINK;
            if (id % 4 == 0) colour = PALE;
            else if (id % 4 == 1) colour = DEEP;
            double fade = 1;
            if (progress < 0.1) fade = progress * 10;
            else if (progress > 0.75) fade = (1 - progress) * 4;
            double alpha = roundToQuarter(fade);
            drawStreak(right * distance + asideX, up * distance + asideY, ahead * distance + asideZ, right + asideX * 0.3, up + asideY * 0.3,
                    ahead + asideZ * 0.3, (1 + (int) (3 * hash(id, 6))) * pixel, (hash(id, 7) < 0.25 ? 0.9 : 0.6) * pixel, colour, alpha);
        }
    }

    private void drawShockRing(double time, double pixel, double maxRadius, int heightPixels) {
        if (time < 0 || time >= 17) return;

        double progress = time / 17;
        double timeLeft = 1 - progress;
        double radius = 0.5 + (maxRadius - 0.5) * (1 - Math.pow(1 - progress, 2.2));
        double height = Math.max(1, Math.ceil(heightPixels * timeLeft)) * pixel;
        double width = (1 + Math.ceil(3 * timeLeft)) * pixel;
        for (int i = 0; i < 72; i++) {
            if (hash(i, 61 + heightPixels) < (progress - 0.45) * 1.7) continue;
            double angle = 2 * Math.PI * i / 72;
            double nextAngle = 2 * Math.PI * (i + 1) / 72;
            double[] away = directionToWorld(add(pointOnCircle(angle, 1, 0), pointOnCircle(nextAngle, 1, 0)), 1);
            double[] up = directionToWorld(Y, 1);
            for (int part = 0; part < 2; part++) {
                double inner = radius;
                if (part == 0) inner = radius - width / 2;
                double outer = inner + width / 2;
                double bottom = 0.02, top = bottom + (part == 0 ? height : height * 0.4);
                double alpha = roundToQuarter(timeLeft * (part == 0 ? 1.3 : 0.8));
                int side = argb(part == 0 ? PALE : DEEP, alpha);
                int rgb = PALE;
                if (part > 0) rgb = PINK;
                else if (progress < 0.45) rgb = WHITE;
                int topColour = argb(rgb, alpha);
                drawFace(ringPoint(angle, inner, top), ringPoint(nextAngle, inner, top), ringPoint(nextAngle, outer, top),
                        ringPoint(angle, outer, top), up, topColour);

                drawFace(ringPoint(angle, outer, bottom), ringPoint(nextAngle, outer, bottom), ringPoint(nextAngle, outer, top),
                        ringPoint(angle, outer, top), away, side);
                drawFace(ringPoint(angle, inner, bottom), ringPoint(nextAngle, inner, bottom), ringPoint(nextAngle, inner, top),
                        ringPoint(angle, inner, top), mul(away, -1), side);
            }
        }
    }

    private double[] ringPoint(double angle, double radius, double y) {
        return toWorld(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    private void drawRisingStreaks(double time, double pixel) {
        for (int i = 0; i < 11; i++) {
            double progress = (time - 2 - 12 * hash(i, 71)) / (28 + 14 * hash(i, 72));
            if (progress <= 0 || progress >= 1) continue;
            double angle = 2 * Math.PI * (i + hash(i, 73)) / 11;
            double distance = 0.18 + 0.4 * hash(i, 74);
            double spread = 0.16;
            double x = Math.cos(angle) * distance;
            double z = Math.sin(angle) * distance * 0.7 - 0.3;
            double length = (1.5 - 0.9 * progress) * (0.6 + 0.6 * hash(i, 75));
            for (int piece = 0; piece < 3; piece++) {
                double y = 0.45 + 2.9 * progress * progress + length * (piece + 0.5) / 3;
                double widening = 1 + spread * y;
                double streakWidth = 0.6;
                int rgb = PINK;
                double streakAlpha = 0.7;
                if (piece == 1) {
                    streakWidth = 1;
                    rgb = PALE;
                    streakAlpha = 1.1;
                }
                drawStreak(x * widening, y, z * widening, x * spread, 1, z * spread, length / 3, pixel * streakWidth, rgb,
                        roundToQuarter((1 - progress) * streakAlpha));
            }
        }
    }

    private void drawThrownSparks(double time, double pixel, double bossMiddle) {
        for (int j = 0; j < 58; j++) {
            long id = 12000 + j;
            double since = time - 3 * hash(id, 1);
            double lifetime = 34 + 27 * hash(id, 2);
            if (since < 0 || since >= lifetime || since > 14 && isBlinkedOff(id, time)) continue;
            double angle = 2 * Math.PI * hash(id, 3);
            double upwards = 0.15 + 1.1 * hash(id, 4);
            double length = Math.sqrt(1 + upwards * upwards);
            double speed = Math.exp(-since / 8);
            double distance = 0.45 + (0.8 + 2.3 * hash(id, 5)) * (1 - speed);
            double y = bossMiddle + upwards / length * distance + 0.012 * since - 0.00035 * since * since;
            if (y < pixel) continue;
            double x = Math.cos(angle) / length * distance;
            double z = Math.sin(angle) / length * distance * (Math.sin(angle) > 0 ? 0.35 : 1);
            double sparkSize = (j % 6 == 0 ? 1.6 : 0.9) * pixel;
            double alpha = roundToQuarter((lifetime - since) / 9);
            if (speed > 0.25) {
                drawStreak(x, y, z, Math.cos(angle), upwards, Math.sin(angle), sparkSize * (1 + 5 * speed), sparkSize,
                        SPARK_COLOURS[j % 3], alpha);
            } else {
                drawCube(x, y, z, sparkSize, SPARK_COLOURS[j % 3], alpha);
            }
        }
    }

    private void drawSmoke(double time) {
        for (int i = 0; i < PUFFS.length; i++) {
            double[] puff = PUFFS[i];
            double since = time - puff[5];
            double growth = clamp01(since / 9);
            double drift = since / 60;
            double spread = 1 + 0.12 * drift;
            if (since > 0) {
                drawPuff(puff[0] * spread, puff[1] + 0.12 * drift, puff[2], puff[3] * (0.65 + 0.35 * Math.sqrt(growth) + 0.12 * drift), i,
                        i % 2 == 0 ? 0xF03CDC : 0xC832E0, 0xA022B4, puff[4] * growth * (1 - 0.5 * clamp01((time - 48) / 26)), since);
            }
        }
    }

    void drawStoneLight(double frame, Vec3 point, Vec3 palmPos, double facingX, double facingZ, double[] eye) {
        begin(eye);
        if (frame >= 0 && frame < GLOW_ENDS) {
            // Only look for the camera when it starts or the light would keep turning with it
            if (frame < lastStoneFrame) {
                double x = eye[0] - point.x, z = eye[2] - point.z;
                double length = Math.hypot(x, z);
                if (length < 0.05) {
                    stoneFacingX = facingX;
                    stoneFacingZ = facingZ;
                } else {
                    stoneFacingX = x / length;
                    stoneFacingZ = z / length;
                }
            }
            lastStoneFrame = frame;
            if (frame < DefeatScene.TRAINER_SHOWN) {
                setOrigin(point.x, point.y, point.z, stoneFacingX, stoneFacingZ, 1);
                drawGathering(frame);
                if (frame >= FLASH) drawFlash(frame);
            }
            if (frame >= STONE_FORMS) {
                Vec3 stonePos = getStone(frame, point, palmPos, stoneFall).pos;
                double towardsX = facingX;
                double towardsZ = facingZ;
                if (frame < DefeatScene.TRAINER_SHOWN) {
                    towardsX = stoneFacingX;
                    towardsZ = stoneFacingZ;
                }
                setOrigin(stonePos.x, stonePos.y, stonePos.z, towardsX, towardsZ, 1);
                drawStoneGlow(frame);
            }
        }
        sortSquares();
    }

    record Stone(Vec3 pos, double size, double opacity) {}

    static Stone getStone(double frame, Vec3 point, Vec3 palmPos, double fallHeight) {
        double formed = clamp01((frame - STONE_FORMS) / 5);
        double fallProgress = clamp01((frame - DefeatScene.TRAINER_SHOWN) / (DefeatScene.STONE_IN_PALM - DefeatScene.TRAINER_SHOWN));
        if (frame < DefeatScene.TRAINER_SHOWN) {
            return new Stone(point.add(0, 0.02 * Math.sin((frame - STONE_FORMS) * 0.13), 0),
                    STONE_SIZE * (0.5 + 0.5 * smooth(formed)), formed);
        }
        return new Stone(palmPos.add(0, fallHeight * Math.pow(1 - fallProgress, 1.7), 0), STONE_SIZE, 1);
    }

    private void drawGathering(double frame) {
        for (int i = 0; i < 9; i++) {
            double progress = clamp01((frame - 16 * hash(i, 83)) / 42);
            double inwards = 1 - 0.18 * progress;
            if (i != 4 && progress < 1) {
                drawPuff(((i % 3 - 1) * 2.0 + 1.1 * (hash(i, 81) - 0.5)) * inwards,
                        ((i / 3 - 1) * 1.05 + 0.6 * (hash(i, 82) - 0.5)) * inwards, -1.1 - 0.9 * hash(i, 84), 0.95 + 0.4 * hash(i, 85),
                        20 + i, 0xF45AE6, 0xC23ACC, 0.58 * (1 - progress), frame);
            }
        }

        for (int i = 0; i < COMING_RIBBONS.length; i++) {
            double[] ribbon = COMING_RIBBONS[i];
            double head = clamp01((frame - ribbon[0]) / (ribbon[1] - ribbon[0]));
            drawRibbons(LEAVING_PATHS.length + i, 0.65 * head + 0.35 * head * head, smooth((frame - ribbon[2]) / (ribbon[3] - ribbon[2])),
                    ribbon[4], PIXEL, 10 + i, ribbon[5], 0.2);
        }

        if (frame > 27 && frame < FLASH) {
            double radius = ModelParts.curve(frame, 27, 0, 40, 0.22, BALL_LARGEST, 0.3, 74, 0.17, FLASH, 0.06);
            drawShine(radius * 3, PINK, 0.85, frame, 0.2);
            drawDisc(null, radius, ROSE);
        }
        for (int j = 0; j < 40; j++) {
            long id = 21000 + j;
            double progress = (frame - 14 - 50 * hash(id, 1)) / (12 + 9 * hash(id, 2));
            if (progress <= 0 || progress >= 1) continue;
            double angle = 2 * Math.PI * hash(id, 3) + 1.4 * progress;
            double pitch = Math.PI * (hash(id, 4) - 0.5);
            double distance = (0.55 + 0.9 * hash(id, 5)) * (1 - progress * progress);
            drawCube(Math.cos(angle) * Math.cos(pitch) * distance, Math.sin(pitch) * distance, Math.sin(angle) * Math.cos(pitch) * distance,
                    PIXEL * (j % 4 == 0 ? 0.9 : 0.55), SPARK_COLOURS[j % 3], roundToQuarter(progress * 5));
        }
    }

    private void drawFlash(double frame) {
        double time = frame - FLASH;
        double radius = ModelParts.curve(time, 0, 0.06, 2, 0.16, 5, 0.52, 8, 0.4, 13, 0.15, 17, 0.1);
        if (time < 26) {
            drawShine(ModelParts.curve(time, 0, 0.2, 5, 1.4, 12, 1.1, 26, 0.55), TEAL, 0.62 * (1 - Math.max(0, time - 8) / 18),
                    frame, 0.22);
        }

        if (time < 17) drawDisc(pixels, radius, MINT);
        if (time > 1.5 && time < 11) {
            for (int i = 0; i < 8; i++) {
                double progress = (time - 1.5) / 9.5;
                double angle = Math.toRadians(12 + 45 * i);
                double length = (i % 2 == 0 ? 1.05 : 0.7) * Math.sin(Math.PI * Math.min(1, 0.25 + progress));
                for (int piece = 0; piece < 3; piece++) {
                    drawBeam(Math.cos(angle), Math.sin(angle), 0.12 * (i % 3 - 1), radius * 0.8 + length * piece / 3,
                            radius * 0.8 + length * (piece + 1) / 3, PIXEL * (1 - 0.3 * piece), piece == 0 ? WHITE : MINT,
                            roundToQuarter(1 - progress * 0.7 - 0.2 * piece), -99);
                }
            }
        }

        if (time > 1 && time < 10) {
            for (int i = 0; i < 28; i++) {
                double progress = (time - 1) / 9;
                double ringRadius = 0.1 + 0.7 * Math.sqrt(progress);
                double angle = 2 * Math.PI * i / 28;
                if (hash(i, 91) >= (progress - 0.4) * 1.7) {
                    double ringWidth = progress < 0.5 ? 1.5 : 1;
                    int rgb = i % 4 == 0 ? 0xFFF0A8 : MINT;
                    drawStreak(Math.cos(angle) * ringRadius, Math.sin(angle) * ringRadius, 0, -Math.sin(angle), Math.cos(angle), 0,
                            2 * Math.PI * ringRadius / 28, PIXEL * ringWidth, rgb, roundToQuarter(1 - progress * 0.6));
                }
            }
        }

        if (time >= 4 && time < 28) drawSymbol(time);
        for (int j = 0; j < 34; j++) {
            long id = 22000 + j;
            double since = time - 4 - 2 * hash(id, 1);
            double lifetime = 13 + 18 * hash(id, 2);
            if (since < 0 || since >= lifetime || since > 7 && isBlinkedOff(id, frame)) continue;
            double angle = 2 * Math.PI * hash(id, 3);
            double pitch = 0.6 * Math.PI * (hash(id, 4) - 0.5);
            double distance = 0.3 + (0.35 + 0.75 * hash(id, 5)) * (1 - Math.exp(-since / 5));
            drawCube(Math.cos(angle) * Math.cos(pitch) * distance, Math.sin(angle) * distance - 0.0006 * since * since,
                    Math.sin(pitch) * distance * 0.6, PIXEL * (j % 5 == 0 ? 1.2 : 0.7), BIT_COLOURS[j % BIT_COLOURS.length],
                    roundToQuarter((lifetime - since) / 6));
        }
    }

    private void drawSymbol(double time) {
        double angle = Math.toRadians(ModelParts.curve(time, 4, -66, 12, -18, 28, 24));
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double visibleAmount = (time - 4) / 5;
        double fadeProgress = (time - 17) / 11;
        int rows = SYMBOL.length;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < rows; x++) {
                if (!isSymbolPixelShown(x, y, visibleAmount, fadeProgress)) continue;
                double across = (x + 0.5 - rows / 2.0) * PIXEL;
                int colour = SYMBOL_COLOURS[Math.min(SYMBOL_COLOURS.length - 1, y * SYMBOL_COLOURS.length / rows)];
                int sides = 48;
                if (!isSymbolPixelShown(x + 1, y, visibleAmount, fadeProgress)) sides |= 1;
                if (!isSymbolPixelShown(x - 1, y, visibleAmount, fadeProgress)) sides |= 2;
                if (!isSymbolPixelShown(x, y - 1, visibleAmount, fadeProgress)) sides |= 4;
                if (!isSymbolPixelShown(x, y + 1, visibleAmount, fadeProgress)) sides |= 8;
                drawBox(new double[]{across * cos, (rows / 2.0 - y - 0.5) * PIXEL, across * sin}, new double[]{cos, 0, sin}, Y,
                        new double[]{-sin, 0, cos}, PIXEL, PIXEL, PIXEL * 1.5, argb(colour, 1), argb(darken(colour, 0.72), 1),
                        argb(darken(colour, 0.85), 1), sides);
            }
        }
    }

    private static boolean isSymbolPixelShown(int x, int y, double visibleAmount, double fadeProgress) {
        int rows = SYMBOL.length;
        return x >= 0 && y >= 0 && x < rows && y < rows && SYMBOL[y].charAt(x) == '#'
                && Math.hypot(x - rows / 2.0, y - rows / 2.0) / rows < 0.75 * visibleAmount && hash(y * 40L + x, 95) >= fadeProgress;
    }

    private void drawStoneGlow(double frame) {
        double breath = 0.85 + 0.15 * Math.sin(frame * 0.16);
        double brightness = clamp01((frame - STONE_FORMS) / 6) * (1 - clamp01((frame - DefeatScene.FIST_CLOSED + 1) / 5)) * breath;
        double sinceFist = frame - DefeatScene.FIST_CLOSED;
        if (brightness > 0.02) {
            double[] toCamera = normalise(toLocal(toWorld(0, 0, 0)));
            drawHalo(0.26 * toCamera[0], 0.26 * toCamera[1], 0.26 * toCamera[2], 0.8 * (0.8 + 0.2 * breath), SEA, 0.5 * brightness,
                    frame * 0.5, 0.12);
            drawHalo(0.24 * toCamera[0], 0.24 * toCamera[1], 0.24 * toCamera[2], 0.42, TEAL, 0.45 * brightness, frame * 0.5, 0.1);
        }

        for (int i = 0; i < 4 && frame > STONE_FORMS + 8 && frame < DefeatScene.STONE_IN_PALM + 6; i++) {
            double cycles = frame / 22 + i / 4.0;
            double progress = (cycles - Math.floor(cycles)) / 0.45;
            long id = 23000 + i * 100L + (long) Math.floor(cycles);
            double angle = 2 * Math.PI * hash(id, 1);
            double distance = 0.36 + 0.2 * hash(id, 2);
            if (progress < 1) drawGlint(Math.cos(angle) * distance, Math.sin(angle) * distance + 0.05, 0.05, Math.sin(Math.PI * progress));
        }

        if (sinceFist <= 0) return;
        for (int j = 0; j < 10; j++) {
            long id = 24000 + j;
            double angle = 2 * Math.PI * (j + hash(id, 1)) / 10;
            double distance = 0.14 + 0.24 * (1 - Math.exp(-sinceFist / 4)) * (0.6 + 0.6 * hash(id, 2));
            double lifetime = 6 + 7 * hash(id, 3);
            if (sinceFist < lifetime) {
                drawCube(Math.cos(angle) * distance, Math.sin(angle) * distance, 0.12 * Math.sin(angle * 2), PIXEL * 0.5,
                        j % 2 == 0 ? MINT : TEAL, roundToQuarter((lifetime - sinceFist) / 4));
            }
        }
    }

    private void drawGlint(double x, double y, double z, double strength) {
        double pixel = PIXEL * 0.42;
        int length = (int) Math.round(3 * strength);
        drawCube(x, y, z, pixel, WHITE, 1);
        for (int i = 1; i <= length; i++) {
            int rgb = i == length ? TEAL : MINT;
            double alpha = roundToQuarter(1.05 - 0.25 * i);
            drawCube(x + i * pixel, y, z, pixel, rgb, alpha);
            drawCube(x - i * pixel, y, z, pixel, rgb, alpha);
            drawCube(x, y + i * pixel, z, pixel, rgb, alpha);
            drawCube(x, y - i * pixel, z, pixel, rgb, alpha);
        }
    }

    private static Path createPath(double[][] keyPoints) {
        int fineSteps = 1200;
        double[][] finePoints = new double[fineSteps + 1][3];
        double[][] evenPoints = new double[PATH_STEPS + 1][];
        double[] distances = new double[fineSteps + 1];
        for (int k = 0; k <= fineSteps; k++) {
            double x = (double) k / fineSteps * (keyPoints.length - 1);
            int from = Math.min(keyPoints.length - 2, (int) x);
            double t = x - from;
            double[] before = keyPoints[Math.max(0, from - 1)];
            double[] start = keyPoints[from], end = keyPoints[from + 1];
            double[] after = keyPoints[Math.min(keyPoints.length - 1, from + 2)];
            for (int axis = 0; axis < 3; axis++) {
                finePoints[k][axis] = 0.5 * (2 * start[axis] + (end[axis] - before[axis]) * t
                        + (2 * before[axis] - 5 * start[axis] + 4 * end[axis] - after[axis]) * t * t
                        + (3 * start[axis] - before[axis] - 3 * end[axis] + after[axis]) * t * t * t);
            }
            if (k > 0) distances[k] = distances[k - 1] + lengthOf(sub(finePoints[k], finePoints[k - 1]));
        }

        for (int k = 0, fineIndex = 0; k <= PATH_STEPS; k++) {
            double distance = distances[fineSteps] * k / PATH_STEPS;
            while (fineIndex < fineSteps - 1 && distances[fineIndex + 1] < distance) fineIndex++;
            evenPoints[k] = mix(finePoints[fineIndex], finePoints[fineIndex + 1],
                    clamp01((distance - distances[fineIndex]) / Math.max(1e-9, distances[fineIndex + 1] - distances[fineIndex])));
        }
        return new Path(evenPoints, distances[fineSteps]);
    }

    private void drawRibbons(int pathIndex, double head, double tail, double width, double pixel, int seed, double brightness, double gap) {
        ribbonOffset = 0;
        drawRibbon(pathIndex, head, tail, width, pixel, seed, brightness);
        if (width <= 1) return;
        for (int i = 0; i < 2; i++) {
            ribbonOffset = i == 0 ? gap : -gap * 0.8;
            double delay = 0.05 + 0.05 * i;
            drawRibbon(pathIndex, head - delay, tail + delay * 0.4, 1, pixel, seed + 40 + 20 * i, brightness * 0.75);
        }
    }

    private double[] pointOnPath(int pathIndex, double progress) {
        double position = clamp01(progress) * PATH_STEPS;
        int i = Math.min(PATH_STEPS - 1, (int) position);
        double[] point = mix(PATHS[pathIndex].points[i], PATHS[pathIndex].points[i + 1], position - i);
        double offset = ribbonOffset * Math.sin(Math.PI * clamp01(progress)) * (1 + 0.5 * Math.sin(progress * 9));
        if (offset == 0) return point;
        return new double[]{point[0] + offset * 0.6, point[1] + offset, point[2] - offset * 0.5};
    }

    private void drawRibbon(int pathIndex, double head, double tail, double width, double pixel, int seed, double brightness) {
        if (head <= tail) return;

        double pieceLength = 2 * pixel / PATHS[pathIndex].length;
        double[] previous = null;
        double[] previousAcross = null;
        double[] previousNormal = null;
        double[] previousEyeSide = null;
        for (int k = (int) Math.ceil(tail / pieceLength); k <= head / pieceLength; k++) {
            double pathProgress = k * pieceLength;
            double shownProgress = (pathProgress - tail) / (head - tail);
            double[] point = pointOnPath(pathIndex, pathProgress);
            double[] forwards = normalise(sub(pointOnPath(pathIndex, pathProgress + pieceLength),
                    pointOnPath(pathIndex, pathProgress - pieceLength)));
            double[] bend = sub(add(pointOnPath(pathIndex, pathProgress + 0.06), pointOnPath(pathIndex, pathProgress - 0.06)),
                    mul(point, 2));
            double[] across = normalise(cross(forwards, add(new double[]{0, 0.33, 0.94}, mul(bend, -4))));
            double[] acrossAxis = directionToWorld(across, scale);
            double[] normalAxis = directionToWorld(cross(across, forwards), scale);
            double[] current = toWorld(point[0], point[1], point[2]);
            double[] eyeSide = normalise(cross(directionToWorld(forwards, 1), current));
            double shape = Math.min(1, Math.pow(Math.max(0, shownProgress), 0.8) * 1.5) * Math.min(1, (1 - shownProgress) * 3.2 + 0.1);
            double brightnessHere = brightness * (0.45 + 0.65 * shownProgress);
            int pixelWidth = (int) Math.round(width * shape);
            if (previous != null) {
                for (int glowLayer = 0; glowLayer < 2; glowLayer++) {
                    double reach = (Math.max(1, pixelWidth) / 2.0 + (glowLayer == 0 ? 1.1 : 2.6) * Math.min(1, 0.3 + width / 7)) * pixel
                            * scale;
                    int rgb = DEEP;
                    double layerAlpha = 0.5;
                    if (glowLayer == 0) {
                        rgb = PINK;
                        layerAlpha = 0.8;
                    }
                    int colour = argb(rgb, roundToQuarter(brightnessHere * layerAlpha) * 0.8);
                    glow.addCorner(add(previous, mul(previousEyeSide, -reach)), colour);
                    glow.addCorner(add(previous, mul(previousEyeSide, reach)), colour);
                    glow.addCorner(add(current, mul(eyeSide, reach)), colour);
                    glow.addCorner(add(current, mul(eyeSide, -reach)), colour);
                }
            }
            if (previous != null) {
                for (int column = 0; column < Math.max(1, pixelWidth); column++) {
                    double left = (column - Math.max(1, pixelWidth) / 2.0) * pixel;
                    double edge = 0;
                    if (pixelWidth > 2) edge = Math.abs(column + 0.5 - pixelWidth / 2.0) / (pixelWidth / 2.0);
                    if (edge > 0.3 && hash(seed * 97L + column + 13L * (k / (3 + column % 3)), 41) > 0.1 + 0.95 * shownProgress) continue;
                    double pixelBrightness = brightnessHere + (hash(seed * 31L + k / 4, 43) - 0.5) * 0.4;
                    double alpha = roundToQuarter(0.35 + pixelBrightness);
                    boolean isWhite = pixelBrightness > (edge > 0.6 ? 0.75 : 0.5);
                    boolean isPale = pixelBrightness > 0.3;
                    int rgb = ROSE;
                    if (isWhite) rgb = WHITE;
                    else if (isPale) rgb = PALE;
                    int pieceColour = argb(rgb, alpha);
                    int edgeRgb = PINK;
                    if (isWhite) edgeRgb = PALE;
                    else if (isPale) edgeRgb = ROSE;
                    int edgeColour = argb(edgeRgb, alpha);
                    drawRibbonPiece(previous, current, previousAcross, acrossAxis, previousNormal, normalAxis, left, left + pixel, pixel,
                            pieceColour, edgeColour, column == 0, column == pixelWidth - 1);
                }
            }
            previous = current;
            previousAcross = acrossAxis;
            previousNormal = normalAxis;
            previousEyeSide = eyeSide;
        }
    }

    private void drawRibbonPiece(double[] a, double[] b, double[] acrossA, double[] acrossB, double[] normalA, double[] normalB, double from,
            double to, double thickness, int colour, int edgeColour, boolean hasLeftSide, boolean hasRightSide) {
        double halfThickness = thickness / 2;
        drawSide(a, acrossA, normalA, b, acrossB, normalB, from, halfThickness, to, halfThickness, normalA, colour);
        drawSide(a, acrossA, normalA, b, acrossB, normalB, to, -halfThickness, from, -halfThickness, mul(normalA, -1), colour);
        if (hasLeftSide) {
            drawSide(a, acrossA, normalA, b, acrossB, normalB, from, -halfThickness, from, halfThickness, mul(acrossA, -1), edgeColour);
        }
        if (hasRightSide) drawSide(a, acrossA, normalA, b, acrossB, normalB, to, halfThickness, to, -halfThickness, acrossA, edgeColour);
    }

    // Thousands of sides get drawn a frame and writing straight into the corners is faster
    private void drawSide(double[] a, double[] acrossA, double[] normalA, double[] b, double[] acrossB, double[] normalB, double l0,
            double h0, double l1, double h1, double[] outwards, int colour) {
        for (int k = 0; k < 12; k++) {
            boolean isFirst = k < 3 || k > 8;
            double[] at = b;
            double[] across = acrossB;
            double[] normal = normalB;
            if (k < 6) {
                at = a;
                across = acrossA;
                normal = normalA;
            }
            double length = l1;
            double height = h1;
            if (isFirst) {
                length = l0;
                height = h0;
            }
            corners[k] = at[k % 3] + across[k % 3] * length + normal[k % 3] * height;
        }
        if (colour >>> 24 > 0 && dot(outwards, corners) < 0) addSquare(corners, sumCornerDistances(corners), colour);
    }

    private void drawBall(double y, double radius, double opacity) {
        if (opacity <= 0) return;

        double[] toCamera = mul(toLocal(toWorld(0, y, 0)), -1);
        double[] forwards = normalise(toCamera);
        double[] side = normalise(cross(forwards, Math.abs(forwards[1]) > 0.95 ? X : Y));
        double[] up = cross(side, forwards);
        double distance = lengthOf(toCamera) / scale / radius;
        double edge = Math.sqrt(1 - 1 / (distance * distance));
        if (distance < 1.02) return;
        for (int band = 0; band + 1 < BALL_BANDS.length; band++) {
            for (int segment = 0; segment < CIRCLE_SIDES; segment++) {
                double[][] square = new double[4][];
                for (int corner = 0; corner < 4; corner++) {
                    double ringRadius = edge * BALL_BANDS[corner == 0 || corner == 3 ? band : band + 1];
                    double angle = 2 * Math.PI * (corner < 2 ? segment : segment + 1) / CIRCLE_SIDES;
                    double[] offset = add(mul(forwards, Math.sqrt(1 - ringRadius * ringRadius)),
                            add(mul(side, Math.cos(angle) * ringRadius), mul(up, Math.sin(angle) * ringRadius)));
                    square[corner] = toWorld(offset[0] * radius, y + offset[1] * radius, offset[2] * radius);
                }
                int rgb = ROSE;
                if (band < 2) rgb = WHITE;
                else if (band == 2) rgb = PALE;
                drawSquare(argb(rgb, opacity), square);
            }
        }
    }

    private static double getFlicker(double frame, double strength) {
        return 1 + 0.25 * strength * Math.sin(frame * 0.55);
    }

    private void drawHalo(double x, double y, double z, double radius, int rgb, double strength, double frame, double flicker) {
        double[] centre = toWorld(x, y, z);
        double[] forwards = normalise(centre);
        double[] right = normalise(new double[]{-forwards[2], 0, forwards[0]});
        addHalo(centre, right, cross(right, forwards), radius * scale * getFlicker(frame, flicker), CIRCLE_SIDES, rgb, strength);
    }

    private void drawDisc(Batch batch, double radius, int edgeColour) {
        double pixelRadius = Math.max(1, Math.round(radius / PIXEL)) + 0.2;
        int n = (int) pixelRadius;
        drawPicture(batch, 0, 0, 0, PIXEL, n, n, (i, j) -> {
            double distance = Math.hypot(i, j);
            if (distance > pixelRadius) return 0;
            return argb(n > 1 && distance > pixelRadius - 1 ? edgeColour : WHITE, 1);
        });
    }

    private void drawShine(double radius, int rgb, double strength, double frame, double flicker) {
        double pixelRadius = Math.max(1, Math.round(radius / PIXEL * getFlicker(frame, flicker))) + 0.2;
        int n = (int) pixelRadius;
        drawPicture(glow, 0, 0, 0, PIXEL, n, n, (i, j) -> {
            double distance = Math.hypot(i, j) / pixelRadius;
            if (distance > 1) return 0;
            return argb(rgb, strength * HALO_LEVELS[Math.min(HALO_LEVELS.length - 2,
                    (int) (distance * (HALO_LEVELS.length - 1)))]);
        });
    }

    private void drawPuff(double x, double y, double z, double radius, int seed, int rgb, int darkRgb, double thickness, double time) {
        if (thickness <= 0.02) return;

        int pixelRadius = 11, blobCount = 6;
        double[] blobX = new double[blobCount], blobY = new double[blobCount];
        double[] blobRadius = new double[blobCount];
        for (int blob = 0; blob < blobCount; blob++) {
            double angle = blob * 1.05 + 0.6 * hash(seed, 100 + blob);
            double distance = 0;
            if (blob != 0) distance = 0.42 + 0.2 * hash(seed, 110 + blob);
            double turn = 0.05 * Math.sin(time * 0.05 + blob * 2.1 + seed);
            blobX[blob] = (Math.cos(angle) * distance * 1.35 + turn) * pixelRadius;
            blobY[blob] = (Math.sin(angle) * distance * 0.72 + turn) * pixelRadius;
            blobRadius[blob] = (blob == 0 ? 0.62 : 0.3 + 0.2 * hash(seed, 120 + blob)) * pixelRadius;
        }

        drawPicture(smokeBatch, x, y, z, radius / pixelRadius, pixelRadius + 4, pixelRadius, (i, j) -> {
            double best = 0;
            for (int blob = 0; blob < blobCount; blob++) {
                best = Math.max(best, 1 - Math.hypot(i - blobX[blob], j - blobY[blob]) / blobRadius[blob]);
            }
            if (best <= 0) return 0;
            int pixelColour = darkRgb;
            if (j + 3 * hash(seed + Math.floorDiv(i, 3), 130) > 0.2 * pixelRadius) pixelColour = rgb;
            double edgeAlpha = 1;
            if (best < 0.28) edgeAlpha = 0.35;
            else if (best < 0.55) edgeAlpha = 0.7;
            return argb(pixelColour, thickness * edgeAlpha);
        });
    }

    private void drawPicture(Batch batch, double x, double y, double z, double pixel, int halfWidth, int halfHeight,
            IntBinaryOperator picture) {
        double[] centre = toWorld(x, y, z);
        double[] forwards = normalise(centre);
        double[] right = normalise(new double[]{-forwards[2], 0, forwards[0]});
        double[] up = cross(right, forwards);
        double worldPixel = pixel * scale;
        for (int j = -halfHeight; j <= halfHeight; j++) {
            for (int i = -halfWidth, runStart = i, runColour = 0; i <= halfWidth + 1; i++) {
                int colour = 0;
                if (i <= halfWidth) colour = picture.applyAsInt(i, j);
                if (colour == runColour) continue;
                if (runColour != 0) {
                    for (int coord = 0; coord < 12; coord++) {
                        double sideways = (coord < 3 || coord > 8 ? runStart : i) - 0.5;
                        double upwards = j + (coord < 6 ? -0.5 : 0.5);
                        corners[coord] = centre[coord % 3] + right[coord % 3] * sideways * worldPixel
                                + up[coord % 3] * upwards * worldPixel;
                    }
                    if (batch == null) addSquare(corners, sumCornerDistances(corners), runColour);
                    else for (int coord = 0; coord < 12; coord += 3) {
                        batch.addCorner(corners[coord], corners[coord + 1], corners[coord + 2], 0.5, 0.5, runColour);
                    }
                }
                runStart = i;
                runColour = colour;
            }
        }
    }

    private void drawBeam(double x, double y, double z, double start, double end, double thickness, int rgb, double alpha, double floor) {
        double[] forwards = normalise(new double[]{x, y, z});
        if (forwards[1] * end < floor) end = floor / forwards[1];
        if (end > start) drawBar(mul(forwards, (start + end) / 2), forwards, end - start, thickness, rgb, alpha);
    }

    private void drawStreak(double x, double y, double z, double forwardX, double forwardY, double forwardZ, double length, double thickness,
            int rgb, double alpha) {
        drawBar(new double[]{x, y, z}, normalise(new double[]{forwardX, forwardY, forwardZ}), length, thickness, rgb, alpha);
    }

    private void drawBar(double[] middle, double[] forwards, double length, double thickness, int rgb, double alpha) {
        double[] side = normalise(cross(forwards, Math.abs(forwards[1]) > 0.9 ? Z : Y));
        drawBox(middle, side, forwards, cross(side, forwards), thickness, length, thickness, argb(rgb, alpha),
                argb(darken(rgb, 0.88), alpha), argb(rgb, alpha), 63);
    }

    private void drawCube(double x, double y, double z, double cubeSize, int rgb, double alpha) {
        drawBox(new double[]{x, y, z}, X, Y, Z, cubeSize, cubeSize, cubeSize, argb(rgb, alpha), argb(darken(rgb, 0.85), alpha),
                argb(rgb, alpha), 63);
    }

    // Draws a box but only the sides you ask for. sides has a bit for right, left, top, bottom, front and back
    private void drawBox(double[] centre, double[] widthAxis, double[] heightAxis, double[] depthAxis, double width, double height,
            double depth, int frontColour, int sideColour, int endColour, int sides) {
        double[] middle = toWorld(centre[0], centre[1], centre[2]);
        double[][] half = {directionToWorld(widthAxis, width / 2 * scale), directionToWorld(heightAxis, height / 2 * scale),
                directionToWorld(depthAxis, depth / 2 * scale)};
        int[] colours = {sideColour, endColour, frontColour};
        for (int side = 0; side < 6; side++) {
            int axis = side / 2;
            double[] across = half[(axis + 1) % 3], up = half[(axis + 2) % 3];
            double[] outwards = side % 2 == 0 ? half[axis] : mul(half[axis], -1);
            double[] sideMiddle = add(middle, outwards);
            if ((sides >> side & 1) > 0 && dot(outwards, sideMiddle) < 0) {
                drawSide(sub(sideMiddle, up), across, Y, add(sideMiddle, up), across, Y, -1, 0, 1, 0, outwards, colours[axis]);
            }
        }
    }

    private void setOrigin(double x, double y, double z, double facingX, double facingZ, double size) {
        originX = x;
        originY = y;
        originZ = z;
        aheadX = facingX;
        aheadZ = facingZ;
        rightX = facingZ;
        rightZ = -facingX;
        this.scale = size;
    }

    private double[] toWorld(double x, double y, double z) {
        return new double[]{originX + (rightX * x + aheadX * z) * scale - eye[0], originY + y * scale - eye[1],
                originZ + (rightZ * x + aheadZ * z) * scale - eye[2]};
    }

    private double[] toLocal(double[] direction) {
        return new double[]{direction[0] * rightX + direction[2] * rightZ, direction[1], direction[0] * aheadX + direction[2] * aheadZ};
    }

    private double[] directionToWorld(double[] direction, double length) {
        return mul(new double[]{rightX * direction[0] + aheadX * direction[2], direction[1], rightZ * direction[0] + aheadZ * direction[2]},
                length);
    }

    private void drawFace(double[] a, double[] b, double[] c, double[] d, double[] outwards, int colour) {
        if (colour >>> 24 > 0 && dot(outwards, a) < 0) drawSquare(colour, a, b, c, d);
    }

    private void drawSquare(int colour, double[]... points) {
        for (int i = 0; i < 4; i++) System.arraycopy(points[i], 0, corners, i * 3, 3);
        addSquare(corners, sumCornerDistances(corners), colour);
    }

    private static boolean isBlinkedOff(long id, double frame) {
        return hash(id, 700 + (int) (frame / 4)) < 0.22;
    }

    private static int darken(int rgb, double brightness) {
        return (int) ((rgb >> 16 & 255) * brightness) << 16 | (int) ((rgb >> 8 & 255) * brightness) << 8 | (int) ((rgb & 255) * brightness);
    }

    private static double[] mix(double[] a, double[] b, double t) { return add(a, mul(sub(b, a), t)); }
}
