package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.ZaFxSim.View;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.FxScript.TEXEL;
import static dev.raiddenplus.megafight.HandFx.*;
import static dev.raiddenplus.megafight.ZaFxSim.getCorners;

final class HitAndBeamFx {
    static final double BURST_SECONDS = 0.5;
    static final double MAX_BEAM_LENGTH = 40;
    private static final int[][] TYPE_COLOURS = {{0xE8E2CC, 0xFFFFFF}, {0xFF9A3C, 0xFFF0A0}, {0x9FD8FF, 0xFFFFFF}, {0xB04CE0, 0xF0A8FF},
            {0xC89A50, 0xF4DC98}, {0xB8A060, 0xEADCA8}, {0x9CC820, 0xE8FF88}, {0x7A58D0, 0xD0B4FF}, {0xA8B8CC, 0xFFFFFF},
            {0xFF6A1A, 0xFFE060}, {0x3A8CFF, 0xB8E8FF}, {0x58C838, 0xDCFF98}, {0xFFD820, 0xFFFFC8}, {0xFF5AA0, 0xFFC8E4},
            {0x80E0FF, 0xFFFFFF}, {0x6A5CFF, 0xC4BCFF}, {0xC8205A, 0xFF7AA8}, {0xFF8AD8, 0xFFE4F6}};
    private static final int[] HIT_SHEET_SIZES = {12, 16, 20, 24, 28, 32, 40, 48};
    private static final int[] PARTICLE_SHEET_SIZES = {3, 4, 5, 6, 8};
    private static final int FRAMES = 4;
    private static final int BURST_CHUNKS = 7;
    private static final int BEAM_TEXELS = 32;
    private static final int BUBBLE_COLUMNS = 10;
    private static final int BUBBLE_ROWS = 6;
    private static final double TURN_STEP = Math.PI / 8;
    private static final double BURST_FLASH_SECONDS = 0.22;
    private static final double BURST_DRAG = 3.5;
    private static final double BEAM_FADE_SECONDS = 0.25;

    private HitAndBeamFx() {}

    static int getTypeColour(int type, boolean isLight) {
        return TYPE_COLOURS[Math.floorMod(type, TYPE_COLOURS.length)][isLight ? 1 : 0];
    }

    static void drawBurst(double[] centre, int type, double strength, boolean isBig, double age, long seed, View view) {
        double nearFade = getNearFade(centre, view);
        double shownStrength = strength < 0.2 ? strength : Math.max(0.5, strength);
        double bigHitScale = isBig ? 1.35 : 1;
        double scale = Math.sqrt(shownStrength) * bigHitScale;
        if (age < 0 || age > BURST_SECONDS || nearFade <= 0) return;
        int mainColour = getTypeColour(type, false);
        int lightColour = getTypeColour(type, true);
        int sparkCount = isBig ? 18 : 12;
        if (age < BURST_FLASH_SECONDS) {
            int frame = Math.min(FRAMES - 1, (int) Math.floor(age / BURST_FLASH_SECONDS * FRAMES));
            drawParticle("rdp_hit_", HIT_SHEET_SIZES, frame, centre, 1.3 * scale * 1.3, Math.PI / 4 + seed % 4 * TURN_STEP, mainColour,
                    nearFade, view);
            drawParticle("rdp_hit_", HIT_SHEET_SIZES, frame, centre, 1.3 * scale, seed % 3 * TURN_STEP, lightColour, nearFade, view);
        }

        for (int i = 0; i < sparkCount + BURST_CHUNKS; i++) {
            boolean isChunk = i >= sparkCount;
            long salt = seed * 7717 + i;
            double life = BURST_SECONDS * (0.6 + 0.4 * hash(salt, 1));
            double progress = age / life;
            if (age > life) continue;
            double angle = 2 * Math.PI * (i + hash(salt, 2) * 0.8) / (isChunk ? BURST_CHUNKS : sparkCount);
            double depth = (hash(salt, 3) - 0.5) * 0.6;
            double[] direction = normalise(add(add(mul(view.right(), Math.cos(angle)), mul(view.up(), Math.sin(angle) * 0.85 + 0.15)),
                    mul(normalise(sub(centre, view.eye())), depth)));
            double speed = 8 * scale * (isChunk ? 0.5 : 1) * (0.6 + 0.4 * hash(salt, 4));
            double[] pos = add(centre, mul(direction, speed * (1 - Math.exp(-BURST_DRAG * age)) / BURST_DRAG));
            pos[1] -= 0.5 * 9 * age * age * (isChunk ? 1 : 0.4);
            double baseSize = isChunk ? 0.28 : 0.38;
            double shrink = 0.5;
            if (progress < 0.4) shrink = 1;
            else if (progress < 0.7) shrink = 0.75;
            double size = baseSize * Math.sqrt(scale) * shrink;
            int colour = lightColour;
            if (isChunk || i % 3 == 2) colour = mainColour;
            else if (i % 3 == 0) colour = 0xFFFFFF;
            drawParticle(isChunk ? "rdp_chunk_" : "rdp_spark_", PARTICLE_SHEET_SIZES, (int) Math.floor(hash(salt, 5) * FRAMES), pos, size, 0,
                    colour, nearFade, view);
        }
    }

