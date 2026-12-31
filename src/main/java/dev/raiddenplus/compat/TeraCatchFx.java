package dev.raiddenplus.compat;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.*;

import static dev.raiddenplus.compat.SvRaidFxRenderer.getSpreadDirection;
import static dev.raiddenplus.compat.SvRaidFxRenderer.pseudoRandom;
import static dev.raiddenplus.compat.TeraCatchPlan.*;

final class TeraCatchFx {
    private interface Cells {
        void accept(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int strip, int part);
    }

    static final int DARK_COLOUR = 0xFF04040E;
    private static final double DARK_DISTANCE = 46;
    private static final double PIXEL = 1 / 16.0;
    private static final double ARM_LAG_FRAMES = 20;
    private static final double GOLDEN_ANGLE = 2.39996;
    private static final int HALF_ROWS = 46;
    private static final int HALF_COLUMNS = 164;

    private static final String SHARD_TEXTURE = "tera_catch/shard";
    private static final String DOT_TEXTURE = "tera_catch/dot";
    private static final String SPARKLE_TEXTURE = "minecraft:particle/glitter_";

    private static final int WHITE = 0xFFFFFF;
    private static final int CYAN = 0x8FEBFF;
    private static final int BLUE = 0x3C78FF;
    private static final int VIOLET = 0x9A66FF;
    private static final int PINK = 0xFF9ADF;
    private static final int GOLD = 0xFFE9A8;
    private static final int OPAQUE = 0xFF000000;
    private static final int[] STREAM_BOTTOMS = {0x1B3CF0, 0x0FA0F0, 0x6A3CF0, 0x12C8D8};
    private static final int[] STREAM_TOPS = {0x2A7CFF, 0x18D0E0, 0xA050F0, 0x2A60FF};
    private static final int[] STAR_COLOURS = {WHITE, WHITE, 0xBFE0FF, CYAN, 0x9AB4FF, PINK, 0xFFE0C8};
    private static final int[] SPARK_COLOURS = {WHITE, WHITE, CYAN, 0xCFE0FF, PINK, GOLD};
    private static final double[] RIBBON_STRENGTHS = {0.08, 0.22, 0.40, 0.52, 0.44, 0.32, 0.22, 0.14, 0.08, 0.04};
    private static final double[][] GALAXY_ARMS = {{0, 1, 1}, {2.2, 0.88, 0.8}, {4.1, 0.96, 0.9}, {1.1, 0.62, 0.4}, {3.2, 0.74, 0.35},
            {5.2, 0.70, 0.45}};
    private static final int[] DUST_ARMS = {0, 1, 2, 0, 1, 2, 3, 5};
    private static final int[] SPARKLE_FRAMES = {0, 1, 3, 5};
    private static final double[][] CURTAINS = {{-30, 8.5, 44, 0.2, 5.2}, {23, 12, 34, 0.8, 7.5}, {-3, 18, 32, 1.5, 10},
            {-42, 21, 34, 1.5, 11}, {48, 17, 36, 1.0, 9}};
    private static final double[] CURTAIN_STRENGTHS = {0.22, 0.34, 0.26, 0.18, 0.09};

    private final TeraCatchPlan plan;
    private final double frame;
    private final double ballDistance;
    private final Cam camera;
    private final TeraCatchQuads quads;
    private final int teraColour;
    private final int lightColour;
    private final int[] strokeColours;
    private final Vec3 right, up;
    private final Vec3 across;
    private final Vec3 ball;
    private final Vec3 ballDirection;

    private TeraCatchFx(TeraCatchPlan plan, double frame, int teraColour, Cam camera, TeraCatchQuads quads) {
        this.plan = plan;
        this.frame = frame;
        this.teraColour = teraColour;
        this.camera = camera;
        this.quads = quads;
        lightColour = mix(teraColour, WHITE, 0.5);
        strokeColours = new int[]{WHITE, mix(mix(CYAN, teraColour, 0.4), WHITE, 0.25), mix(BLUE, teraColour, 0.55)};
        right = camera.getRight();
        up = camera.getUp();
        across = plan.front.cross(UP);
        ball = plan.getBall(frame).pos();
        ballDistance = ball.distanceTo(camera.pos());
        ballDirection = ball.subtract(camera.pos()).normalize();
    }

    static void draw(TeraCatchPlan plan, double frame, int teraColour, Cam camera, TeraCatchQuads quads) {
        TeraCatchFx effects = new TeraCatchFx(plan, frame, teraColour, camera, quads);
        if (frame >= BALL_RELEASE + 3 && frame < SPACE_CLOSED + 4) effects.drawLaunch();
        if (isInSpace(frame)) {
            effects.drawStars();
            if (!isSpaceClosed(frame)) effects.drawVeil();
        }

        if (frame < FLIGHT_START) {
            effects.drawThrow();
            return;
        }

        effects.drawCurtains();
        if (frame >= DASH_START && frame < BALL_ARRIVES + 6) effects.drawDash();
        if (frame < GALAXY_START + 50) effects.drawFlight();
        if (frame >= GALAXY_START && frame < CRYSTAL_START + 10) effects.drawGalaxy();
        if (frame >= LIGHT_START - 10 && frame < BALL_ARRIVES) effects.drawLight();
        if (frame >= PULL_START && frame < HOVER_START + 10) effects.drawPullIn();
        if (frame >= HOVER_START && frame < CRYSTAL_BURSTS) effects.drawHoverSparks();
        if (frame >= CRYSTAL_BURSTS && frame < BALL_LANDS + 60) effects.drawBurst();
    }

    static void drawDark(TeraCatchPlan plan, double frame, Cam camera, Consumer<Vec3[]> consumer) {
        if (!isInSpace(frame)) return;
        if (!isSpaceClosed(frame)) {
            forEachCell(plan, frame, camera, (axes, b, c, d, strip, part) -> consumer.accept(new Vec3[]{axes, b, c, d}), false);
            return;
        }
        Vec3[] axes = {new Vec3(DARK_DISTANCE, 0, 0), new Vec3(0, DARK_DISTANCE, 0), new Vec3(0, 0, DARK_DISTANCE)};
        for (int face = 0; face < 6; face++) {
            Vec3 centre = camera.pos().add(axes[face / 2].scale(face % 2 == 0 ? 1 : -1));
            Vec3 sideX = axes[(face / 2 + 1) % 3], sideY = axes[(face / 2 + 2) % 3];
            consumer.accept(new Vec3[]{centre.subtract(sideX).add(sideY), centre.subtract(sideX).subtract(sideY),
                    centre.add(sideX).subtract(sideY), centre.add(sideX).add(sideY)});
        }
    }

    private static void forEachCell(TeraCatchPlan plan, double frame, Cam camera, Cells out, boolean edgesOnly) {
        boolean isClosing = frame < SPACE_CLOSED;
        double[][] ranges = new double[DARK_STRIPS][];
        double[][] edgeWidths = new double[DARK_STRIPS][];
        for (int strip = 0; strip < DARK_STRIPS; strip++) {
            ranges[strip] = TeraCatchPlan.getDarkRange(strip, frame);
            edgeWidths[strip] = isClosing ? new double[]{27 + 20 * pseudoRandom(strip, 242), 10, 12, 16}
                    : new double[]{18 + 10 * pseudoRandom(strip, 242), 7, 9, 14};
        }

        Vec3 right = camera.getRight(), up = camera.getUp();
        double cellSize = camera.getHalfHeight() / (HALF_ROWS - 1);
        for (int y = -HALF_ROWS; y < HALF_ROWS; y++) {
            int runStart = 0, lastCell = -1;
            for (int x = -HALF_COLUMNS; x <= HALF_COLUMNS; x++) {
                int cell = -1;
                if (x < HALF_COLUMNS) {
                    double[] stripPos = plan.findStrip(camera.direction().add(right.scale((x + 0.5) * cellSize))
                            .add(up.scale((y + 0.5) * cellSize)));
                    int strip = (int) stripPos[0];
                    double[] range = ranges[strip];
                    if (range != null && stripPos[1] >= range[0] && stripPos[1] <= range[1]) {
                        if (!edgesOnly) cell = 0;
                        else if (isClosing ? range[1] < 180 : range[0] > 0) {
                            double distanceInside;
                            if (isClosing) distanceInside = range[1] - stripPos[1];
                            else distanceInside = stripPos[1] - range[0];
                            for (int part = 0; part < 4 && cell < 0; part++) {
                                if ((distanceInside -= edgeWidths[strip][part]) < 0) cell = strip * 4 + part;
                            }
                        }
                    }
                }
                if (cell == lastCell) continue;
                if (lastCell >= 0) {
                    out.accept(getCellCorner(camera, right, up, cellSize, runStart, y + 1),
                            getCellCorner(camera, right, up, cellSize, runStart, y), getCellCorner(camera, right, up, cellSize, x, y),
                            getCellCorner(camera, right, up, cellSize, x, y + 1), lastCell / 4, lastCell % 4);
                }
                runStart = x;
                lastCell = cell;
            }
        }
    }

    private static Vec3 getCellCorner(Cam camera, Vec3 right, Vec3 up, double cellSize, int x, int y) {
        return camera.pos().add(camera.direction().add(right.scale(x * cellSize)).add(up.scale(y * cellSize)).scale(DARK_DISTANCE));
    }

    private static Vec3 pointOnCircle(Vec3 centre, Vec3 axisX, Vec3 axisY, double angle, double radius) {
        return centre.add(axisX.scale(Math.cos(angle) * radius)).add(axisY.scale(Math.sin(angle) * radius));
    }

