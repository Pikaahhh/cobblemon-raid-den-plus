package dev.raiddenplus.arena;

import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

public final class TransformStreaks {
    @FunctionalInterface
    public interface Sink {
        void quad(double[] corners, float[] uv, int argb);
    }

    record Scene(int kind, long token, int typeColour, Vec3 from, ArenaFx.Stage stage, FxPen pen) {
        boolean isMega() { return kind == TransformPackets.MEGA; }
        boolean isTera() { return kind == TransformPackets.TERA; }
        boolean hasGlow() { return isMega() || isTera(); }
    }

    private record StreakStyle(int count, double leaveSeconds, int pixels, double headSize, double shedInterval, int shedPixels,
            double tailLag, double rise, double sideways, double wrap, double hook) {}

    static final double FLIGHT_SECONDS = 0.7;
    private static final StreakStyle MEGA = new StreakStyle(8, 0.24, 8, 0.5, 0.035, 3, 0.42, 3.2, 1.8, 5.0, 2.6);
    private static final StreakStyle TERA = new StreakStyle(40, 0.45, 5, 0.32, 0.07, 2, 0.38, 3.4, 2.6, 6.0, 3.0);
    private static final StreakStyle OTHER = new StreakStyle(10, 0.3, 6, 0.45, 0.05, 2, 0.4, 3.0, 1.8, 4.4, 2.2);

    private static final double RIBBON_ALPHA = 0.52;
    private static final double HEAD_ALPHA = 0.72;
    private static final double SHED_ALPHA = 0.6;
    private static final double SHED_LIFE = 0.36;
    private static final double POP_SECONDS = 0.18;

    private static final double GROW_DISTANCE = 3.5;
    private static final double GLOW_ALPHA = 0.5;
    private static final double MIN_GLOW = 0.2;
    private static final double HALO_ALPHA = 0.6;
    private static final double HEAD_GLOW_SCALE = 1.5;
    private static final double SHED_GLOW_ALPHA = 0.28;
    private static final int GLOW_PIXELS = 4;
    private static final int WHITE = 0xFFFFFF;
    private static final int[] TINTED_BANDS = {0xC4C4C4, 0xE4E4E4, WHITE};
    private static final int[] BEAM_BANDS = {0xA8E6FF, 0xDDF6FF, WHITE};

    private static final int[] BOLD_RAINBOW = {0xE8312F, 0xF7861E, 0xFCE13A, 0x5FD13D, 0x36C6E6, 0x3B6EE8, 0x8F4BE0, 0xE24BC6};
    private static final int[][] CRYSTALS = {{0xB6D9EE, 0xDDEFF8, 0xF6FAFC}, {0xE6C8E4, 0xF3E3F2, 0xFBF6FA},
            {0xBEE2D7, 0xE0F2EC, 0xF6FBF9}};
    private static final int[] CRYSTAL_GLOW = {0x4FB4FF, 0xF072E0, 0x4FE0B4};

    // The pictures for the streaks. They're all in one row and cell 10 is empty
    static final int CELL_SIZE = 16;

    static final int GLOW = 0;
    static final int CORE = 1;
    static final int SOLID = 2;
    static final int RAINBOW = 3;
    static final int CRYSTAL = 4;
    static final int TINTED = 7;
    static final int STAR = 8;
    static final int GEM = 9;
    static final int PUFF = 11;
    static final int BEAM = 12;
    static final int RING = 13;
    static final int FALLOFF = 14;
    static final int HALO = 15;
    static final int CELL_COUNT = 16;

    private static StreakStyle getLook(int kind) {
        if (kind == TransformPackets.MEGA) return MEGA;
        return kind == TransformPackets.TERA ? TERA : OTHER;
    }

    static double getSeconds(int kind) {
        StreakStyle look = getLook(kind);
        return look.leaveSeconds + 0.03 + FLIGHT_SECONDS * (1 + look.tailLag) + Math.max(SHED_LIFE, POP_SECONDS) + 0.05;
    }

