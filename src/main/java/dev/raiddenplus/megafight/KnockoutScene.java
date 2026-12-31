package dev.raiddenplus.megafight;

import java.util.function.BinaryOperator;
import java.util.function.DoubleFunction;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.EntranceScene.hash;

final class KnockoutScene extends EnergyPen {
    static final double FIRST_BURST_TIME = 0.8;
    static final double SECOND_BURST_TIME = 2.3;
    private static final int[] ENERGY_COLOURS = {0xFFE2FA, 0xFF9AE8, 0xF25CD8, 0xB44CE8, 0x6C2CA8};
    private static final double GATHER_DISTANCE = 11;
    private static final double RING_RADIUS = 11.5;
    private static final double BURST_DISTANCE = 5.5;

    record Boss(double x, double y, double z, double height, double halfWidth, int seed) {}

    private Boss boss;

    void draw(int stage, double time, double leak, double clock, Boss newBoss, double[] eye) {
        begin(eye);
        boss = newBoss;
        setOrigin(boss.x, boss.y, boss.z, boss.height / 2, PIXEL);
        switch (stage) {
            case MegaKnockouts.FIRST -> drawGathering(time, 44, 1.45, 1.0);
            case MegaKnockouts.SECOND -> {
                drawGathering(time, 16, 0.25, 0.55);
                drawBurst(time - FIRST_BURST_TIME, 18, 0);
            }
            case MegaKnockouts.THIRD -> {
                drawGathering(time, 22, 0.25, 0.55);
                drawGathering(time - 1.1, 34, 0.6, 0.6);
                drawBurst(time - FIRST_BURST_TIME, 18, 0);
                drawBurst(time - SECOND_BURST_TIME, 26, 1);
                for (int i = 0; i < 6; i++) drawSpiral(time - FIRST_BURST_TIME - 0.16 * i, i);
            }
            case MegaKnockouts.LAST -> drawGathering(time, 44, 0.6, 0.6);
            default -> {}
        }
        if (leak > 0) drawLeak(leak, clock);
        sortSquares();
    }

    private void drawGathering(double time, int count, double startSpread, double duration) {
        if (time < 0 || time > startSpread + duration) return;

        for (int i = 0; i < count; i++) {
            long id = boss.seed * 977L + count * 31L + i;
            double progress = (time - startSpread * hash(id, 1)) / duration;
            if (progress <= 0 || progress >= 1) continue;
            double startAngle = 2 * Math.PI * (i + 0.7 * hash(id, 2)) / count;
            double turns = 1.1 + 0.6 * hash(id, 3);
            double startDistance = GATHER_DISTANCE * (0.65 + 0.35 * hash(id, 4));
            double endDistance = boss.halfWidth * 0.3;
            double startHeight = 0.25 + 3.2 * hash(id, 5);
            DoubleFunction<double[]> path = pathProgress -> pointOnCircle(startAngle + turns * pathProgress * pathProgress,
                    endDistance + (startDistance - endDistance) * (1 - pathProgress),
                    startHeight + (boss.height * 0.5 - startHeight) * pathProgress);
            double tail = Math.max(0, Math.pow(Math.max(0, progress - 0.2) * 1.2, 1.9) - 0.05);
            drawEnergyRibbon(path, startDistance * 1.15, 3 + (int) (3 * hash(id, 6)), Math.min(1, tail),
                    Math.min(1, Math.pow(progress * 1.25, 1.7)), i % ENERGY_COLOURS.length, Math.min(1, progress * 5), id, Y);
        }

        for (int i = 0; i < count * 4; i++) {
            long id = boss.seed * 977L + 5000 + i;
            double progress = (time - startSpread * hash(id, 1)) / (duration * 0.9);
            double pull = progress * progress;
            double startHeight = 0.1 + 2.6 * hash(id, 4);
            if (progress > 0 && progress < 1) {
                drawSpark(pointOnCircle(2 * Math.PI * hash(id, 2) + progress * 0.7, (1 - pull) * GATHER_DISTANCE * (0.3 + 0.7 * hash(id, 3)),
                        startHeight + (boss.height * 0.5 - startHeight) * pull), 1 + (int) (2 * hash(id, 5)), i, Math.min(1, progress * 4));
            }
        }
    }