    private static double wrap(double value, double length) {
        return value - length * Math.floor(value / length + 0.5);
    }

    private double getDepth(Vec3 pos) { return pos.subtract(camera.pos()).dot(camera.direction()); }

    private boolean blocksView(Vec3 start, Vec3 middle, Vec3 end, double minDepth, double ballGap, double minAlignment) {
        Vec3 toMiddle = middle.subtract(camera.pos());
        return Math.min(getDepth(start), getDepth(end)) < minDepth
                || toMiddle.length() < ballDistance + ballGap && toMiddle.normalize().dot(ballDirection) > minAlignment;
    }

    private void drawThrow() {
        for (int i = 0; i < 22; i++) {
            double progress = (frame / 150 + pseudoRandom(i, 1)) % 1;
            double radius = 1.0 + 2.4 * pseudoRandom(i, 2);
            Vec3 pos = plan.playerPos.add(Math.cos(i * GOLDEN_ANGLE) * radius, 0.2 + 2.4 * pseudoRandom(i, 3) + 0.5 * progress,
                    Math.sin(i * GOLDEN_ANGLE) * radius);
            if (getDepth(pos) > 1.6) drawSparkle(pos, PIXEL * 0.75, 1, progress, i % 3 == 0 ? lightColour : WHITE);
        }

        double size = plan.getBall(frame).radius();
        if (frame < 126) drawSparkle(ball.add(plan.front.scale(size * 1.15)), size / 5, 3, progress(frame, 62, 92), WHITE);
        double age = frame - 122;
        if (age > 10 && age < 66) {
            Vec3 middle = plan.playerPos.add(0, 0.98, 0).add(plan.front.scale(0.1));
            double thickness = 1 - progress(age, 30, 66);
            new PixelGrid(middle, PIXEL, progress(age, 24, 66)).addArc(middle, plan.across, plan.front.add(0, -0.34, 0).normalize(), 2.7,
                    -(smooth(age / 16) * 2 * Math.PI * 0.95), 1.22, progress -> (0.7 + 1.5 * progress) * (0.5 + 0.5 * thickness),
                    strokeColours).draw(1);
        }

        if (frame >= 232 && frame < BALL_RELEASE) {
            int steps = 14;
            Vec3[] handPath = new Vec3[steps + 1];
            for (int i = 0; i <= steps; i++) handPath[i] = plan.getHandPos(frame - i);
            double growth = progress(frame, 232, 240);
            new PixelGrid(ball, PIXEL, 0).addStroke(progress -> {
                int i = Math.min(steps - 1, (int) (progress * steps));
                return handPath[i].lerp(handPath[i + 1], progress * steps - i);
            }, progress -> (2.1 - 1.7 * progress) * growth, 2.4, strokeColours).draw(1);
        }

        if (frame < BALL_RELEASE) return;
        double progress = progress(frame, BALL_RELEASE, FLIGHT_START);
        Vec3 start = plan.getHandPos(BALL_RELEASE - 0.5);
        Vec3 line = ball.subtract(start);
        if (line.lengthSqr() < 1e-4) return;
        new PixelGrid(start.lerp(ball, 0.5), PIXEL, 0).addLine(start, ball, progressAlong -> 0.8 + 2.4 * progressAlong).draw(1);
        for (int i = 0; i < 8; i++) {
            Vec3 direction = pointOnCircle(Vec3.ZERO, right, up, i * GOLDEN_ANGLE, 1).add(line.normalize().scale(0.4));
            int colour = new int[]{mix(teraColour, CYAN, 0.35), 0x74E6FF, mix(CYAN, WHITE, 0.6), 0x93A4FF}[i % 4];
            drawCube(start.add(direction.scale(0.25 + (0.7 + 0.6 * pseudoRandom(i, 4)) * progress)), PIXEL * 0.6, i, frame * 9, colour);
        }
    }

    private void drawLaunch() {
        Vec3 hand = plan.getHandPos(BALL_RELEASE - 0.5);
        Vec3 direction = plan.getBall(FLIGHT_START).pos().subtract(hand).normalize();
        Vec3 axisX = direction.cross(UP).normalize(), axisY = axisX.cross(direction);
        for (int i = 0; i < 84; i++) {
            double bornAt = 287 + 4 * pseudoRandom(i, 171);
            double progress = progress(frame, bornAt, bornAt + 9 + 7 * pseudoRandom(i, 172));
            if (progress <= 0 || progress >= 1) continue;
            Vec3 outward = pointOnCircle(direction, axisX, axisY, i * GOLDEN_ANGLE, 0.16 + 0.62 * pseudoRandom(i, 173)).normalize();
            Vec3 start = hand.add(outward.scale(0.4 + 8 * progress * progress));
            Vec3 end = hand.add(outward.scale(0.5 + 8 * Math.pow(progress, 0.8)));
            if (!blocksView(start, start.lerp(end, 0.5), end, 0.7, 0.3, 0.9)) {
                drawStreak(start, end, 0.10 + 0.40 * pseudoRandom(i, 174), i, WHITE, i % 3 == 0 ? CYAN : 0xD8F4FF, 1);
            }
        }
    }

    private void drawFlight() {
        Vec3 ahead = plan.front;
        double streamStrength = progress(frame, FLIGHT_START, 303) * (1 - smooth(progress(frame, 428, 478)));
        if (streamStrength > 0) {
            for (int i = 0; i < 28; i++) {
                double offset = wrap(pseudoRandom(i, 84) * 34 - getDrift(frame) * (1.1 + 0.9 * pseudoRandom(i, 83)), 34);
                Vec3 middle = pointOnCircle(ball.add(ahead.scale(offset)), across, UP.scale(0.8), i * GOLDEN_ANGLE,
                        2.6 + 8 * pseudoRandom(i, 81));
                if (getDepth(middle) < ballDistance + 0.8 && middle.subtract(camera.pos()).normalize().dot(ballDirection) > 0.3) continue;
                int bottomColour = STREAM_BOTTOMS[i % 4];
                int topColour = mix(STREAM_TOPS[i % 4], teraColour, 0.12);
                drawStream(middle, 7 + 8 * pseudoRandom(i, 82), 0.9 + 2.2 * pseudoRandom(i, 85), i, bottomColour, topColour,
                        1.3 * streamStrength * (1 - Math.abs(offset) / 17));
            }
        }

        double strength = progress(frame, FLIGHT_START, 303) * (1 - progress(frame, 388, 430));
        for (int i = 0; i < 30; i++) {
            double offset = wrap(pseudoRandom(i, 74) * 26 - (frame - FLIGHT_START) / 60 * (16 + 12 * pseudoRandom(i, 73)), 26);
            Vec3 middle = pointOnCircle(ball.add(ahead.scale(offset)), across, UP.scale(0.8), i * GOLDEN_ANGLE + 1,
                    1.0 + 5 * pseudoRandom(i, 71));
            Vec3 halfLength = ahead.scale((1.4 + 2.6 * pseudoRandom(i, 72)) / 2);
            if (!blocksView(middle.subtract(halfLength), middle, middle.add(halfLength), 0.8, 0.3, 0.86)) {
                drawStreak(middle.subtract(halfLength), middle.add(halfLength), 0.035, i, i % 4 == 0 ? PINK : WHITE, WHITE, 0.9 * strength);
            }
        }

        drawBallGlow(progress(frame, FLIGHT_START, 302) * (1 - 0.35 * progress(frame, 400, 440)) * (1 - progress(frame, 452, 480)));
        for (int i = 0; i < 26; i++) {
            double progress = progress(frame, 359 + 0.5 * i, 375 + 0.5 * i);
            if (progress <= 0 || progress >= 1) continue;
            Vec3 middle = pointOnCircle(ball.add(ahead.scale(7 - 12 * progress)), across, UP, i * GOLDEN_ANGLE,
                    0.7 + 2.6 * pseudoRandom(i, 153));
            Vec3 halfLength = ahead.scale(2.6);
            if (!blocksView(middle.subtract(halfLength), middle, middle.add(halfLength), 0.8, 0.4, 0.80)) {
                drawStreak(middle.subtract(halfLength), middle.add(halfLength), 0.10 + 0.42 * pseudoRandom(i, 155), 90 + i, WHITE, CYAN, 1);
            }
        }

        drawRings(progress(frame, FLIGHT_START - 4, 303) * (1 - progress(frame, 420, 452)));
        double trailProgress = progress(frame, FLIGHT_START, FLIGHT_START + 14);
        if (trailProgress < 1) {
            Vec3 tail = plan.getHandPos(BALL_RELEASE - 0.5).lerp(ball, 0.3 + 0.7 * trailProgress);
            new PixelGrid(ball, PIXEL, 0).addLine(tail, ball, progress -> (0.8 + 2.4 * progress) * (1 - 0.6 * trailProgress)).draw(1);
        }

        for (int i = 0; i < 240; i++) {
            double bornAt = FLIGHT_START + (i + pseudoRandom(i, 87)) * 0.62;
            double age = (frame - bornAt) / (40 + 46 * pseudoRandom(i, 86));
            if (age <= 0 || age >= 1) continue;
            double radius = (0.12 + 1.5 * Math.pow(age, 0.7)) * pseudoRandom(i, 88);
            Vec3 pos = pointOnCircle(plan.getPastPos(bornAt, frame).subtract(ahead.scale(0.25)), across, UP, i * GOLDEN_ANGLE, radius);
            if (pos.distanceTo(camera.pos()) < 0.8) continue;
            if (i % 7 == 0) drawSparkle(pos, PIXEL * (0.25 + 0.3 * pseudoRandom(i, 90)), 3, age, i % 3 == 0 ? CYAN : WHITE);
            else drawSpark(pos, PIXEL * (0.18 + 0.28 * pseudoRandom(i, 89)) * (1 - 0.5 * age), pickColour(i));
        }
        drawShafts();
    }