    static void draw(Scene scene, double t) {
        if (t < 0 || t > getSeconds(scene.kind)) return;

        StreakStyle look = getLook(scene.kind);
        ArenaFx.Stage stage = scene.stage;
        Random random = new Random(scene.token * 7919L + 3 + scene.kind);
        for (int i = 0; i < look.count; i++) {
            double leaveTime = look.leaveSeconds * i / (look.count - 1) + 0.03 * random.nextDouble();
            double sideways, rise, wrap, landHeight, hook;
            if (scene.isMega()) {
                double side = i % 2 == 0 ? 1 : -1;
                double share = i / 2 / 3.0;
                sideways = side * look.sideways * (0.4 + 0.6 * share) + (random.nextDouble() - 0.5) * 0.3;
                rise = look.rise * (i % 4 < 2 ? 1.1 : 0.75) + 0.3 * random.nextDouble();
                wrap = side * look.wrap * (0.55 + 0.75 * share) + (random.nextDouble() - 0.5) * 0.3;
                landHeight = 0.1 + 1.9 * (i / 2 % 2 == 0 ? share : 1 - share) + 0.3 * random.nextDouble();
                hook = look.hook * (0.7 + 0.5 * random.nextDouble());
            } else {
                double side = random.nextDouble() < 0.5 ? 1 : -1;
                sideways = side * look.sideways * random.nextDouble();
                rise = look.rise * (0.4 + 0.8 * random.nextDouble());
                wrap = side * look.wrap * (0.2 + 0.8 * random.nextDouble());
                landHeight = -0.4 + 2.8 * random.nextDouble();
                hook = look.hook * (0.3 + 0.9 * random.nextDouble());
            }
            Vec3 landPos = stage.getPokemonMiddle().add(stage.facingRight().scale((random.nextDouble() - 0.5) * 0.7 * stage.pokemonSize()))
                    .add(0, (random.nextDouble() - 0.5) * 0.5 * stage.pokemonHeight(), 0);
            Vec3 forward = normalise(landPos.subtract(scene.from).multiply(1, 0, 1));
            Vec3 startControl = scene.from.add(forward.scale(2.5)).add(0, rise, 0).add(stage.right().scale(sideways));
            Vec3 endControl = landPos.add(stage.facingRight().scale(wrap * Math.max(1, stage.pokemonSize())))
                    .add(0, landHeight * Math.max(1, stage.pokemonHeight()), 0).add(stage.facing().scale(hook));
            Path path = new Path(scene.from, startControl, endControl, landPos);
            double progress = (t - leaveTime) / FLIGHT_SECONDS;
            if (progress > 0 && progress < 1 + look.tailLag) drawStreak(scene, look, path, progress, i);
            drawSheds(scene, look, path, progress, i);
            double popProgress = (progress - 1) * FLIGHT_SECONDS / POP_SECONDS;
            if (popProgress < 0 || popProgress >= 1) continue;
            double size = look.headSize * (0.75 + 0.35 * (int) (popProgress * 3));
            if (scene.hasGlow()) drawHalo(scene, landPos, size * HEAD_GLOW_SCALE, argb(getGlowColour(scene, i), HALO_ALPHA));
            scene.pen.drawSprite(STAR, landPos, size, argb(scene.isTera() ? 0xE8FBFF : WHITE, HEAD_ALPHA));
        }
    }

