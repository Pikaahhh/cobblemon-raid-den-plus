package dev.raiddenplus.arena;

import dev.raiddenplus.battleanim.ModelParts;
import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.arena.TransformStreaks.*;
import static dev.raiddenplus.battleanim.ModelParts.smooth;

final class DynamaxFx {
    static final int FLASH = 0xFF6A9A;
    static final int FLASH_CORE = 0xFFF0F6;
    private static final int[] RECALL_RINGS = {0xFFFFFFFF, 0xBFCFF4FF, 0x80CFF4FF, 0x40CFF4FF};
    private static final int[] CLOUD_COLOURS = {0xB8203A, 0xD8405A, 0x8E1630, 0xE8607A};
    private static final int[] SPARK_COLOURS = {0xFFFFFF, 0xFFB8E6, 0xFF6FC0, 0xFFE0F4};
    private static final double BEAM_WIDTH = 3 / 16.0;
    private static final double BURST_LIFE = 1.9;
    private static final double PULSE_LIFE = 0.9;

    static final double FLIGHT_SECONDS = 1.44;
    static final double FLIGHT_HEIGHT = 3.4;
    static final double SIT_SECONDS = 1.03;
    static final double EMERGE_SECONDS = 1.05;

    static final double SECONDS_TO_BURST = FLIGHT_SECONDS + SIT_SECONDS;
    static final double SECOND_GROWTH_AT = 0.70;
    static final double THIRD_GROWTH_AT = 1.35;
    static final double SETTLED_AT = 1.85;

    static final double SECONDS_AFTER = 2.45;
    static final double FIRST_GROWTH = 2.0;
    static final double SHRINK_LIFE = 2.0;

    private static final double APPEAR_SECONDS = 0.28;
    private static final double SWELL_SECONDS = 0.2;
    private static final double SETTLE_SECONDS = 0.22;
    private static final double OVERSHOOT = 0.06;

    static void drawBeam(FxPen pen, Vec3 from, Vec3 to, double reach, double returned, double light, double size, double t) {
        Vec3 direction = to.subtract(from);
        double length = direction.length();
        if (length < 1e-3) return;

        direction = direction.scale(1 / length);
        double endDistance = Math.min(Math.clamp(reach, 0, 1) * length, Math.clamp(1 - returned, 0, 1) * length);
        if (endDistance > 1e-3) {
            float[] cell = getCellUv(BEAM);
            float[] uv = {cell[0], cell[1], cell[0], cell[3], cell[2], cell[3], cell[2], cell[1]};
            for (int i = 0; i < Math.ceil(endDistance / BEAM_WIDTH); i++) {
                Vec3 pieceStart = from.add(direction.scale(i * BEAM_WIDTH));
                Vec3 pieceEnd = from.add(direction.scale(Math.min(endDistance, (i + 1) * BEAM_WIDTH)));
                Vec3 side = pen.getSideways(direction, pen.cameraPos().subtract(pieceStart)).scale(BEAM_WIDTH / 2);
                pen.drawStrip(pieceStart, side, pieceEnd, side, uv,
                        argb((int) Math.floor(t * 18 + i) % 4 == 0 ? 0xFFFFFF : 0xE8FAFF, 0.62));
            }
            pen.drawHalo(from.add(direction.scale(endDistance)), BEAM_WIDTH * 2.6 / 8, 8, RECALL_RINGS, 0.7);
        }

        pen.drawHalo(from, BEAM_WIDTH * 2.0 / 8, 8, RECALL_RINGS, 0.55 * toQuarters(reach * 3));
        if (light <= 0.01) return;
        double lightStrength = toQuarters(light);
        pen.drawHalo(to, Math.max(0.4, size * 0.75) * (0.6 + 0.4 * lightStrength) / 8, 8, RECALL_RINGS, 0.75 * lightStrength);
        pen.drawSprite(CORE, to, Math.max(0.15, size * 0.22) * lightStrength, argb(0xFFFFFF, 0.9 * lightStrength));
    }

    static double getBurstWidth(double size) { return 1.4 + 0.55 * size; }
    static double getBurstHeight(double size) { return 1.2 + 0.7 * size; }