    private void drawBallGlow(double strength) {
        if (strength <= 0) return;
        Vec3 behind = ball.add(camera.direction().scale(BALL_RADIUS * 1.4));
        new PixelGrid(behind, BALL_RADIUS / 5, 0).addDisc(BALL_RADIUS * 2.15, mix(BLUE, teraColour, 0.15))
                .addDisc(BALL_RADIUS * 1.85, mix(0x3AA8FF, teraColour, 0.2)).addDisc(BALL_RADIUS * 1.55, mix(CYAN, WHITE, 0.35))
                .drawGlow(0.6 * strength);
    }

    private Vec3 curl(Vec3 pos) {
        double curl = smooth(progress(frame, 392, 462));
        if (curl <= 0) return pos;
        Vec3[] axes = plan.getGalaxyAxes();
        Vec3 offset = pos.subtract(ball);
        double x = offset.dot(axes[0]), y = offset.dot(axes[1]);
        double radius = Math.hypot(x, y);
        return pointOnCircle(ball, axes[0], axes[1], Math.atan2(y, x) - curl * 2.6 * Math.exp(-radius / 9), radius * (1 - 0.45 * curl))
                .add(axes[2].scale(offset.dot(axes[2]) * (1 - 0.82 * curl)));
    }

    private void drawStream(Vec3 middle, double length, double width, int seed, int bottomColour, int topColour, double strength) {
        if (strength <= 0.02) return;

        int rows = 7, columns = 14;
        double rowHeight = width * (1 - 0.5 * smooth(progress(frame, 392, 462))) / rows;
        Vec3 lastPos = null, lastSide = null;
        for (int i = 0; i <= columns; i++) {
            double progress = (double) i / columns - 0.5;
            Vec3 pos = curl(middle.add(plan.front.scale(progress * length)));
            Vec3 toPos = pos.subtract(camera.pos());
            Vec3 side = curl(middle.add(plan.front.scale(progress * length + 0.1))).subtract(pos).cross(toPos);
            boolean isVisible = side.lengthSqr() > 1e-8 && toPos.dot(camera.direction()) > 0.6 && plan.isDark(toPos, frame);
            side = side.normalize();
            if (isVisible && lastPos != null) {
                double endFade = Math.cos(Math.PI * (progress - 0.5 / columns) * 0.94);
                double wave = rowHeight * Math.round(2.2 * Math.sin(seed * 2.1 + i * 0.36 + frame * 0.05)) / 2;
                for (int j = 0; j < rows; j++) {
                    double edgeDistance = Math.abs(2.0 * j / (rows - 1) - 1);
                    double y0 = (j - rows / 2.0) * rowHeight + wave;
                    double y1 = y0 + rowHeight;
                    int colour = dimColour(mix(bottomColour, topColour, j / (rows - 1.0)),
                            strength * endFade * (1 - edgeDistance * edgeDistance) * (0.75 + 0.25 * pseudoRandom(seed * 17 + i / 2 * 3 + j,
                            77)) + 0.02);
                    drawGlow(lastPos.add(lastSide.scale(y1)), lastPos.add(lastSide.scale(y0)), pos.add(side.scale(y0)),
                            pos.add(side.scale(y1)), colour);
                }
            }
            lastPos = isVisible ? pos : null;
            lastSide = side;
        }
    }

    private void drawVeil() {
        int[] colours;
        if (frame < SPACE_CLOSED) {
            colours = new int[]{WHITE, CYAN, 0x3A9CFF, 0x2A48F0};
        } else {
            colours = new int[]{mix(CYAN, WHITE, 0.7), mix(CYAN, teraColour, 0.25), mix(0x2A9CFF, teraColour, 0.25), 0x2A48F0};
        }
        double[] strengths = {1, 0.9, 0.6, 0.35};
        forEachCell(plan, frame, camera, (a, b, c, d, strip, part) -> {
            double nearness = (ballDistance + 3 + 18 * pseudoRandom(strip, 241)) / DARK_DISTANCE;
            quads.addQuad(DOT_TEXTURE, part > 0, camera.pos().lerp(a, nearness), camera.pos().lerp(b, nearness),
                    camera.pos().lerp(c, nearness), camera.pos().lerp(d, nearness), 0, 0, 1, 1, part == 0 ? OPAQUE | colours[0]
                    : dimColour(colours[part], strengths[part]));
        }, true);
    }

    private void drawDash() {
        Vec3 pos = plan.getPathPos(frame);
        Vec3 ahead = plan.getPathDirection(0.99);
        double speed = Math.min(1, pos.distanceTo(plan.getPathPos(frame - 3)) / 0.35);
        if (speed < 0.1) return;
        Vec3 tail = plan.getPathPos(frame - 9);
        if (pos.subtract(tail).length() > 0.15) {
            new PixelGrid(pos, PIXEL * 0.75, 0).addLine(tail, pos, progress -> (0.4 + 3.2 * progress) * speed).drawGlow(0.75 * speed);
        }
        Vec3 axisX = ahead.cross(UP).normalize(), axisY = axisX.cross(ahead);
        for (int i = 0; i < 22; i++) {
            double distanceBehind = 0.2 + 2.2 * ((pseudoRandom(i, 182) + frame * 0.05) % 1);
            Vec3 end = pointOnCircle(pos.subtract(ahead.scale(distanceBehind)), axisX, axisY, i * GOLDEN_ANGLE,
                    0.35 + 1.3 * pseudoRandom(i, 181));
            Vec3 start = end.subtract(ahead.scale(1.5 * speed));
            if (Math.min(getDepth(start), getDepth(end)) > 0.6) drawStreak(start, end, 0.03, i, WHITE, WHITE, 0.7 * speed);
        }
    }

    private void drawStars() {
        Vec3 centre = plan.getPathPos(frame);
        double travelled = getDrift(frame);
        double speed = getDrift(frame + 1) - travelled;
        double centreDistance = centre.distanceTo(camera.pos());
        Vec3 centreDirection = centre.subtract(camera.pos()).normalize();
        for (int i = 0; i < 2600; i++) {
            boolean isDust = i % 5 == 0;
            double radius = isDust ? 7 : 28;
            double offset = wrap(pseudoRandom(i, 191) * 2 * radius - travelled, 2 * radius);
            Vec3 pos = pointOnCircle(centre.add(plan.front.scale(offset)), across, UP, 2 * Math.PI * pseudoRandom(i, 193),
                    radius * Math.sqrt(pseudoRandom(i, 192)));
            Vec3 toStar = pos.subtract(camera.pos());
            double depth = toStar.dot(camera.direction());
            double distance = toStar.length();
            double edgeFade = Math.min(1, (radius - Math.abs(offset)) / (0.15 * radius));
            if (depth < 0.7 || edgeFade <= 0.1 || distance < centreDistance * 1.1 && toStar.dot(centreDirection) > distance * 0.985
                    || !plan.isDark(toStar, frame)) {
                continue;
            }
            double twinkle = 0.5 + 0.5 * Math.sin(frame * (0.06 + 0.10 * pseudoRandom(i, 194)) + i * 1.7);
            int rgb = STAR_COLOURS[i % 7];
            if (i % 47 == 3) {
                drawSparkle(pos, depth * 0.0030 + PIXEL * 0.10, 3, 0.35 + 0.3 * twinkle, rgb);
                continue;
            }
            double size = (depth * (0.0024 + 0.0036 * Math.pow(pseudoRandom(i, 195), 3)) + (isDust ? PIXEL * 0.14 : 0)) * edgeFade
                    * (0.6 + 0.4 * twinkle);
            if (isDust && speed * 3 > size * 1.6) {
                Vec3 halfWidth = plan.front.cross(toStar).normalize().scale(size / 2);
                Vec3 tail = pos.subtract(plan.front.scale(speed * 3));
                if (getDepth(tail) > 0.5) {
                    drawGlow(tail.add(halfWidth), tail.subtract(halfWidth), pos.subtract(halfWidth), pos.add(halfWidth),
                            dimColour(rgb, 0.8));
                }
            } else {
                drawSpark(pos, size, mix(0x101838, rgb, 0.35 + 0.65 * twinkle));
            }
        }
        drawRibbons(centre);
        if (frame >= 384) drawShootingStars(centre);
    }

