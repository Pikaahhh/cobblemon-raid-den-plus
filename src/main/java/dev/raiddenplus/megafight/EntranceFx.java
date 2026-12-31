package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.EntranceScene.hash;

final class EntranceFx {
    private static final ResourceLocation CRACK_TEXTURE = ResourceLocation.parse("cobblemon:textures/particle/megaevo_lightning.png");
    private static final ResourceLocation BEAM_TEXTURE = ResourceLocation.parse("cobblemon:textures/particle/generic/lightbeam.png");
    private static final double TEXTURE_WIDTH = 6;
    private static final double TEXTURE_HEIGHT = 128;
    private static final double BEAM_LENGTH = 64;
    private static final double ZIGZAG_DEGREES = 7;
    private static final int[] SHAFT_COUNTS = {2, 4, 7};
    private static final int[] SHAFT_COLOURS = {0xFFFFFF, 0xFFB0FF, 0xE878FF};

    // How the shell cracks open when a Rogue Mega appears. The crack stage that starts it, then each corner in degrees across and up
    private static final double[][][] SPLIT_PATHS = {{{0}, {6, 20}, {-12, 36}, {-30, 44}, {-52, 66}}, {{0}, {-12, 36}, {-26, 18}, {-34, -4}},
            {{1}, {6, 20}, {28, 30}, {44, 48}, {66, 58}}, {{1}, {6, 20}, {16, 4}, {12, -14}}, {{1}, {28, 30}, {50, 20}},
            {{2}, {6, 20}, {4, 46}, {14, 72}}, {{2}, {-26, 18}, {-50, 22}, {-76, 10}}, {{2}, {16, 4}, {40, 2}, {70, 14}},
            {{2}, {44, 48}, {22, 60}}};

    private record Split(double[][] points, double[][] sides, double[] distances, int stage) {}

    private static final List<Split> ALL_SPLITS = IntStream.range(0, SPLIT_PATHS.length).mapToObj(EntranceFx::createSplit).toList();

    private final ScenePen.Batch splitBatch = new ScenePen.Batch();
    private final ScenePen.Batch shaftBatch = new ScenePen.Batch();
    private double[] eye;
    private double[] centre;
    private double[] right;
    private double[] towardsCamera;
    private double radius;

    private static Split createSplit(int i) {
        double[][] corners = SPLIT_PATHS[i];
        List<double[]> path = new ArrayList<>();
        for (int k = 1; k + 1 < corners.length; k++) {
            double[] corner = corners[k];
            double dx = corners[k + 1][0] - corner[0], dy = corners[k + 1][1] - corner[1];
            double length = Math.hypot(dx, dy);
            int steps = Math.max(1, (int) Math.round(length / ZIGZAG_DEGREES));
            path.add(corner);
            for (int step = 1; step < steps; step++) {
                long seed = i * 100L + k * 10L + step;
                double sideways = (step % 2 == 0 ? 1 : -1) * (1.2 + 3 * hash(seed, 31));
                double t = (step + 0.5 * (hash(seed, 32) - 0.5)) / steps;
                path.add(new double[]{corner[0] + dx * t - dy / length * sideways, corner[1] + dy * t + dx / length * sideways});
            }
        }

        path.add(corners[corners.length - 1]);
        int count = path.size();
        double[][] points = new double[count][];
        double[][] sides = new double[count][];
        double[] distances = new double[count];
        for (int k = 0; k < count; k++) {
            double longitude = Math.toRadians(path.get(k)[0]);
            double latitude = Math.toRadians(path.get(k)[1]);
            points[k] = new double[]{Math.sin(longitude) * Math.cos(latitude), Math.sin(latitude),
                    Math.cos(longitude) * Math.cos(latitude)};
            if (k > 0) distances[k] = distances[k - 1] + lengthOf(sub(points[k], points[k - 1]));
        }

        for (int k = 0; k < count; k++) {
            sides[k] = ScenePen.normalise(cross(points[k], sub(points[Math.min(count - 1, k + 1)], points[Math.max(0, k - 1)])));
        }
        return new Split(points, sides, distances, (int) corners[0][0]);
    }