    private static void drawStreak(Scene scene, StreakStyle look, Path path, double progress, int i) {
        double pieceLength = look.pixels / 16.0;
        double headDistance = ease(progress) * path.length();
        double tailDistance = ease(progress - look.tailLag) * path.length();
        if (headDistance - tailDistance < 1e-3) return;

        int first = (int) Math.floor(tailDistance / pieceLength);
        int last = (int) Math.ceil(headDistance / pieceLength);
        for (int k = first; k < last; k++) {
            double pieceStart = Math.min(headDistance, Math.max(tailDistance, k * pieceLength));
            double pieceEnd = Math.min(headDistance, Math.max(tailDistance, (k + 1) * pieceLength));
            if (pieceEnd - pieceStart < 1e-4) continue;
            int pixels = (int) Math.round(look.pixels * (0.35 + 0.65 * Math.min(1, pieceStart / GROW_DISTANCE)));
            if (tailDistance > 0 && k - first < 3) pixels = Math.min(pixels, Math.round(look.pixels * 0.25f * (k - first + 1)));
            pixels = Math.max(1, pixels);
            double halfWidth = pixels / 32.0;
            Vec3 startPos = path.getPos(pieceStart);
            Vec3 endPos = path.getPos(pieceEnd);
            Vec3 startSide = getSideways(scene, path, pieceStart);
            Vec3 endSide = getSideways(scene, path, pieceEnd);
            float[] uv = getCellUv(getCell(scene, i));
            float lowV = (float) (uv[1] + (uv[3] - uv[1]) * (0.5 - pixels / (2.0 * look.pixels)));
            float highV = (float) (uv[1] + (uv[3] - uv[1]) * (0.5 + pixels / (2.0 * look.pixels)));
            scene.pen.drawStrip(startPos, startSide.scale(halfWidth), endPos, endSide.scale(halfWidth),
                    new float[]{uv[0], lowV, uv[0], highV, uv[2], highV, uv[2], lowV}, argb(getTint(scene, i), RIBBON_ALPHA));
            if (!scene.hasGlow()) continue;
            int glowPixels = Math.max(1, Math.round(GLOW_PIXELS * pixels / (float) look.pixels));
            double glowEdge = halfWidth + glowPixels / 16.0;
            float[] glowUv = getCellUv(FALLOFF);
            float glowEndV = glowPixels / (float) CELL_SIZE;
            for (int edge = -1; edge <= 1; edge += 2) {
                int colour;
                if (scene.isMega()) colour = BOLD_RAINBOW[edge < 0 ? 0 : BOLD_RAINBOW.length - 1];
                else colour = getGlowColour(scene, i);
                scene.pen.drawQuad(startPos.add(startSide.scale(edge * halfWidth)), startPos.add(startSide.scale(edge * glowEdge)),
                        endPos.add(endSide.scale(edge * glowEdge)), endPos.add(endSide.scale(edge * halfWidth)),
                        new float[]{glowUv[0], 0, glowUv[0], glowEndV, glowUv[2], glowEndV, glowUv[2], 0},
                        argb(colour, GLOW_ALPHA * (MIN_GLOW + (1 - MIN_GLOW) * Math.min(1, pieceStart / GROW_DISTANCE))));
            }
        }

        if (progress >= 1) return;
        double growth = Math.min(1, headDistance / GROW_DISTANCE);
        double size = look.headSize * (scene.isTera() ? 1 : 0.85 + 0.15 * ((int) (progress * FLIGHT_SECONDS * 14) % 3))
                * (0.25 + 0.75 * growth);
        if (scene.hasGlow()) {
            drawHalo(scene, path.getPos(headDistance), size * HEAD_GLOW_SCALE, argb(getGlowColour(scene, i), HALO_ALPHA * growth));
        }
        scene.pen.drawSprite(scene.isTera() ? GEM : STAR, path.getPos(headDistance), size, argb(WHITE, HEAD_ALPHA));
    }

    private static void drawSheds(Scene scene, StreakStyle look, Path path, double progress, int i) {
        double flightTime = progress * FLIGHT_SECONDS;
        int lastShed = (int) Math.floor(Math.min(flightTime, FLIGHT_SECONDS) / look.shedInterval);
        for (int k = Math.max(1, (int) Math.floor((flightTime - SHED_LIFE) / look.shedInterval)); k <= lastShed; k++) {
            double bornAt = k * look.shedInterval;
            double age = flightTime - bornAt;
            if (age < 0 || age >= SHED_LIFE) continue;
            double distance = ease(bornAt / FLIGHT_SECONDS) * path.length();
            Vec3 pos = path.getPos(distance).add(scene.pen.right().scale((hash(scene.token, i, k, 1) - 0.5) * 0.22)
                    .add(scene.pen.up().scale((hash(scene.token, i, k, 2) - 0.5) * 0.22)))
                    .add((hash(scene.token, i, k, 3) - 0.5) * 0.2 * age, -0.9 * age * age - 0.15 * age, 0);
            int fullPixels = Math.max(1, (int) Math.round(look.shedPixels * (0.35 + 0.65 * Math.min(1, distance / GROW_DISTANCE))));
            int pixels = Math.max(1, fullPixels - (int) (age / SHED_LIFE * fullPixels));
            if (scene.hasGlow()) {
                int glowColour = getGlowColour(scene, scene.isMega() ? i + k : i);
                if (pixels > 1) scene.pen.drawSprite(SOLID, pos, (pixels + 4) / 32.0, argb(glowColour, SHED_GLOW_ALPHA * 0.5));
                scene.pen.drawSprite(SOLID, pos, (pixels + 2) / 32.0, argb(glowColour, SHED_GLOW_ALPHA));
            }
            int colour;
            if (scene.isMega()) colour = getPastel(i + k);
            else if (!scene.isTera()) colour = getTint(scene, i + k);
            else if (k % 3 == 2) colour = WHITE;
            else colour = CRYSTALS[i % 3][k % 3];
            scene.pen.drawSprite(SOLID, pos, pixels / 32.0, argb(colour, SHED_ALPHA));
        }
    }

    // Every fourth streak is the colour of the type when Terastallizing
    private static boolean hasTypeColour(int i) { return i % 4 == 3; }