    private void drawRibbons(Vec3 centre) {
        double strength = 0.45 + 0.55 * progress(frame, 400, 450);
        double seconds = frame / 60;
        double travelled = getDrift(frame) - getDrift(500);
        double lateTint = 0.6 * smooth(progress(frame, 540, 600)) * (1 - smooth(progress(frame, 640, 676)));
        int count = 26, columns = 38;
        int[] bottomColours = {0x18C8F0, 0x2A58F0, 0x6A34E8, 0x16D0C0, 0x2090F0};
        int[] topColours = {0x2048E0, 0x6A30E0, 0xB83CA8, 0x1C64F0, 0x1C38D8};
        for (int i = 0; i < count; i++) {
            Vec3 direction = getSpreadDirection(i, count);
            Vec3 axisX = direction.cross(new Vec3(pseudoRandom(i, 201) - 0.5, 1.2 * (pseudoRandom(i, 202) - 0.5) + 0.3,
                    pseudoRandom(i, 203) - 0.5)).normalize();
            Vec3 axisY = direction.cross(axisX);
            double distance = 11 + 13 * pseudoRandom(i, 204);
            double length = distance * (0.8 + 0.5 * pseudoRandom(i, 205));
            double rowHeight = distance * (0.026 + 0.026 * pseudoRandom(i, 206)) * 1.1;
            double phase = i * 1.9;
            Vec3 middle = centre.add(direction.scale(distance)).subtract(plan.front.scale(0.22 * travelled));
            int bottomColour = mix(mix(bottomColours[i % 5], teraColour, 0.10), 0xA02CE8, lateTint);
            int topColour = mix(mix(topColours[i % 5], teraColour, 0.10), 0xC02C8C, lateTint);
            Vec3 halfStep = axisX.scale(length / columns / 2);
            for (int j = 0; j < columns; j++) {
                double progress = (j + 0.5) / columns - 0.5;
                double fold = 0.14 * distance * Math.sin(progress * 5.5 + phase + seconds * 0.7)
                        + 0.06 * distance * Math.sin(progress * 13 - seconds * 1.1 + 2 * phase);
                Vec3 pos = middle.add(axisX.scale(progress * length)).add(axisY.scale(Math.round(fold / rowHeight * 2) * rowHeight / 2));
                Vec3 toPos = pos.subtract(camera.pos());
                if (toPos.dot(camera.direction()) < 0.45 * toPos.length() || !plan.isDark(toPos, frame)) continue;
                double endFade = Math.cos(Math.PI * progress * 0.96);
                double pulse = 0.65 + 0.35 * Math.sin(j * 0.28 + seconds * 1.5 + phase);
                for (int row = 0; row < RIBBON_STRENGTHS.length; row++) {
                    Vec3 bottom = pos.add(axisY.scale((row - RIBBON_STRENGTHS.length / 2.0) * rowHeight));
                    Vec3 top = bottom.add(axisY.scale(rowHeight));
                    drawGlow(top.subtract(halfStep), bottom.subtract(halfStep), bottom.add(halfStep), top.add(halfStep),
                            dimColour(mix(bottomColour, topColour, row / (RIBBON_STRENGTHS.length - 1.0)),
                            1.9 * RIBBON_STRENGTHS[row] * endFade * pulse * strength));
                }
            }
        }
    }

    private void drawShootingStars(Vec3 centre) {
        Vec3 forward = rotate(plan.front, 50);
        Vec3 side = forward.cross(UP);
        for (int i = 0; i < 26; i++) {
            double progress = (frame - (384 + i * 11.5)) / (18 + 16 * pseudoRandom(i, 211));
            if (progress <= 0 || progress >= 1) continue;
            double distance = 4 + 10 * pseudoRandom(i, 212);
            double sideOffset = (2 * pseudoRandom(i, 214) - 1) * distance * 0.9 + 1.5;
            Vec3 start = centre.add(forward.scale(distance)).add(side.scale(sideOffset))
                    .add(0, (pseudoRandom(i, 215) - 0.5) * distance * 0.8, 0);
            Vec3 direction = pointOnCircle(Vec3.ZERO, side, UP, 2 * Math.PI * pseudoRandom(i, 213), 1)
                    .add(forward.scale(0.5 * (pseudoRandom(i, 216) - 0.5))).normalize();
            Vec3 head = start.add(direction.scale(0.55 * distance * progress));
            Vec3 tail = head.subtract(direction.scale(0.45 * distance * Math.sin(Math.PI * progress)));
            if (plan.isDark(head.subtract(camera.pos()), frame)) {
                drawStreak(tail, head, 0.016 * distance + 0.02, i, i % 4 == 1 ? 0xFFD8E8 : WHITE, CYAN, 1);
            }
        }

        for (double[] flash : new double[][]{{462, 30, 2.6, 0.5, 3.5}, {534, 26, -4.6, 2.2, 5}, {594, 28, -2.2, -1.2, 2.5}}) {
            double progress = (frame - flash[0]) / flash[1];
            if (progress <= 0 || progress >= 1) continue;
            Vec3 pos = centre.add(side.scale(flash[2])).add(0, flash[3], 0).add(forward.scale(flash[4]));
            double distance = pos.distanceTo(camera.pos());
            double width = 0.007 * distance;
            for (int j = 0; j < 2; j++) {
                Vec3 direction = right.scale(0.74).add(up.scale(j == 0 ? 0.67 : -0.67))
                        .scale(0.20 * distance * Math.sin(Math.PI * progress));
                drawStreak(pos.subtract(direction), pos.add(direction), width * 1.4, j, WHITE, 0xC8B8FF, 1);
            }
            new PixelGrid(pos, width * 0.8, 0).addDisc(width * 4 * Math.sin(Math.PI * progress), WHITE).draw(1);
        }
    }

    private void drawRings(double strength) {
        if (strength <= 0) return;
        double turn = (frame - FLIGHT_START) * 0.13 + Math.max(0, frame - RINGS_SPEED_UP) * 0.10;
        double[][] rings = {{0.36, 0.11, 0.30, 0.10}, {0.43, 0.0, -0.14, 0.26}, {0.33, -0.13, 0.12, -0.22}};
        for (int i = 0; i < 3; i++) {
            Vec3 normal = new Vec3(rings[i][2], 1, rings[i][3]).normalize();
            Vec3 axisX = normal.cross(new Vec3(0, 0, 1)).normalize();
            new PixelGrid(ball, BALL_RADIUS / 8, 0).addArc(ball.add(normal.scale(rings[i][1])), axisX, axisX.cross(normal),
                    turn * (1 - 0.15 * i) + 2.1 * i, 4.9, rings[i][0], progress -> strength * (0.3 + 0.75 * progress),
                    new int[]{WHITE, WHITE, CYAN}).draw(1);
        }
    }

    private void drawShafts() {
        double strength = progress(frame, 374, 392) * (1 - progress(frame, 426, 450));
        if (strength <= 0) return;

        Vec3 top = plan.getPastPos(392, frame).add(0, 1.7, 0).add(plan.front.scale(0.8));
        for (int i = 0; i < 9; i++) {
            double angle = 2 * Math.PI * i / 9 + 0.4 * pseudoRandom(i, 90);
            Vec3 bottom = top.add(across.scale(Math.cos(angle) * (2.2 + 1.6 * pseudoRandom(i, 91))))
                    .add(plan.front.scale(Math.sin(angle) * (2.2 + 1.6 * pseudoRandom(i, 93)))).add(0, -7.5, 0);
            double width = 0.30 + 0.35 * pseudoRandom(i, 92);
            int colour;
            if (i % 2 == 0) colour = mix(VIOLET, teraColour, 0.1);
            else colour = mix(0x2A9CFF, teraColour, 0.3);
            drawBar(top, bottom, 0.03, width * 1.9, colour, 0.26 * strength);
            drawBar(top, bottom, 0.015, width * 0.9, mix(colour, WHITE, 0.3), 0.22 * strength);
        }

        if (getDepth(top) < 0.8) return;
        new PixelGrid(top, PIXEL / 2, 0).addDisc(0.42, mix(VIOLET, BLUE, 0.4)).addDisc(0.28, mix(VIOLET, WHITE, 0.5)).addDisc(0.17, WHITE)
                .drawGlow(0.8 * strength);
    }