    private void drawBurst(double time, int count, int burstIndex) {
        if (time < 0) return;

        double ringProgress = time / (1.15 + 0.15 * burstIndex);
        drawGroundRing(ringProgress, 7 + 3 * burstIndex);
        drawGroundRing(ringProgress - 0.16, 3);
        for (int i = 0; i < count; i++) {
            long id = boss.seed * 991L + 100L * burstIndex + i;
            double progress = (time - 0.12 * hash(id, 1)) / 0.75;
            if (progress <= 0 || progress >= 1) continue;
            double startAngle = 2 * Math.PI * (i + 0.6 * hash(id, 2)) / count;
            double turns = (0.5 + 0.5 * hash(id, 3)) * (burstIndex == 0 ? 1 : -1);
            double endDistance = boss.halfWidth + BURST_DISTANCE * (0.6 + 0.4 * hash(id, 4));
            double arcHeight = 0.8 + 2 * hash(id, 5);
            DoubleFunction<double[]> path = pathProgress -> pointOnCircle(startAngle + turns * pathProgress,
                    boss.halfWidth * 0.5 + (endDistance - boss.halfWidth * 0.5) * pathProgress,
                    Math.max(0.1, boss.height * 0.5 * (1 - pathProgress * pathProgress)
                    + arcHeight * Math.sin(Math.PI * pathProgress * 0.9)));
            double head = 1 - Math.pow(1 - progress, 2.4);
            double tail = Math.pow(progress, 1.5);
            drawEnergyRibbon(path, endDistance * 1.2, 3 + (int) (3 * hash(id, 6)), tail * 0.98, Math.max(tail, head), i % 4,
                    1.3 - progress, id, Y);
        }

        for (int i = 0; i < count * 5; i++) {
            long id = boss.seed * 991L + 7000 + 1000L * burstIndex + i;
            double progress = time / (0.6 + 0.8 * hash(id, 1));
            if (progress >= 1) continue;
            double distance = (1 - Math.pow(1 - progress, 2.2)) * (BURST_DISTANCE + 1) * (0.4 + 0.6 * hash(id, 3)) + boss.halfWidth * 0.6;
            double y = boss.height * (0.2 + 0.6 * hash(id, 4)) + 2.4 * hash(id, 5) * progress - 2.2 * progress * progress;
            drawSpark(pointOnCircle(2 * Math.PI * hash(id, 2), distance, Math.max(0.08, y)), 1 + (int) (2.4 * hash(id, 6)), i,
                    1.25 - progress);
        }
    }

    private void drawSpiral(double time, int spiralIndex) {
        if (time < 0) return;
        double duration = 1.25;
        double progress = time % duration / duration;
        long id = boss.seed * 13L + spiralIndex * 101L + (long) (time / duration);
        double startAngle = spiralIndex * Math.PI / 3 + hash(id, 1);
        double turnDirection = spiralIndex % 2 == 0 ? 1 : -1;
        double radius = boss.halfWidth * (1.15 + 0.35 * hash(id, 2)) + 0.3;
        drawEnergyRibbon(pathProgress -> pointOnCircle(startAngle + turnDirection * 3.6 * pathProgress, radius * (1 - 0.35 * pathProgress),
                0.1 + boss.height * 1.25 * pathProgress), 3.6 * radius + boss.height, 4, Math.max(0, progress * 1.45 - 0.45),
                Math.min(1, progress * 1.45), spiralIndex % 3 + 1, 1.1, id, Y);
    }

    private void drawLeak(double strength, double clock) {
        int wispCount = (int) Math.round(strength <= 1 ? 14 * strength : 14 + 20 * (strength - 1));
        int sparkCount = (int) Math.round(strength <= 1 ? 16 * strength : 16 + 24 * (strength - 1));
        for (int i = 0; i < wispCount; i++) {
            double cycle = clock / (1 + 0.5 * hash(i, 21)) + hash(i, 22);
            double progress = cycle % 1;
            long id = i * 7919L + (long) cycle;
            double angle = 2 * Math.PI * hash(id, 1);
            double y = boss.height * (0.1 + 0.7 * hash(id, 2));
            double radius = boss.halfWidth * (0.7 + 0.35 * hash(id, 3));
            double height = 0.6 + 0.4 * hash(id, 4) + (0.12 + 0.06 * strength) * boss.height;
            double sway = 0.1 + 0.08 * hash(id, 5);
            drawEnergyRibbon(pathProgress -> pointOnCircle(angle,
                    radius + 0.4 * pathProgress + sway * Math.sin(7 * pathProgress + clock * 5 + id % 7) * pathProgress,
                    y + height * pathProgress), height, 3 + (int) (strength + 2 * hash(id, 6)), Math.max(0, progress * 1.7 - 0.7),
                    Math.min(1, progress * 1.7), i % 3 + 1, 1, id, pointOnCircle(angle, 1, 0));
        }

        for (int i = 0; i < sparkCount; i++) {
            double cycle = clock / (0.9 + 0.8 * hash(i, 31)) + hash(i, 32);
            double progress = cycle % 1;
            long id = i * 6007L + (long) cycle;
            drawSpark(pointOnCircle(2 * Math.PI * hash(id, 1) + 0.4 * progress, boss.halfWidth * (0.8 + 0.3 * hash(id, 2)) + 0.6 * progress,
                    boss.height * (0.05 + 0.75 * hash(id, 3)) + 1.1 * progress), 1 + (int) (1.5 * hash(id, 4)), i,
                    progress < 0.15 ? progress * 6 : 1.2 - progress);
        }
    }