    static void drawBeam(double[] from, double[] to, int type, double width, double age, double life, long seed, View view) {
        life = Math.max(0.7, life);
        double[] direction = sub(to, from);
        double length = Math.min(MAX_BEAM_LENGTH, lengthOf(direction));
        double headDistance = Math.min(length, 40 * age);
        double tailDistance = 0;
        double currentWidth = width;
        if (age < 0 || age > life + BEAM_FADE_SECONDS || length < 0.1) return;
        direction = normalise(direction);
        if (age > life) {
            double fadeProgress = (age - life) / BEAM_FADE_SECONDS;
            tailDistance = headDistance * fadeProgress;
            double widthLeft = 0.33;
            if (fadeProgress < 0.33) widthLeft = 1;
            else if (fadeProgress < 0.66) widthLeft = 0.66;
            currentWidth = width * widthLeft;
        }

        headDistance = roundDownToPixel(headDistance);
        tailDistance = roundDownToPixel(tailDistance);
        int mainColour = getTypeColour(type, false);
        int lightColour = getTypeColour(type, true);
        String texture = "rdp_beam_" + switch (Math.floorMod(type, 18)) {
            case T_FIRE -> "fire";
            case T_WATER -> "water";
            case T_ELECTRIC -> "spark";
            case T_ICE -> "ice";
            default -> "flow";
        } + "_" + BEAM_TEXELS;
        int widthPixels = Math.max(2, Math.min(BEAM_TEXELS, (int) Math.round(currentWidth / TEXEL)));
        int corePixels = Math.max(1, (int) Math.round(widthPixels * 0.4));
        double halfWidth = widthPixels * TEXEL / 2;
        double flow = roundDownToPixel(age * 6);
        for (double segmentStart = tailDistance; segmentStart < headDistance - 1e-3; segmentStart++) {
            double segmentEnd = Math.min(headDistance, segmentStart + 1);
            double[] a = add(from, mul(direction, segmentStart));
            double[] b = add(from, mul(direction, segmentEnd));
            double nearFade = Math.ceil(getNearFade(mul(add(a, b), 0.5), view) * 4) / 4;
            if (nearFade <= 0) continue;
            float u0 = (float) ((segmentStart - flow) / (BEAM_TEXELS * TEXEL));
            float u1 = (float) ((segmentEnd - flow) / (BEAM_TEXELS * TEXEL));
            drawRibbon(texture, a, b, halfWidth, u0, u1, (float) widthPixels / BEAM_TEXELS, argb(mainColour, nearFade), false, view);
            drawRibbon(texture, a, b, corePixels * TEXEL / 2, u0, u1, (float) corePixels / BEAM_TEXELS, argb(lightColour, nearFade * 0.5),
                    true, view);
        }

        int count = (int) Math.ceil((headDistance - tailDistance) * 1.5);
        double[] side = normalise(cross(direction, Math.abs(direction[1]) < 0.9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0}));
        double[] up = cross(side, direction);
        for (int i = 0; i < count; i++) {
            long salt = seed * 4099 + i;
            double cycle = age / 0.3 + hash(salt, 1);
            double particleAge = cycle - Math.floor(cycle);
            long round = (long) Math.floor(cycle);
            double along = tailDistance + (headDistance - tailDistance) * ZaFxSim.hash(salt, 2, round);
            double angle = 2 * Math.PI * ZaFxSim.hash(salt, 3, round);
            double distance = halfWidth * (1 + 1.6 * particleAge);
            double[] pos = add(add(from, mul(direction, along + particleAge * 0.6)),
                    add(mul(side, Math.cos(angle) * distance), mul(up, Math.sin(angle) * distance)));
            double shrink = particleAge < 0.5 ? 1 : 0.6;
            int colour = i % 2 == 0 ? mainColour : lightColour;
            drawParticle("rdp_chunk_", PARTICLE_SHEET_SIZES, (int) (ZaFxSim.hash(salt, 4, round) * FRAMES), pos,
                    0.26 * shrink * Math.max(0.7, currentWidth), 0, colour, getNearFade(pos, view), view);
        }