    private void drawGalaxy() {
        Vec3[] axes = plan.getGalaxyAxes();
        Vec3 axisX = axes[0], axisY = axes[1];
        DoubleFunction<Vec3> centreAt = fraction -> plan.getPastPos(frame - ARM_LAG_FRAMES * Math.min(1, fraction) * Math.min(1, fraction),
                frame);
        drawBallGlow(0.65 * progress(frame, 452, 480) * (1 - progress(frame, 600, 620)));
        double drawnIn = smooth(progress(frame, GALAXY_SHRINKS, 620));
        double opened = smooth(progress(frame, GALAXY_START, 470));
        double reach = 5.2 * (0.3 + 0.7 * opened) * Math.pow(1 - drawnIn, 0.8);
        double spin = -(frame - GALAXY_START) / 60 * 0.85 - drawnIn * 3.4;
        if (drawnIn < 0.985) {
            PixelGrid glow = new PixelGrid(ball, axisX, axisY, PIXEL * 1.5, 0);
            PixelGrid arms = new PixelGrid(ball, axisX, axisY, PIXEL * 0.75, 0);
            arms.gapsAlong = progress -> 1 - opened * (0.80 - 0.80 * Math.max(0, Math.min(1, (progress - 0.08) / 0.42)));
            glow.gapsAlong = progress -> Math.max(0, (progress - 0.45) / 0.3);
            for (int arm = 0; arm < GALAXY_ARMS.length; arm++) {
                double startAngle = GALAXY_ARMS[arm][0] + spin;
                double armLength = GALAXY_ARMS[arm][1] * reach;
                double thickness = GALAXY_ARMS[arm][2] * Math.min(1, reach / 2);
                int colour;
                if (arm % 3 == 0) colour = mix(CYAN, WHITE, 0.35);
                else if (arm % 3 == 1) colour = lightColour;
                else colour = mix(0x74C8FF, teraColour, 0.2);
                int edgeColour = arm == 1 ? mix(VIOLET, teraColour, 0.1) : 0x3C64FF;
                DoubleFunction<Vec3> line = progress -> {
                    double fraction = 0.085 + 0.915 * progress;
                    double angle = startAngle - 3.0 * Math.log(fraction + 0.06);
                    return centreAt.apply(armLength * fraction / 5.2).add(axisX.scale(Math.cos(angle) * armLength * fraction))
                            .add(axisY.scale(Math.sin(angle) * armLength * fraction));
                };
                arms.addStroke(line, progress -> thickness * (0.45 + 0.85 * Math.sin(Math.PI * Math.min(1, progress * 1.25))),
                        armLength * 3.4, new int[]{mix(colour, WHITE, 0.7), colour, mix(colour, BLUE, 0.5)});
                glow.addStroke(line, progress -> thickness * (0.4
                        + 2.2 * Math.sin(Math.PI * Math.min(1, progress * 1.7)) * (0.4 + progress)), armLength * 3.4,
                        new int[]{mix(0x2A9CFF, teraColour, 0.15), edgeColour, edgeColour});
            }
            glow.drawGlow(0.60 * opened * (1 - drawnIn));
            arms.draw(1);
        }

        if (drawnIn > 0.2) {
            new PixelGrid(ball.add(camera.direction().scale(0.3)), PIXEL * 0.75, 0).addDisc(0.62 * drawnIn, mix(BLUE, teraColour, 0.2))
                    .addDisc(0.46 * drawnIn, mix(CYAN, teraColour, 0.2)).drawGlow(0.55 * drawnIn);
        }
        double fadedOut = progress(frame, LIGHT_START, 634);
        int count = 4400;
        for (int i = 0; i < count; i++) {
            double twinkle = Math.sin(frame * 0.16 + i * 1.7);
            if (pseudoRandom(i, 97) > opened * 1.2 || pseudoRandom(i, 98) < fadedOut || twinkle < -0.75) continue;
            double fraction = 0.10 + 0.95 * Math.pow(pseudoRandom(i, 92), 0.8);
            double angle = GALAXY_ARMS[DUST_ARMS[i % 8]][0] + spin - 3.0 * Math.log(fraction + 0.06)
                    + (0.08 + 0.22 * fraction) * (pseudoRandom(i, 93) + pseudoRandom(i, 99) - 1);
            double radius = reach * fraction;
            double delay = 0.5 * (1 - pseudoRandom(i, 96)) * fraction;
            double gathered = smooth(progress(drawnIn * 1.5, delay, delay + 0.9));
            Vec3 armPos = pointOnCircle(centreAt.apply(radius / 5.2), axisX, axisY, angle, radius)
                    .add(axes[2].scale((pseudoRandom(i, 94) + pseudoRandom(i, 100) - 1) * (0.10 + 0.16 * radius)));
            Vec3 ballPos = ball.add(rotate(getSpreadDirection(i, count), frame * (2 + 2 * pseudoRandom(i, 101)))
                    .scale(0.44 * (0.72 + 0.65 * pseudoRandom(i, 95) * pseudoRandom(i, 102))));
            Vec3 pos = armPos.lerp(ballPos, gathered);
            double distance = pos.distanceTo(camera.pos());
            if (i % 131 == 0) drawSparkle(pos, Math.min(PIXEL * (0.8 - 0.4 * gathered), 0.0035 * distance), 3, 0.5 + 0.45 * twinkle, WHITE);
            else drawSpark(pos, PIXEL * (0.24 + 0.50 * Math.pow(pseudoRandom(i, 103), 4)) * (1 + 0.3 * gathered)
                    * Math.min(1, distance / 4 + 0.35 * gathered), pickColour(i));
        }

        for (int i = 0; i < 110; i++) {
            double bornAt = 425 + i * 1.9;
            double age = (frame - bornAt) / (60 + 40 * pseudoRandom(i, 161));
            if (age <= 0 || age >= 1) continue;
            Vec3 pos = pointOnCircle(plan.getPastPos(bornAt, frame), axisX, axisY, i * GOLDEN_ANGLE, 0.25 + 1.5 * pseudoRandom(i, 162))
                    .add(0, 0.5 * (pseudoRandom(i, 163) - 0.5) - 0.7 * age * age, 0);
            if (getDepth(pos) < 1.5) continue;
            if (i % 10 == 0) drawSparkle(pos, Math.min(PIXEL * 0.6, 0.003 * pos.distanceTo(camera.pos())), 3, age, WHITE);
            else drawSpark(pos, PIXEL * (0.5 + 0.4 * pseudoRandom(i, 164)) * (1 - 0.8 * age), pickColour(i));
        }
    }

    private void drawLight() {
        Vec3 centre = ball;
        double viewSize = camera.getHalfHeight() * ballDistance;
        double discSize;
        if (frame < 640) discSize = smooth(progress(frame, LIGHT_START - 10, 637));
        else discSize = 1 - smooth(progress(frame, 640, 655));
        if (discSize > 0) {
            Vec3 inFront = centre.subtract(camera.direction().scale(BALL_RADIUS * 2.2));
            new PixelGrid(inFront, PIXEL * 0.75, 0).addDisc(0.46 * viewSize * discSize * 1.75, mix(BLUE, teraColour, 0.3))
                    .addDisc(0.46 * viewSize * discSize * 1.35, mix(CYAN, teraColour, 0.1)).drawGlow(0.55);
            new PixelGrid(inFront, PIXEL * 0.75, 0).addDisc(0.46 * viewSize * discSize, mix(CYAN, WHITE, 0.65))
                    .addDisc(0.42 * viewSize * discSize, WHITE).draw(1);
        }

        double rayStrength = progress(frame, 644, 649) * (1 - progress(frame, 656, 670));
        double glowStrength = progress(frame, 644, 649) * (1 - progress(frame, 664, 694));
        double glowSize = 0.5 + 0.5 * glowStrength;
        if (glowStrength > 0) {
            Vec3 behind = centre.add(camera.direction().scale(0.5));
            new PixelGrid(behind, PIXEL * 0.75, 0).addDisc(1.35 * viewSize * glowSize, mix(0x2A50C0, teraColour, 0.2))
                    .addDisc(0.95 * viewSize * glowSize, mix(BLUE, teraColour, 0.35))
                    .addDisc(0.74 * viewSize * glowSize, mix(CYAN, teraColour, 0.4))
                    .addDisc(0.54 * viewSize * glowSize, mix(CYAN, WHITE, 0.5)).drawGlow(0.50 * glowStrength);
            double[][] rays = {{0.55, 0.70}, {1.85, 0.34}, {3.02, 0.66}, {4.25, 0.36}, {5.66, 0.74}};
            for (int i = 0; i < rays.length && rayStrength > 0; i++) {
                double length = viewSize * 2.6 * progress(frame, 642, 652);
                double width = viewSize * rays[i][1] * (0.25 + 0.75 * rayStrength);
                Vec3 direction = pointOnCircle(Vec3.ZERO, right, up, rays[i][0] + (frame - 640) * 0.0015, 1);
                DoubleFunction<Vec3> line = progress -> behind.add(direction.scale(0.42 * viewSize + length * progress));
                int edgeColour = mix(CYAN, lightColour, 0.4);
                new PixelGrid(behind, PIXEL * 0.75, 0).inBlocks().addStroke(line, progress -> width * (0.10 + 0.90 * progress), length,
                        new int[]{edgeColour, edgeColour, mix(BLUE, teraColour, 0.3)}).drawGlow(0.5);
                new PixelGrid(behind, PIXEL * 0.75, 0).inBlocks()
                        .addStroke(line, progress -> width * (0.08 + 0.45 * progress), length, new int[]{WHITE, WHITE, WHITE}).drawGlow(1);
            }
        }

        double ringProgress = progress(frame, 646, 682);
        if (ringProgress > 0 && ringProgress < 1) {
            drawCircle(new PixelGrid(centre, PIXEL * 0.5, smooth(progress(ringProgress, 0.6, 1))), right, up,
                    viewSize * (0.55 + 1.5 * (1 - (1 - ringProgress) * (1 - ringProgress))), 1.6 * (1 - 0.4 * ringProgress), CYAN);
        }
        double secondRingProgress = progress(frame, 649, 690);
        if (secondRingProgress > 0 && secondRingProgress < 1) {
            drawCircle(new PixelGrid(centre, PIXEL * 0.5, smooth(progress(secondRingProgress, 0.5, 1))), right, up,
                    viewSize * (0.25 + (1 - (1 - secondRingProgress) * (1 - secondRingProgress))), 0.9, CYAN);
        }

        double sparkStrength = progress(frame, 650, 664) * (1 - progress(frame, 684, 706));
        Vec3 sparkCentre = plan.getPastPos(Math.min(frame, DASH_START), frame);
        if (sparkStrength > 0) {
            for (int i = 0; i < 900; i++) {
                if (pseudoRandom(i, 221) > sparkStrength) continue;
                Vec3 pos = sparkCentre.add(getSpreadDirection((i * 89) % 900, 900)
                        .scale(0.5 + 3.4 * pseudoRandom(i, 222) * (0.6 + 0.4 * progress(frame, 650, 690))));
                Vec3 toPos = pos.subtract(camera.pos());
                double depth = toPos.dot(camera.direction());
                double twinkle = 0.5 + 0.5 * Math.sin(frame * 0.22 + i * 1.3);
                if (depth < 0.8 || depth < ballDistance && toPos.normalize().dot(ballDirection) > 0.985) continue;
                if (i % 14 == 0) drawSparkle(pos, depth * 0.0055, 3, 0.3 + 0.4 * twinkle, i % 28 == 0 ? WHITE : GOLD);
                else drawSpark(pos, depth * (0.0062 + 0.012 * Math.pow(pseudoRandom(i, 223), 3)) * (0.5 + 0.5 * twinkle),
                        i % 5 == 0 ? CYAN : WHITE);
            }
        }

        Vec3 burstCentre = plan.getPastPos(650, frame);
        double age = progress(frame, 644, 703);
        double spread = 1 - Math.pow(1 - age, 2.2);
        if (age > 0 && age < 1) {
            for (int i = 0; i < 110; i++) {
                Vec3 pos = burstCentre.add(getSpreadDirection((i * 47) % 110, 110).scale(0.35 + (0.5 + 1.5 * pseudoRandom(i, 99)) * spread))
                        .add(0, -0.25 * age * age, 0);
                if (getDepth(pos) < (i % 12 == 0 ? 0.7 * ballDistance : 0.35)) continue;
                if (i % 12 == 0) drawSparkle(pos, PIXEL * 0.35, 3, 0.15 + 0.85 * age, i % 24 == 0 ? GOLD : WHITE);
                else drawSpark(pos, PIXEL * (0.22 + 0.30 * pseudoRandom(i, 100)) * (1 - 0.8 * age), pickColour(i));
            }
        }
    }