    private void drawEnergyRibbon(DoubleFunction<double[]> path, double length, int width, double tail, double head, int shade, double alpha,
            long seed, double[] widthAxis) {
        if (head <= tail || alpha <= 0.1) return;

        int steps = Math.max(4, (int) Math.round(length / PIXEL));
        BinaryOperator<double[]> sideways = (direction, pos) -> {
            double[] forwards = normalise(direction);
            return normalise(sub(widthAxis, mul(forwards, dot(forwards, widthAxis))));
        };
        Wide thickness = (i, shownProgress) -> width * Math.min(1, Math.min(shownProgress * 2, (1 - shownProgress) * 6) + 0.2)
                + (hash(i / 3 + seed * 13L, 81) - 0.5) * 1.6;
        Row pixels = (square, pathProgress, shownProgress, row) -> {
            int colour = Math.min(ENERGY_COLOURS.length - 1, (shownProgress > 0.82 ? 0 : shade) + row);
            double fade = 1;
            if (shownProgress < 0.25) fade = 0.5;
            else if (shownProgress < 0.5) fade = 0.75;
            drawSquare(square, ENERGY_COLOURS[colour], alpha * fade);
        };
        drawRibbon(pathProgress -> path.apply(clamp01(pathProgress)), steps, tail, head, sideways, thickness, pixels);
    }

    private void drawGroundRing(double progress, int width) {
        if (progress <= 0 || progress >= 1) return;

        double radius = boss.halfWidth * 0.6 + (RING_RADIUS - boss.halfWidth * 0.6) * (1 - Math.pow(1 - progress, 2.1));
        double gridX = Math.floor(boss.x / PIXEL) * PIXEL - boss.x;
        double gridZ = Math.floor(boss.z / PIXEL) * PIXEL - boss.z;
        int ringWidth = Math.max(1, (int) Math.round(width * (1 - 0.6 * progress)));
        int outerRow = (int) Math.round(radius / PIXEL);
        for (int band = 0; band < Math.min(3, ringWidth); band++) {
            int bandOuter = outerRow - band * ringWidth / 3;
            int bandInner;
            if (band == 2 || ringWidth < 3) bandInner = outerRow - ringWidth;
            else bandInner = outerRow - (band + 1) * ringWidth / 3;
            if (bandOuter <= bandInner || bandInner < 0) continue;
            for (int row = -bandOuter; row < bandOuter; row++) {
                double z = row + 0.5;
                double z0 = gridZ + row * PIXEL;
                int columnEnd = (int) Math.round(Math.sqrt(Math.max(0, (double) bandOuter * bandOuter - z * z)));
                int columnStart;
                if (Math.abs(z) >= bandInner) columnStart = 0;
                else columnStart = (int) Math.round(Math.sqrt((double) bandInner * bandInner - z * z));
                for (int side = -1; side <= 1; side += 2) {
                    for (int x = columnStart; x < columnEnd; x += 6) {
                        int dashEnd = Math.min(columnEnd, x + 6);
                        if (hash(x / 6 * 131L + side * 17L + Math.floorDiv(row, 3) * 4099L, 55) < (progress - 0.35) * 1.6) continue;
                        double x0 = gridX + (side < 0 ? -dashEnd : x) * PIXEL;
                        double x1 = gridX + (side < 0 ? -x : dashEnd) * PIXEL;
                        drawCard(new double[]{(x0 + x1) / 2, 0.04, z0 + PIXEL / 2}, Z, X, PIXEL, x1 - x0,
                                ENERGY_COLOURS[band == 2 ? 3 : 1 - band], 1.25 - progress);
                    }
                }
            }
        }
    }

    private void drawSpark(double[] pos, int width, int colourIndex, double alpha) {
        drawCard(pos, right, up, width * PIXEL, width * PIXEL, ENERGY_COLOURS[colourIndex % 4], alpha);
    }
}