    static void drawBurst(FxPen pen, Vec3 pos, double size, double since, long seed) {
        if (since < 0 || since > BURST_LIFE) return;

        double scale = Math.max(1, size);
        Vec3 middle = pos.add(0, 0.35 * scale, 0);
        double swell = smooth(since / 0.14);
        double opacity = 1 - smooth((since - 0.12) / 0.6);
        if (opacity > 0) {
            pen.drawSprite(GLOW, middle, (0.9 + 1.4 * swell) * 0.75 * scale, argb(FLASH, 0.85 * opacity));
            pen.drawSprite(CORE, middle, (0.25 + 0.4 * swell) * 0.6 * scale, argb(FLASH_CORE, 0.95 * opacity));
        }

        double ringProgress = since / 0.55;
        if (ringProgress < 1) {
            double radius = 0.4 + getBurstWidth(size) * smooth(ringProgress);
            Vec3 groundPos = pos.add(0, 0.06, 0);
            pen.drawQuad(groundPos.add(-radius, 0, -radius), groundPos.add(radius, 0, -radius), groundPos.add(radius, 0, radius),
                    groundPos.add(-radius, 0, radius), getFlatUv(RING), argb(0xFF8AB4, 0.7 * (1 - ringProgress)));
        }

        drawClouds(pen, pos, size, since, BURST_LIFE, 22, getBurstWidth(size), seed);
        drawDust(pen, pos, scale, since, seed);
        drawSparks(pen, middle, scale, since, 0.7, 30, seed);
    }

    static void drawPulse(FxPen pen, Vec3 pos, double size, double since, long seed) {
        if (since < 0 || since > PULSE_LIFE) return;
        drawClouds(pen, pos, size, since, PULSE_LIFE, 12, getBurstWidth(size) * 0.75, seed + 17);
        drawSparks(pen, pos.add(0, 0.5 * Math.max(1, size), 0), Math.max(1, size), since, 0.5, 14, seed + 5);
    }

    static void drawShrink(FxPen pen, Vec3 pos, double giantSize, double ownSize, double since, double shrinkSeconds, long seed) {
        if (since < 0 || since > SHRINK_LIFE) return;

        double startSize = Math.max(1, giantSize);
        double height = startSize + (ownSize - startSize) * smooth(since / shrinkSeconds);
        double flashStrength = smooth(since / 0.1) * (1 - smooth((since - 0.1) / (shrinkSeconds * 0.85)));
        if (flashStrength > 0.01) {
            Vec3 middle = pos.add(0, 0.5 * height, 0);
            double brightness = 0.25 + 0.75 * Math.ceil(flashStrength * 4) / 4;
            pen.drawSprite(GLOW, middle, (0.55 * height + 0.6) * brightness, argb(FLASH, 0.6 * flashStrength));
            pen.drawSprite(CORE, middle, (0.18 * height + 0.3) * brightness, argb(FLASH_CORE, 0.5 * flashStrength));
        }

        double remaining = 1 - since / 1.6;
        if (remaining > 0) {
            for (int k = 0; k < 30; k++) {
                double heightShare = hash(seed + 21, k);
                double distance = startSize * 0.22 * (1 - 0.45 * heightShare)
                        + (0.18 * startSize + 1.2) * (0.6 + 0.6 * hash(seed + 23, k)) * smooth(Math.min(1, since / (1.6 * 0.6)));
                Vec3 puffPos = getPosAround(pos.add(0, startSize * (0.05 + 0.9 * heightShare), 0),
                        2 * Math.PI * (k + 0.5 * hash(seed + 22, k)) / 30, distance, (0.1 * startSize + 0.8) * since);
                pen.drawSprite(PUFF, puffPos, (0.35 + 0.35 * hash(seed + 24, k)) * (0.45 + 0.1 * startSize) * Math.ceil(remaining * 5) / 5,
                        argb(CLOUD_COLOURS[k % 4], 0.8 * Math.min(1, remaining * 2.5)));
            }
        }

        drawSparks(pen, pos.add(0, 0.45 * startSize, 0), Math.max(1, Math.min(6, startSize * 0.4)), since, 0.8, 26, seed + 25);
        double sinceShrunk = since - shrinkSeconds;
        if (sinceShrunk <= -0.08) return;
        double swell = smooth((sinceShrunk + 0.08) / 0.16);
        double opacity = 1 - smooth((sinceShrunk - 0.05) / 0.45);
        if (opacity > 0) {
            Vec3 middle = pos.add(0, 0.5 * ownSize, 0);
            pen.drawSprite(GLOW, middle, (0.6 + 0.9 * swell) * Math.max(1, ownSize), argb(0xFFFFFF, 0.75 * opacity));
            pen.drawSprite(CORE, middle, (0.2 + 0.3 * swell) * Math.max(1, ownSize), argb(FLASH_CORE, 0.9 * opacity));
        }
        if (sinceShrunk >= 0) drawClouds(pen, pos, ownSize, sinceShrunk, PULSE_LIFE, 12, getBurstWidth(ownSize) * 0.6, seed + 26);
    }