    private void drawCircle(PixelGrid sheet, Vec3 axisX, Vec3 axisY, double radius, double halfWidth, int edgeColour) {
        sheet.addArc(sheet.pos, axisX, axisY, 0, 2 * Math.PI, radius, progress -> halfWidth, new int[]{WHITE, WHITE, edgeColour}).draw(1);
    }

    private void drawPullIn() {
        Vec3 middle = plan.getMiddle();
        Vec3 forward = plan.getForward();
        double size = Math.max(plan.height, plan.width) * 0.5 + 0.35 + 0.1 * plan.height;
        double closed = smooth(progress(frame, SHRINK_START - 2, BEAM_END));
        double pixelSize = PIXEL * Math.max(1, Math.round(size / 1.1 * 2) / 2.0);
        PixelGrid thinRings = new PixelGrid(middle, pixelSize, 0);
        PixelGrid wideRings = new PixelGrid(middle, pixelSize, 0);
        for (int i = 0; i < 8; i++) {
            boolean isWide = i % 4 == 1;
            double bornAt = PULL_START + i * 4.5;
            double strength = progress(frame, bornAt, bornAt + 12)
                    * (1 - progress(frame, BEAM_END - 6 + i % 4 * 2, BEAM_END + 4 + i % 4 * 2));
            if (strength <= 0) continue;
            Vec3 normal = UP.add(forward.scale(0.65 + 0.35 * (pseudoRandom(i, 116) - 0.5)))
                    .add(plan.getSideways().scale(0.7 * (pseudoRandom(i, 118) - 0.5))).normalize();
            Vec3 axisX = normal.cross(forward).normalize();
            double radius = size * (0.95 + 1.15 * pseudoRandom(i, 111)) * (1 - 0.8 * closed);
            double span = (isWide ? 2.2 : 3.2 + 1.6 * pseudoRandom(i, 113)) * strength;
            double turn = -(frame - PULL_START) * (0.075 + 0.05 * pseudoRandom(i, 112)) * (1 + 0.8 * closed) + i * GOLDEN_ANGLE;
            double openWidth = 0.7;
            if (isWide) openWidth = 3.0;
            else if (i % 3 == 0) openWidth = 1.3;
            double halfWidth = openWidth * (1 - 0.35 * closed);
            Vec3 centre = middle.add(0, 0.25 * size * (1 - closed), 0).lerp(plan.getPulledPos(frame), closed)
                    .add(axisX.scale(0.25 * size * (pseudoRandom(i, 114) - 0.5) * (1 - closed)));
            int[] colours;
            if (isWide) {
                colours = new int[]{mix(0x30E4FF, teraColour, 0.15), mix(0x30E4FF, WHITE, 0.45), mix(BLUE, teraColour, 0.2)};
            } else {
                colours = new int[]{WHITE, WHITE, i % 2 == 0 ? CYAN : lightColour};
            }
            (isWide ? wideRings : thinRings).addArc(centre, axisX, axisX.cross(normal), turn, span, radius,
                    progress -> halfWidth * Math.min(1, 0.2 + 2.2 * Math.sin(Math.PI * progress)), colours);
        }
        wideRings.draw(0.85);
        thinRings.draw(1);
    }

    private void drawHoverSparks() {
        for (int i = 0; i < 34; i++) {
            if (pseudoRandom(i, 144) > progress(frame, HOVER_START, 856)) continue;
            double progress = (pseudoRandom(i, 141) + (frame - HOVER_START) / 75 * (0.6 + 0.6 * pseudoRandom(i, 142))) % 1;
            Vec3 pos = ball.add(rotate(getSpreadDirection(i, 34), 40 * progress)
                    .scale(0.42 + 1.5 * (1 - progress) * (0.4 + 0.6 * pseudoRandom(i, 143))));
            if (getDepth(pos) < 0.5) continue;
            if (i % 8 == 0) drawSparkle(pos, PIXEL * 0.4, 3, progress, WHITE);
            else drawSpark(pos, PIXEL * 0.35 * Math.min(1, 5 * Math.min(progress, 1 - progress)) * (0.7 + 0.5 * getSwell(frame)),
                    pickColour(i));
        }
    }

    private void drawBurst() {
        Vec3 pos = plan.getBall(CRYSTAL_BURSTS).pos();
        double age = frame - CRYSTAL_BURSTS;
        double burstDistance = pos.distanceTo(camera.pos());
        double flash = 1 - progress(age, 5, 20);
        if (flash > 0) {
            Vec3 inFront = pos.subtract(camera.direction().scale(0.4));
            double radius = Math.min(0.46 * (camera.getHalfHeight() * burstDistance), 0.22 + age * 0.10) * (0.35 + 0.65 * flash);
            double pixelSize = PIXEL * Math.max(0.5, Math.min(1.5, burstDistance / 4));
            new PixelGrid(inFront, pixelSize, 0).addDisc(radius * 1.7, mix(BLUE, teraColour, 0.3))
                    .addDisc(radius * 1.3, mix(CYAN, teraColour, 0.3)).drawGlow(0.55 * flash);
            new PixelGrid(inFront, pixelSize, 0).addDisc(radius, mix(CYAN, WHITE, 0.6)).addDisc(radius * 0.86, WHITE).draw(1);
        }

        double travelled = 1 - Math.exp(-age / 15);
        double fade = 1 - progress(age, 22, 48);
        if (fade > 0) {
            for (int i = 0; i < 64; i++) {
                Vec3 direction = getSpreadDirection((i * 25) % 64, 64);
                double speed = 1.8 + 4.6 * pseudoRandom(i, 121);
                double headDistance = speed * travelled;
                Vec3 end = pos.add(direction.scale(Math.max(0.3, headDistance)));
                Vec3 start = end.subtract(direction.scale(Math.min(speed * (0.10 + 0.60 * Math.exp(-age / 12)),
                        Math.max(0, headDistance - 0.3))));
                if (getDepth(end) < 0.8 || getDepth(start) < 0.4) continue;
                if (i % 5 == 0) drawStreak(start, end, 0.19, i, WHITE, lightColour, 0.7 * fade);
                else drawStreak(start, end, 0.05, i, i % 3 == 0 ? pickColour(i) : WHITE, WHITE, 0.95 * fade);
            }
        }

        for (int i = 0; i < 2; i++) {
            double progress = progress(age, 1 + 8 * i, 42 + 10 * i);
            if (progress <= 0 || progress >= 1) continue;
            Vec3 normal = plan.getForward().add(0, 0.25 - 0.5 * i, 0).normalize();
            Vec3 axisX = normal.cross(UP).normalize(), axisY = axisX.cross(normal);
            drawCircle(new PixelGrid(pos, axisX, axisY, PIXEL, smooth(progress(progress, 0.55, 1))), axisX, axisY,
                    0.3 + 2.9 * (1 - Math.pow(1 - progress, 2.2)), 1.2 - 0.5 * progress, i == 0 ? CYAN : lightColour);
        }

        double remaining = 1 - progress(age, 96, 172);
        for (int i = 0; i < 420; i++) {
            if (pseudoRandom(i, 122) > remaining) continue;
            Vec3 direction = getSpreadDirection((i * 89) % 420, 420);
            double speed = 0.8 + 4.2 * Math.sqrt(pseudoRandom(i, 123));
            double twinkle = Math.sin(frame * 0.13 * (0.6 + pseudoRandom(i, 125)) + i * 1.9);
            double fallen = (0.30 + 0.35 * pseudoRandom(i, 124)) * Math.max(0, age / 60 - 0.3);
            Vec3 sparkPos = pos.add(direction.x * speed * travelled, (direction.y * 0.62 + 0.28) * speed * travelled - fallen,
                    direction.z * speed * travelled);
            if (twinkle < -0.55 || sparkPos.y < plan.getLandingPos().y - 1 || getDepth(sparkPos) < 0.8) continue;
            double distance = sparkPos.distanceTo(camera.pos());
            if (i % 11 == 0 && distance > 4) drawSparkle(sparkPos, PIXEL * 0.8, 3, 0.5 + 0.45 * twinkle, i % 22 == 0 ? GOLD : WHITE);
            else drawSpark(sparkPos, PIXEL * (0.40 + 0.60 * pseudoRandom(i, 126)) * Math.min(1, distance / 4), pickColour(i));
        }
    }