    void draw(double frame, EntranceScene.Cast cast, double[] eye) {
        if (frame < EntranceScene.CRACK_1 || frame >= EntranceScene.BREAK) return;
        splitBatch.count = shaftBatch.count = 0;
        this.eye = eye;
        centre = new double[]{cast.x(), cast.y() + EntranceScene.SHELL_CENTRE_HEIGHT, cast.z()};
        radius = EntranceScene.shellRadius(frame - 1.5, cast);
        double angle = Math.toRadians(EntranceScene.SHELL_ANGLE);
        double sin = Math.sin(angle), cos = Math.cos(angle);
        towardsCamera = new double[]{cast.facingX() * cos + cast.facingZ() * sin, 0, cast.facingZ() * cos - cast.facingX() * sin};
        right = new double[]{towardsCamera[2], 0, -towardsCamera[0]};
        if (EntranceLayers.isEnabled(EntranceLayers.SPLITS)) drawSplits(frame);
        if (EntranceLayers.isEnabled(EntranceLayers.SHAFTS)) drawShafts(frame);
        splitBatch.draw("mega_entrance_light", CRACK_TEXTURE, RaidRender.Blend.LIGHTNING, 1);
        shaftBatch.draw("mega_entrance_light", BEAM_TEXTURE, RaidRender.Blend.LIGHTNING, 1);
    }

    private static double roundUpToQuarter(double amount) {
        return Math.ceil(clamp01(amount) * 4 - 1e-6) / 4;
    }

    private static double remainingLight(double frame) {
        return 1 - EntranceScene.ease(frame, EntranceScene.BURST + 2, EntranceScene.BURST + 6);
    }

    private double[] toWorldDirection(double[] direction) {
        return new double[]{right[0] * direction[0] + towardsCamera[0] * direction[2], direction[1],
                right[2] * direction[0] + towardsCamera[2] * direction[2]};
    }

    private double[] shellPoint(double[] direction) {
        double[] offset = toWorldDirection(direction);
        return new double[]{centre[0] + offset[0] * radius - eye[0], centre[1] + offset[1] * radius - eye[1],
                centre[2] + offset[2] * radius - eye[2]};
    }

    private void drawSplits(double frame) {
        int stage = EntranceScene.crackStage(frame);
        double sinceCrack = EntranceScene.framesSinceCrack(frame);
        double light = roundUpToQuarter(remainingLight(frame));
        long flickerSeed = (long) (frame / 2.5);
        for (int i = 0; i < ALL_SPLITS.size(); i++) {
            Split split = ALL_SPLITS.get(i);
            if (split.stage > stage || light <= 0) continue;
            double openFraction = 1;
            if (split.stage >= stage) openFraction = Math.min(1, (sinceCrack + 1) / 5);
            double pulse = 1 + 0.8 * Math.exp(-sinceCrack / 3.5);
            double halfWidth = (0.055 + 0.022 * (stage - split.stage)) * pulse * (0.85 + 0.3 * hash(flickerSeed, 40 + i));
            double brightness;
            if (sinceCrack < 4) brightness = 1;
            else brightness = 0.75 + 0.25 * Math.round(hash(flickerSeed, 60 + i));
            drawStrip(split, openFraction, halfWidth * 2.6, argb(0xD040FF, 0.5 * brightness * light), flickerSeed * 13 + i * 37);
            drawStrip(split, openFraction, halfWidth, argb(0xFFE8FF, brightness * light), flickerSeed * 29 + i * 37);
        }
    }