    private static void drawClouds(FxPen pen, Vec3 pos, double size, double since, double life, int count, double reach, long seed) {
        double scale = Math.max(1, size);
        double spread = smooth(Math.min(1, since / (life * 0.55)));
        double remaining = 1 - since / life;
        if (remaining <= 0) return;
        for (int k = 0; k < count; k++) {
            Vec3 puffPos = getPosAround(pos, 2 * Math.PI * (k + 0.4 * hash(seed, k)) / count,
                    reach * (0.75 + 0.5 * hash(seed + 1, k)) * (0.25 + 0.75 * spread),
                    (0.15 + 0.6 * hash(seed + 2, k)) * scale * (0.3 + 0.7 * spread) + 0.25 * since);
            pen.drawSprite(PUFF, puffPos, (0.35 + 0.35 * hash(seed + 3, k)) * (0.55 + 0.45 * scale) * (Math.ceil(remaining * 5) / 5),
                    argb(CLOUD_COLOURS[k % 4], 0.78 * Math.min(1, remaining * 2.5)));
        }
    }

    private static void drawDust(FxPen pen, Vec3 pos, double scale, double since, long seed) {
        double remaining = 1 - since / 1.2;
        if (remaining <= 0) return;
        for (int k = 0; k < 10; k++) {
            Vec3 puffPos = getPosAround(pos.add(0, 0.15, 0), 2 * Math.PI * (k + 0.5 * hash(seed + 9, k)) / 10,
                    (0.5 + 0.35 * scale) * (0.5 + 0.8 * smooth(since / 0.5)), 0.4 * since);
            pen.drawSprite(PUFF, puffPos, (0.25 + 0.2 * hash(seed + 10, k)) * (0.6 + 0.4 * scale) * Math.ceil(remaining * 4) / 4,
                    argb(0xB9A58E, 0.65 * remaining));
        }
    }

    private static void drawSparks(FxPen pen, Vec3 pos, double scale, double since, double life, int count, long seed) {
        if (since >= life) return;
        for (int k = 0; k < count; k++) {
            double angle = 2 * Math.PI * hash(seed + 4, k);
            double elevation = Math.asin(2 * hash(seed + 5, k) - 1) * 0.8;
            double distance = (2.2 + 2.0 * hash(seed + 6, k)) * (0.6 + 0.4 * scale) * since * (1 - 0.35 * since / life);
            Vec3 sparkPos = pos.add(Math.cos(elevation) * Math.cos(angle) * distance, Math.sin(elevation) * distance,
                    Math.cos(elevation) * Math.sin(angle) * distance).subtract(0, 1.5 * since * since, 0);
            pen.drawSprite(SOLID, sparkPos, 0.06 * (0.7 + 0.3 * scale) * (3 - Math.floor(since / life * 3)) / 3,
                    argb(SPARK_COLOURS[k % 4], 0.9));
        }
    }

    static Vec3 getPosAround(Vec3 pos, double angle, double distance, double height) {
        return pos.add(Math.cos(angle) * distance, height, Math.sin(angle) * distance);
    }

    static double getGrownSize(double sinceOut, double growth) {
        double firstSize = Math.min(FIRST_GROWTH, growth);
        double size = firstSize * ModelParts.curve(sinceOut, 0, 0.15, APPEAR_SECONDS * 0.7, 1 + OVERSHOOT, APPEAR_SECONDS, 1);
        if (growth <= FIRST_GROWTH) return size;
        double secondSize = FIRST_GROWTH * Math.sqrt(growth / FIRST_GROWTH);
        return size + (secondSize - firstSize) * getGrowthStep(sinceOut - SECOND_GROWTH_AT)
                + (growth - secondSize) * getGrowthStep(sinceOut - THIRD_GROWTH_AT);
    }

    private static double getGrowthStep(double since) {
        return ModelParts.curve(since, 0, 0, SWELL_SECONDS, 1 + OVERSHOOT / 0.4, SWELL_SECONDS + SETTLE_SECONDS, 1);
    }

    static Vec3 getFlightPos(Vec3 from, Vec3 to, double progress) {
        double top = Math.max(from.y, to.y) + FLIGHT_HEIGHT;
        double rise = top - from.y;
        double drop = top - to.y;
        return from.lerp(to, progress).add(0, (rise + drop + 2 * Math.sqrt(rise * drop)) * progress * (1 - progress), 0);
    }

    static double toQuarters(double x) { return Math.ceil(Math.clamp(x, 0, 1) * 4 - 1e-9) / 4; }
}