    private void drawCurtains() {
        double strength;
        if (frame < HOVER_START) strength = 0;
        else strength = progress(frame, HOVER_START, 856) * (1 - progress(frame, 1040, 1150));
        if (strength <= 0) return;

        double seconds = frame / 60;
        int[] colours = {0x22D8E8, 0x2A58F0, VIOLET, 0x2AA0F0, 0xB050F0};
        for (int i = 0; i < CURTAINS.length; i++) {
            double[] curtain = CURTAINS[i];
            int columns = (int) (Math.toRadians(curtain[2]) * curtain[1] / 0.25);
            int bottomColour = mix(colours[i], teraColour, 0.3);
            int topColour = mix(colours[(i + 2) % 5], teraColour, 0.12);
            Vec3 lastFoot = null;
            for (int j = 0; j <= columns; j++) {
                double fold = 0.9 * Math.sin(j * 0.16 + seconds * 0.9 + i) + 0.4 * Math.sin(j * 0.39 - seconds * 1.3 + 2 * i);
                Vec3 foot = plan.feet.add(rotate(plan.getForward().scale(-1), curtain[0] + curtain[2] * (j / (double) columns - 0.5))
                        .scale(curtain[1] + Math.round(fold * 8) / 8.0));
                Vec3 previous = lastFoot;
                lastFoot = foot;
                if (previous == null) continue;
                double edgeFade = Math.min(1, Math.min(j, columns - j) / (0.22 * columns));
                double brightness = 0.55 + 0.45 * Math.sin(j * 0.23 + seconds * 1.6 + 3 * i);
                double height = curtain[4] * smooth(strength) * (0.55 + 0.45 * Math.sin(j * 0.11 + i * 2 - seconds * 0.5)) * edgeFade + 0.5;
                double bottom = curtain[3] + 0.35 * Math.sin(j * 0.27 + i + seconds);
                for (int row = 0; row < CURTAIN_STRENGTHS.length; row++) {
                    double y0 = bottom + Math.round(height * row / CURTAIN_STRENGTHS.length * 8) / 8.0;
                    double y1 = bottom + Math.round(height * (row + 1) / CURTAIN_STRENGTHS.length * 8) / 8.0;
                    if (y1 > y0) {
                        drawGlow(previous.add(0, y1, 0), previous.add(0, y0, 0), foot.add(0, y0, 0), foot.add(0, y1, 0),
                                dimColour(mix(bottomColour, topColour, row / (CURTAIN_STRENGTHS.length - 1.0)),
                                CURTAIN_STRENGTHS[row] * edgeFade * strength * brightness * 2.0));
                    }
                }
            }
        }
    }

    private final class PixelGrid {
        private record Dot(double centreDistance, double depth, int rgb) {}

        private static final int GRID_WIDTH = 8192;
        final Vec3 pos;
        private final Vec3 axisX, axisY;
        private final double pixelSize;
        private final double sheetDepth;
        private final double x0, y0;
        private final double gaps;
        private final Int2ObjectOpenHashMap<Dot> pixels = new Int2ObjectOpenHashMap<>();
        private boolean widthInBlocks;
        DoubleUnaryOperator gapsAlong = u -> 0;

        PixelGrid(Vec3 pos, double pixelSize, double gaps) { this(pos, null, null, pixelSize, gaps); }

        PixelGrid(Vec3 pos, Vec3 axisX, Vec3 axisY, double pixelSize, double gaps) {
            Vec3 toSheet = pos.subtract(camera.pos());
            this.pos = pos;
            this.axisX = axisX;
            this.axisY = axisY;
            this.pixelSize = pixelSize;
            this.gaps = gaps;
            sheetDepth = Math.max(0.05, toSheet.dot(camera.direction()));
            x0 = toSheet.dot(right);
            y0 = toSheet.dot(up);
        }

        PixelGrid inBlocks() {
            widthInBlocks = true;
            return this;
        }

        private int getKey(int x, int y) { return (y + GRID_WIDTH / 2) * GRID_WIDTH + x + GRID_WIDTH / 2; }

        private void putPixel(int x, int y, double centreDistance, double z, int rgb, double gaps) {
            if (Math.abs(x) >= GRID_WIDTH / 2 || Math.abs(y) >= GRID_WIDTH / 2
                    || gaps > 0 && pseudoRandom(x * 31 + y * 57 + 9000, 61) < gaps) {
                return;
            }
            Dot previous = pixels.get(getKey(x, y));
            if (previous == null || centreDistance < previous.centreDistance) pixels.put(getKey(x, y), new Dot(centreDistance, z, rgb));
        }

        PixelGrid addLine(Vec3 start, Vec3 end, DoubleUnaryOperator halfWidthAt) {
            Vec3 line = end.subtract(start);
            return addStroke(progress -> start.add(line.scale(progress)), halfWidthAt, line.length(), strokeColours);
        }

        PixelGrid addArc(Vec3 centre, Vec3 axisX, Vec3 axisY, double startAngle, double span, double radius, DoubleUnaryOperator halfWidthAt,
                int[] colours) {
            return addStroke(progress -> pointOnCircle(centre, axisX, axisY, startAngle + span * progress, radius), halfWidthAt,
                    Math.abs(span) * radius, colours);
        }

        PixelGrid addStroke(DoubleFunction<Vec3> line, DoubleUnaryOperator halfWidthAt, double length, int[] colours) {
            int steps = (int) Math.max(1, Math.min(600, Math.ceil(length / pixelSize * 1.6)));
            double moved = 0;
            double lastX = Double.NaN, lastY = 0;
            for (int i = 0; i <= steps; i++) {
                double progress = i / (double) steps;
                double halfWidth = halfWidthAt.applyAsDouble(progress);
                double x, y, z = 0;
                Vec3 point = line.apply(progress);
                if (axisX != null) {
                    Vec3 offset = point.subtract(pos);
                    x = offset.dot(axisX) / pixelSize;
                    y = offset.dot(axisY) / pixelSize;
                } else {
                    Vec3 offset = point.subtract(camera.pos());
                    z = offset.dot(camera.direction());
                    if (z < 0.1) continue;
                    x = (offset.dot(right) * sheetDepth / z - x0) / pixelSize;
                    y = (offset.dot(up) * sheetDepth / z - y0) / pixelSize;
                    if (widthInBlocks) halfWidth *= 0.5 * sheetDepth / z / pixelSize;
                }
                if (halfWidth < 0.25) continue;
                boolean isFirst = Double.isNaN(lastX);
                if (!isFirst) moved += Math.hypot(x - lastX, y - lastY);
                lastX = x;
                lastY = y;
                if (!isFirst && i < steps && moved < halfWidth * 0.4) continue;
                moved = 0;
                double gapChance = Math.max(gaps, gapsAlong.applyAsDouble(progress));
                if (halfWidth < 0.75) {
                    putPixel((int) Math.floor(x), (int) Math.floor(y), 0.5, z, colours[1], gapChance);
                    continue;
                }
                halfWidth = Math.min(halfWidth, 400);
                for (int pixelY = (int) Math.floor(y - halfWidth); pixelY <= y + halfWidth; pixelY++) {
                    for (int pixelX = (int) Math.floor(x - halfWidth); pixelX <= x + halfWidth; pixelX++) {
                        double dx = pixelX + 0.5 - x, dy = pixelY + 0.5 - y;
                        double centreDistance = Math.sqrt(dx * dx + dy * dy) / halfWidth;
                        if (centreDistance <= 1) {
                            int rgb;
                            if (centreDistance < 0.5) rgb = colours[0];
                            else if (dy - dx > 0) rgb = colours[1];
                            else rgb = colours[2];
                            putPixel(pixelX, pixelY, centreDistance, z, rgb, gapChance);
                        }
                    }
                }
            }
            return this;
        }

        PixelGrid addDisc(double radius, int rgb) {
            double z = getDepth(pos);
            if (z < 0.1) return this;
            double pixelRadius = Math.min(400, radius * sheetDepth / z / pixelSize);
            double x = (x0 * sheetDepth / z - x0) / pixelSize;
            double y = (y0 * sheetDepth / z - y0) / pixelSize;
            for (int pixelY = (int) Math.floor(y - pixelRadius); pixelY <= y + pixelRadius; pixelY++) {
                for (int pixelX = (int) Math.floor(x - pixelRadius); pixelX <= x + pixelRadius; pixelX++) {
                    double dx = pixelX + 0.5 - x, dy = pixelY + 0.5 - y;
                    if (dx * dx + dy * dy <= pixelRadius * pixelRadius) pixels.put(getKey(pixelX, pixelY), new Dot(0, z, rgb));
                }
            }
            return this;
        }

        void draw(double opacity) { drawRows(false, (int) Math.round(opacity * 255) << 24, 1); }

        void drawGlow(double strength) {
            double rounded = roundStrength(strength);
            if (rounded > 0) drawRows(true, OPAQUE, rounded);
        }

        private void drawRows(boolean isGlow, int alpha, double strength) {
            int[] keys = pixels.keySet().toIntArray();
            Arrays.sort(keys);
            List<double[]> lastRow = List.of(), row = new ArrayList<>();
            int rowY = Integer.MIN_VALUE;
            double[] run = null;
            double maxDepthGap = axisX == null ? 3 * pixelSize : 1;
            for (int key : keys) {
                int x = key % GRID_WIDTH - GRID_WIDTH / 2, y = key / GRID_WIDTH - GRID_WIDTH / 2;
                Dot pixel = pixels.get(key);
                if (y != rowY) {
                    mergeRows(lastRow, row, isGlow, alpha, strength, maxDepthGap);
                    lastRow = row;
                    row = new ArrayList<>();
                    run = null;
                    rowY = y;
                }
                if (run != null && run[1] == x && run[6] == pixel.rgb && Math.abs(run[5] - pixel.depth) < maxDepthGap) {
                    run[1] = x + 1;
                    run[5] = pixel.depth;
                } else {
                    row.add(run = new double[]{x, x + 1, y, y + 1, pixel.depth, pixel.depth, pixel.rgb});
                }
            }
            mergeRows(lastRow, row, isGlow, alpha, strength, maxDepthGap);
            mergeRows(row, List.of(), isGlow, alpha, strength, maxDepthGap);
        }