    private void drawStrip(Split split, double openFraction, double halfWidth, int colour, long textureOffset) {
        double fullLength = split.distances[split.distances.length - 1];
        double openLength = fullLength * openFraction;
        double texelSize = 2 * halfWidth / TEXTURE_WIDTH;
        double startV = textureOffset % (long) TEXTURE_HEIGHT / TEXTURE_HEIGHT;
        double previousV = 0;
        double[][] previousEdges = null;
        for (int k = 0; k < split.points.length; k++) {
            double[] point = split.points[k];
            double distance = split.distances[k];
            boolean isTip = distance >= openLength;
            if (isTip && k > 0) {
                double[] previousPoint = split.points[k - 1];
                double reached = (openLength - split.distances[k - 1]) / Math.max(1e-6, distance - split.distances[k - 1]);
                point = ScenePen.normalise(add(previousPoint, mul(sub(point, previousPoint), reached)));

                distance = openLength;
            }
            double edgeWidth = halfWidth * (k == 0 ? 0.8 : Math.max(0.12, 1 - 0.85 * distance / fullLength));
            double v = startV + distance / texelSize / TEXTURE_HEIGHT;
            double[][] edges = {stripEdge(point, split.sides[k], -edgeWidth), stripEdge(point, split.sides[k], edgeWidth)};
            if (previousEdges != null && isVisible(point)) {
                double fromV = previousV - Math.floor(previousV);
                double toV = fromV + v - previousV;
                // The piece would go past the end of the texture so move the whole thing back
                if (toV > 1) {
                    fromV -= toV - 1;
                    toV = 1;
                }
                addCorner(splitBatch, previousEdges[0], 0, fromV, colour);
                addCorner(splitBatch, previousEdges[1], 1, fromV, colour);
                addCorner(splitBatch, edges[1], 1, toV, colour);
                addCorner(splitBatch, edges[0], 0, toV, colour);
            }
            if (isTip) return;
            previousEdges = edges;
            previousV = v;
        }
    }

    private double[] stripEdge(double[] point, double[] side, double width) {
        return shellPoint(ScenePen.normalise(add(point, mul(side, width))));
    }

    private static void addCorner(ScenePen.Batch batch, double[] point, double u, double v, int colour) {
        batch.addCorner(point[0], point[1], point[2], u, v, colour);
    }

    private boolean isVisible(double[] point) {
        double[] direction = toWorldDirection(point);
        return direction[1] * radius > 0.1 - EntranceScene.SHELL_CENTRE_HEIGHT && dot(direction, shellPoint(point)) < 0;
    }

    private void drawShafts(double frame) {
        int stage = EntranceScene.crackStage(frame);
        double sinceCrack = EntranceScene.framesSinceCrack(frame);
        double light = remainingLight(frame);
        List<Split> openSplits = ALL_SPLITS.stream().filter(split -> split.stage <= stage).toList();
        for (int i = 0, drawn = 0; i < 40 && drawn < SHAFT_COUNTS[stage]; i++) {
            long seed = stage * 100L + i;
            Split split = openSplits.get(i % openSplits.size());
            double[] point = split.points[1 + (int) (hash(seed, 72) * (split.points.length - 2))];
            if (point[1] < 0.1) continue;
            double[] direction = toWorldDirection(ScenePen.normalise(new double[]{point[0] + 0.5 * (hash(seed, 73) - 0.5),
                    point[1] + 0.35 * hash(seed, 74), point[2]}));
            if (direction[0] * towardsCamera[0] + direction[2] * towardsCamera[2] > 0.8) continue;
            drawn++;
            double lifetime = 40;
            if (stage != 2) lifetime = 13 + 9 * hash(seed, 71);
            double age = sinceCrack - 5 * hash(seed, 70) * (stage == 2 ? 2 : 1);
            double alpha = roundUpToQuarter((1 - EntranceScene.ease(age, lifetime * 0.4, lifetime)) * light) * 0.65;
            if (age < 0 || age > lifetime || alpha <= 0) continue;
            double[] base = shellPoint(point);
            double[] side = cross(direction, base);
            double halfWidth = radius * (0.03 + 0.03 * hash(seed, 76));
            double length = 2 * halfWidth * BEAM_LENGTH / TEXTURE_WIDTH * (0.3 + 0.7 * EntranceScene.ease(age, 0, 5));
            double[] baseOffset = mul(side, halfWidth / Math.max(0.2 * lengthOf(base), lengthOf(side)));
            double[] tip = add(base, mul(direction, length));
            double[] tipOffset = mul(baseOffset, 1.5);
            int colour = argb(SHAFT_COLOURS[i % 3], alpha);
            addCorner(shaftBatch, sub(tip, tipOffset), 0, 0, colour);
            addCorner(shaftBatch, sub(base, baseOffset), 0, BEAM_LENGTH / TEXTURE_HEIGHT, colour);
            addCorner(shaftBatch, add(base, baseOffset), 1, BEAM_LENGTH / TEXTURE_HEIGHT, colour);
            addCorner(shaftBatch, add(tip, tipOffset), 1, 0, colour);
        }
    }
}