        double[] end = add(from, mul(direction, headDistance));
        if (age <= life) {
            drawParticle("rdp_hit_", HIT_SHEET_SIZES, (int) Math.floor(age * 16) % 2, end, currentWidth * 1.7, age * 3, lightColour,
                    getNearFade(end, view), view);
        }
    }

    static void drawBubble(double[] centre, double radius, double age, double life, View view) {
        double nearFade = getNearFade(centre, view);
        double turn = age * 0.6;
        if (age < 0 || age > life + 0.15 || nearFade <= 0) return;

        double popScale = 1;
        if (age < 0.06) popScale = 0.5;
        else if (age < 0.12) popScale = 0.8;
        double currentRadius = radius * (age > life ? 1.15 : popScale);
        for (int row = 0; row < BUBBLE_ROWS; row++) {
            double lowAngle = -Math.PI / 2 + Math.PI * row / BUBBLE_ROWS;
            double highAngle = -Math.PI / 2 + Math.PI * (row + 1) / BUBBLE_ROWS;
            for (int column = 0; column < BUBBLE_COLUMNS; column++) {
                double leftAngle = turn + 2 * Math.PI * column / BUBBLE_COLUMNS;
                double rightAngle = turn + 2 * Math.PI * (column + 1) / BUBBLE_COLUMNS;
                double[] quad = new double[12];
                for (int corner = 0; corner < 4; corner++) {
                    double angle = rightAngle;
                    if (corner == 0 || corner == 3) angle = leftAngle;
                    double upAngle = corner < 2 ? lowAngle : highAngle;
                    double ringRadius = currentRadius * Math.cos(upAngle);
                    quad[corner * 3] = centre[0] + Math.cos(angle) * ringRadius;
                    quad[corner * 3 + 1] = centre[1] + currentRadius * Math.sin(upAngle);
                    quad[corner * 3 + 2] = centre[2] + Math.sin(angle) * ringRadius;
                }
                int rgb = (column + row) % 3 == 0 ? 0xD8F4FF : 0x5AC8FF;
                double alpha = age > life ? 0.5 * nearFade : nearFade;
                int argb = argb(rgb, alpha);
                view.out().addQuad("rdp_shield", false, quad, new float[]{0, 1, 1, 1, 1, 0, 0, 0}, argb);
            }
        }
    }

    // There's a sheet for each size to keep the pixels as big as a block's
    private static void drawParticle(String texture, int[] sheetSizes, int frame, double[] centre, double size, double angle, int colour,
            double nearFade, View view) {
        int closestSize = sheetSizes[0];
        for (int sheetSize : sheetSizes) {
            if (Math.abs(sheetSize - size / TEXEL) < Math.abs(closestSize - size / TEXEL)) closestSize = sheetSize;
        }
        double halfSize = closestSize * TEXEL / 2;
        double snappedAngle = Math.round(angle / TURN_STEP) * TURN_STEP;
        double cos = Math.cos(snappedAngle), sin = Math.sin(snappedAngle);
        if (nearFade <= 0) return;
        double[] rightEdge = add(mul(view.right(), cos * halfSize), mul(view.up(), sin * halfSize));
        double[] topEdge = add(mul(view.right(), -sin * halfSize), mul(view.up(), cos * halfSize));
        float u0 = frame / (float) FRAMES;
        float u1 = (frame + 1) / (float) FRAMES;
        view.out().addQuad(texture + closestSize, false, getCorners(centre, rightEdge, topEdge), new float[]{u0, 1, u1, 1, u1, 0, u0, 0},
                argb(colour, Math.ceil(nearFade * 4) / 4));
    }

    private static void drawRibbon(String texture, double[] start, double[] end, double halfWidth, float u0, float u1, float v, int argb,
            boolean isGlowing, View view) {
        double[] direction = sub(end, start);
        double[] middle = mul(add(start, end), 0.5);
        double[] across = cross(direction, sub(view.eye(), middle));
        double acrossLength = lengthOf(across);
        if (acrossLength < 1e-6) return;
        view.out().addQuad(texture, isGlowing, getCorners(middle, mul(direction, 0.5), mul(across, halfWidth / acrossLength)),
                new float[]{u0, v, u1, v, u1, 0, u0, 0}, argb);
    }

    private static double getNearFade(double[] pos, View view) {
        return clamp01(lengthOf(sub(pos, view.eye())) - ZaFxSim.NEAR_FADE_START);
    }

    private static double roundDownToPixel(double blocks) { return Math.floor(blocks / TEXEL) * TEXEL; }
}