        private void mergeRows(List<double[]> lastRow, List<double[]> row, boolean isGlow, int alpha, double strength, double maxDepthGap) {
            int i = 0;
            for (double[] lower : lastRow) {
                while (i < row.size() && row.get(i)[0] < lower[0]) i++;
                double[] upper = i < row.size() ? row.get(i) : null;
                boolean continues = upper != null && upper[0] == lower[0] && upper[1] == lower[1] && upper[2] == lower[3]
                        && upper[6] == lower[6] && Math.abs(upper[4] - lower[4]) < maxDepthGap
                        && Math.abs(upper[5] - lower[5]) < maxDepthGap;
                if (continues) upper[2] = lower[2];
                else quads.addQuad(DOT_TEXTURE, isGlow, getCorner(lower[0], lower[3], lower[4]), getCorner(lower[0], lower[2], lower[4]),
                        getCorner(lower[1], lower[2], lower[5]), getCorner(lower[1], lower[3], lower[5]), 0, 0, 1, 1,
                        alpha | mix(0, (int) lower[6], strength));
            }
        }

        private Vec3 getCorner(double x, double y, double z) {
            if (axisX != null) return pos.add(axisX.scale(x * pixelSize)).add(axisY.scale(y * pixelSize));
            return camera.pos().add(camera.direction().scale(z)).add(right.scale((x0 + x * pixelSize) * z / sheetDepth))
                    .add(up.scale((y0 + y * pixelSize) * z / sheetDepth));
        }
    }

    private void drawCube(Vec3 pos, double pixelSize, int i, double spin, int rgb) {
        if (pixelSize < 0.0005) return;

        int[] size = new int[][]{{4, 4, 4}, {3, 6, 3}, {5, 2, 4}, {3, 3, 3}, {2, 5, 2}, {4, 3, 5}}[i % 6];
        double yaw = Math.toRadians(i * 67.5 + spin);
        double pitch = Math.toRadians(i * 45 + 22.5 + spin * 0.6);
        Vec3 axisX = new Vec3(Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 axisY = new Vec3(0, Math.cos(pitch), 0).add(new Vec3(Math.sin(yaw), 0, Math.cos(yaw)).scale(Math.sin(pitch)));
        Vec3[] axes = {axisX, axisY, axisX.cross(axisY)};
        for (int face = 0; face < 6; face++) {
            int widthAxis = (face / 2 + 1) % 3;
            int heightAxis = (face / 2 + 2) % 3;
            Vec3 normal = axes[face / 2].scale(face % 2 == 0 ? 1 : -1);
            Vec3 faceCentre = pos.add(normal.scale(size[face / 2] * pixelSize / 2));
            if (normal.dot(camera.pos().subtract(faceCentre)) <= 0) continue;
            float u0 = ((i * 5 + face * 3) % 11) / 16f, v0 = ((i * 3 + face * 7) % 11) / 16f;
            double shade = normal.y * normal.y * (normal.y > 0 ? 1 : 0.7) + normal.x * normal.x * 0.8 + normal.z * normal.z * 0.9;
            drawPlate(SHARD_TEXTURE, faceCentre, axes[widthAxis].scale(size[widthAxis] * pixelSize / 2),
                    axes[heightAxis].scale(size[heightAxis] * pixelSize / 2), u0, v0, u0 + size[widthAxis] / 16f,
                    v0 + size[heightAxis] / 16f, mix(0, rgb, shade));
        }
    }

    private void drawBar(Vec3 start, Vec3 end, double startWidth, double endWidth, int rgb, double strength) {
        Vec3 line = end.subtract(start);
        if (line.lengthSqr() < 1e-8) return;
        Vec3 direction = line.normalize();
        Vec3 axisX = (Math.abs(direction.y) > 0.95 ? new Vec3(1, 0, 0) : UP).cross(direction).normalize();
        Vec3 axisY = direction.cross(axisX);
        Vec3[] corners = {axisX.add(axisY), axisY.subtract(axisX), axisX.add(axisY).scale(-1), axisX.subtract(axisY)};
        for (int i = 0; i < 4; i++) {
            Vec3 corner = corners[i].scale(0.5);
            Vec3 nextCorner = corners[(i + 1) % 4].scale(0.5);
            Vec3 side = corner.add(nextCorner);
            if (side.dot(camera.pos().subtract(start.add(side.scale(startWidth / 2)))) > 0) {
                drawGlow(start.add(corner.scale(startWidth)), end.add(corner.scale(endWidth)), end.add(nextCorner.scale(endWidth)),
                        start.add(nextCorner.scale(startWidth)), dimColour(rgb, strength));
            }
        }
    }

    private void drawStreak(Vec3 start, Vec3 end, double width, int seed, int middle, int edge, double strength) {
        Vec3 line = end.subtract(start);
        Vec3 side = line.cross(start.add(end).scale(0.5).subtract(camera.pos()));
        double length = line.length();
        if (length < 0.05 || side.lengthSqr() < 1e-10) return;

        int rows = Math.max(1, 2 * (int) Math.round((width / PIXEL - 1) / 2) + 1);
        double rowHeight = width / rows;
        double pixelSize = Math.min(2 * PIXEL, length / 8);
        Vec3 direction = line.scale(1 / length);
        side = side.normalize();
        for (int j = 0; j < rows; j++) {
            double edgeDistance = 0;
            if (rows != 1) edgeDistance = Math.abs(2.0 * j / (rows - 1) - 1);
            double back = Math.round(length * (0.30 * edgeDistance * edgeDistance + 0.12 * pseudoRandom(seed * 13 + j, 151)) / pixelSize)
                    * pixelSize;
            double front = Math.round(length * (1 - 0.22 * edgeDistance * edgeDistance - 0.08 * pseudoRandom(seed * 13 + j, 152))
                    / pixelSize) * pixelSize;
            front = Math.max(back + 2 * pixelSize, front);
            double fadeLength = Math.max(1, Math.round((front - back) * 0.22 / pixelSize)) * pixelSize;
            double rowStrength = strength * (1 - 0.5 * edgeDistance);
            int rgb = edgeDistance < 0.4 ? middle : edge;
            Vec3 bottom = start.add(side.scale((j - rows / 2.0) * rowHeight));
            Vec3 rowUp = side.scale(rowHeight);
            drawStreakPiece(bottom, rowUp, direction, back, back + fadeLength * 0.5, rgb, rowStrength * 0.35);
            drawStreakPiece(bottom, rowUp, direction, back + fadeLength * 0.5, back + fadeLength, rgb, rowStrength * 0.65);
            drawStreakPiece(bottom, rowUp, direction, back + fadeLength, front - fadeLength * 0.5, rgb, rowStrength);
            drawStreakPiece(bottom, rowUp, direction, front - fadeLength * 0.5, front, rgb, rowStrength * 0.55);
        }
    }

    private void drawStreakPiece(Vec3 bottom, Vec3 rowUp, Vec3 direction, double start, double end, int rgb, double strength) {
        Vec3 startPos = bottom.add(direction.scale(start));
        Vec3 endPos = bottom.add(direction.scale(end));
        if (end > start) drawGlow(startPos.add(rowUp), startPos, endPos, endPos.add(rowUp), dimColour(rgb, strength));
    }

    private void drawGlow(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
        if (argb != 0) quads.addQuad(DOT_TEXTURE, true, a, b, c, d, 0, 0, 1, 1, argb);
    }

    private void drawSparkle(Vec3 pos, double pixelSize, int maxFrame, double life, int rgb) {
        if (life <= 0 || life >= 1) return;
        Vec3 halfRight = right.scale(4 * pixelSize);
        Vec3 halfUp = up.scale(4 * pixelSize);
        int textureFrame = SPARKLE_FRAMES[Math.min(maxFrame, (int) (Math.sin(Math.PI * life) * (maxFrame + 1)))];
        drawPlate(SPARKLE_TEXTURE + textureFrame, pos.subtract(halfRight.scale(0.125)).add(halfUp.scale(0.125)), halfRight, halfUp, 0, 0,
                1, 1, rgb);
    }

    private void drawSpark(Vec3 pos, double size, int rgb) {
        if (size >= PIXEL * 0.1) drawPlate(DOT_TEXTURE, pos, right.scale(size / 2), up.scale(size / 2), 0, 0, 1, 1, rgb);
    }

    private void drawPlate(String texture, Vec3 pos, Vec3 halfRight, Vec3 halfUp, float u0, float v0, float u1, float v1, int rgb) {
        quads.addQuad(texture, false, pos.subtract(halfRight).add(halfUp), pos.subtract(halfRight).subtract(halfUp),
                pos.add(halfRight).subtract(halfUp), pos.add(halfRight).add(halfUp), u0, v0, u1, v1, OPAQUE | rgb);
    }

    private int pickColour(int i) {
        if (i % 7 == 3) return teraColour;
        if (i % 7 == 5) return lightColour;
        return SPARK_COLOURS[i % 6];
    }

    private static int dimColour(int rgb, double strength) {
        double rounded = roundStrength(strength);
        if (rounded <= 0) return 0;
        return OPAQUE | mix(0, rgb, rounded);
    }

    private static double roundStrength(double value) {
        return Math.round(Math.max(0, Math.min(1, value)) * 20) / 20.0;
    }

    static int mix(int a, int b, double amount) {
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            mixed |= (int) Math.round((a >> shift & 255) + ((b >> shift & 255) - (a >> shift & 255)) * amount) << shift;
        }
        return mixed;
    }
}