    private static int getCell(Scene scene, int i) {
        if (scene.isMega()) return RAINBOW;
        if (scene.isTera() && !hasTypeColour(i)) return CRYSTAL + i % 3;
        return TINTED;
    }

    private static int getTint(Scene scene, int i) {
        if (scene.hasGlow()) {
            if (scene.isTera() && hasTypeColour(i)) return mixRgb(WHITE, scene.typeColour, 0.35);
            return WHITE;
        }
        return i % 2 == 0 ? 0xFFF6DC : 0xF4DE9C;
    }

    private static int getGlowColour(Scene scene, int i) {
        if (scene.isMega()) return BOLD_RAINBOW[i % BOLD_RAINBOW.length];
        if (hasTypeColour(i)) return mixRgb(scene.typeColour, WHITE, 0.1);
        return CRYSTAL_GLOW[i % 3];
    }

    private static int getPastel(int i) { return mixRgb(BOLD_RAINBOW[i % BOLD_RAINBOW.length], WHITE, 0.45); }

    // The texture is only a quarter of the halo so it gets drawn four times
    private static void drawHalo(Scene scene, Vec3 pos, double halfSize, int argb) {
        for (int quarter = 0; quarter < 4; quarter++) {
            Vec3 across = scene.pen.right().scale((quarter & 1) == 0 ? halfSize : -halfSize);
            Vec3 upward = scene.pen.up().scale((quarter & 2) == 0 ? halfSize : -halfSize);
            scene.pen.drawQuad(pos, pos.add(across), pos.add(across).add(upward), pos.add(upward), getFlatUv(HALO), argb);
        }
    }

    static int multiplyAlpha(int argb, double a) {
        return (int) Math.round((argb >>> 24) * Math.clamp(a, 0, 1)) << 24 | argb & WHITE;
    }

    static int argb(int rgb, double a) {
        return (int) Math.round(255 * Math.clamp(a, 0, 1)) << 24 | rgb & WHITE;
    }

    static int mixRgb(int a, int b, double share) {
        int colour = 0;
        for (int bits = 16; bits >= 0; bits -= 8) {
            colour |= (int) Math.round((a >> bits & 255) * (1 - share) + (b >> bits & 255) * share) << bits;
        }
        return colour;
    }

    static int getPixel(int cell, int x, int y) {
        double u = x - 7.5, v = y - 7.5;
        double distance = Math.sqrt(u * u + v * v);
        double square = Math.max(Math.abs(u), Math.abs(v));
        int band = 2;
        if (y < 3 || y > 12) band = 0;
        else if (y < 6 || y > 9) band = 1;
        return switch (cell) {
            case GLOW -> argb(WHITE, distance >= 8 ? 0 : Math.round(Math.pow(1 - distance / 8, 1.6) * 4) / 4.0);
            case CORE -> {
                if (square < 4) yield argb(WHITE, 1);
                yield argb(WHITE, square < 6 ? 0.6 : 0);
            }
            case SOLID -> 0xFFFFFFFF;
            case RAINBOW -> argb(getPastel(y / 2), 1);
            case CRYSTAL, CRYSTAL + 1, CRYSTAL + 2 -> argb(CRYSTALS[cell - CRYSTAL][band], 1);
            case TINTED -> argb(TINTED_BANDS[band], 1);
            case STAR -> getStarPixel(x, y);
            case GEM -> getGemPixel(x, y);
            case PUFF -> {
                double lump = 6.6 + 0.9 * Math.sin(Math.atan2(v, u) * 5 + 1.3);
                int grey = 0xC8;
                if (distance > lump - 1.2) grey = 0xB4;
                else if (v < -2) grey = 0xFF;
                else if (v < 2) grey = 0xE6;
                yield distance > lump ? 0 : FastColor.ARGB32.color(grey, grey, grey);
            }
            case BEAM -> argb(BEAM_BANDS[band], 1);
            case RING -> {
                if (distance > 5.6 && distance < 7.6) yield 0xFFFFFFFF;
                yield distance > 4.6 && distance <= 5.6 ? 0x80FFFFFF : 0;
            }
            case FALLOFF -> argb(WHITE, y < 4 ? new double[]{0.85, 0.55, 0.32, 0.14}[y] : 0);
            case HALO -> {
                double cornerDistance = Math.sqrt((x + 0.5) * (x + 0.5) + (y + 0.5) * (y + 0.5)) / CELL_SIZE;
                double alpha = 0;
                if (cornerDistance < 0.4) alpha = 0.8;
                else if (cornerDistance < 0.58) alpha = 0.55;
                else if (cornerDistance < 0.76) alpha = 0.32;
                else if (cornerDistance < 0.94) alpha = 0.14;
                yield argb(WHITE, alpha);
            }
            default -> 0;
        };
    }

    private static int getStarPixel(int x, int y) {
        if (isInStar(x, y)) return 0xFFFFFFFF;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) if (isInStar(x + dx, y + dy)) return 0x99FFF3B0;
        }
        return 0;
    }

    private static boolean isInStar(int x, int y) {
        double ax = Math.abs(x - 7.5), ay = Math.abs(y - 7.5);
        return ax < 1 && ay < 7 || ay < 1 && ax < 7 || ax + ay < 3.5;
    }

    private static int getGemPixel(int x, int y) {
        double distance = Math.abs(x - 7.5) / 6.5 + Math.abs(y - 7.5) / 7.5;
        if (distance > 1) return 0;
        if (distance > 0.82) return 0xFF6FB8EE;
        if (y < 8) {
            return x < 8 ? 0xFFFFFFFF : 0xFFCFF4FF;
        }
        return x < 8 ? 0xFFA8DDFF : 0xFF8ECCF6;
    }

    // This is half a pixel smaller on each side so you don't see the cell next to it
    static float[] getCellUv(int cell) {
        float atlasWidth = CELL_SIZE * CELL_COUNT;
        float padding = 0.5f / atlasWidth;
        return new float[]{cell * CELL_SIZE / atlasWidth + padding, 0.5f / CELL_SIZE, (cell + 1) * CELL_SIZE / atlasWidth - padding,
                1 - 0.5f / CELL_SIZE};
    }

    static float[] getFlatUv(int cell) {
        float[] uv = getCellUv(cell);
        return new float[]{uv[0], uv[1], uv[2], uv[1], uv[2], uv[3], uv[0], uv[3]};
    }

    static float[] getFacingUv(int cell) {
        float[] uv = getCellUv(cell);
        return new float[]{uv[0], uv[3], uv[2], uv[3], uv[2], uv[1], uv[0], uv[1]};
    }

    private static final class Path {
        static final int SAMPLES = 64;
        final Vec3 start;
        final Vec3 startControl;
        final Vec3 endControl;
        final Vec3 end;
        final double[] lengths = new double[SAMPLES + 1];

        Path(Vec3 start, Vec3 startControl, Vec3 endControl, Vec3 end) {
            this.start = start;
            this.startControl = startControl;
            this.endControl = endControl;
            this.end = end;
            Vec3 previous = start;
            for (int k = 1; k <= SAMPLES; k++) {
                Vec3 point = getPoint(k / (double) SAMPLES);
                lengths[k] = lengths[k - 1] + point.subtract(previous).length();
                previous = point;
            }
        }

        double length() { return lengths[SAMPLES]; }

        double getCurveShare(double distance) {
            if (distance <= 0) return 0;
            if (distance >= length()) return 1;
            int k = 1;
            while (lengths[k] < distance) k++;
            return (k - 1 + (distance - lengths[k - 1]) / Math.max(1e-9, lengths[k] - lengths[k - 1])) / SAMPLES;
        }

        Vec3 getPos(double distance) { return getPoint(getCurveShare(distance)); }

        Vec3 getDirection(double distance) {
            double share = getCurveShare(distance);
            double remaining = 1 - share;
            return normalise(startControl.subtract(start).scale(3 * remaining * remaining)
                    .add(endControl.subtract(startControl).scale(6 * remaining * share))
                    .add(end.subtract(endControl).scale(3 * share * share)));
        }

        Vec3 getPoint(double share) {
            double remaining = 1 - share;
            return start.scale(remaining * remaining * remaining).add(startControl.scale(3 * remaining * remaining * share))
                    .add(endControl.scale(3 * remaining * share * share).add(end.scale(share * share * share)));
        }
    }

    private static Vec3 getSideways(Scene scene, Path path, double distance) {
        return scene.pen.getSideways(path.getDirection(distance), normalise(scene.pen.cameraPos().subtract(path.getPos(distance))));
    }

    private static Vec3 normalise(Vec3 vector) {
        double length = vector.length();
        if (length < 1e-12) return new Vec3(0, 0, 1);
        return vector.scale(1 / length);
    }

    private static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static double hash(long a, long b) { return hash(a, b, 0, 0); }

    private static double hash(long a, long b, long c, long d) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L + d * 0x27D4EB2F165667C5L;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }
}
