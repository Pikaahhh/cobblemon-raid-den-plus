package dev.raiddenplus.megafight;

import java.util.Arrays;

public final class ArenaMesh {
    public static final int SKY = 1;
    public static final int FLOOR_FADE = 2;
    public static final int FLOOR_LIGHT = 3;
    public static final int CURTAIN = 4;
    public static final int BASE_LINE = 5;
    public static final int HAZE = 6;
    public static final int SHADOW = 7;
    public static final int FLAKE = 8;
    public static final int SPARK = 9;
    public static final int SPARK_GLOW = 10;
    public static final int SWIRL = 11;
    public static final int SHEEN = 12;
    public static final int FLOOR_DIM = 13;
    public static final int SEA_LIGHT = 14;
    public static final int FALL_LIGHT = 15;

    public static final double ORIGINAL_RADIUS = 14.5;
    public static final double DOME_RADIUS = 37.5;
    public static final double DOME_HEIGHT = 5;

    public static final double FADE_IN = 22;
    public static final double FADE_OUT = 33;
    public static final double FADE_END = 40;

    public static final double CURTAIN_HEIGHT = 2.6;
    public static final double LINE_HEIGHT = 0.5;
    public static final double LIGHT_INNER_WIDTH = 5;
    public static final double LIGHT_OUTER_WIDTH = 8;
    public static final double MIN_BRIGHTNESS = 0.25;

    static final int SIDES = 128;
    static final int DOME_SIDES = 64;
    static final int DOME_BANDS = 20;
    private static final float[] COS = new float[SIDES + 1];
    private static final float[] SIN = new float[SIDES + 1];

    static {
        for (int i = 0; i <= SIDES; i++) {
            COS[i] = (float) Math.cos(2 * Math.PI * i / SIDES);
            SIN[i] = (float) Math.sin(2 * Math.PI * i / SIDES);
        }
    }
    static final double FLAKE_LIFE = 200;
    static final double FLAKE_LIFE_RANDOM = 30;
    static final double FLAKE_RADIUS = 35;
    static final double FLAKE_HEIGHT = 2;
    static final double FLAKE_OUT_SPEED = 0.05;
    static final double FLAKE_WIND_SPEED = 0.035;
    static final double FLAKE_DRAG = 0.99;
    static final double FLAKE_SIZE = 1.5 * 0.25;
    static final double FLAKE_FRAME_TIME = 6;
    static final int FLAKE_COUNT = 80;

    static final double SPARK_LIFE = 60;
    static final double SPARK_RADIUS = 15;
    static final double SPARK_HOLLOW = 0.85;
    static final double SPARK_HEIGHT = 5;
    static final double SPARK_SIZE = 0.12;
    static final double SPARK_HALO = 3;
    static final int SPARK_COUNT = 80;

    static final int SWIRL_COUNT = 240;
    static final double SWIRL_LIFE = 170;
    static final double SWIRL_HEIGHT = 8.5;
    static final double SWIRL_RADIUS = 2.7;

    static final float MIN_SPARK_DISTANCE_SQR = 25;
    static final float ATLAS_SIZE = 512;
    static final int DOT_X = 384;
    static final int DOT_Y = 384;

    static final int FLAKE_X = 384;
    static final int FLAKE_Y = 400;
    static final int FLAKE_PIXELS = 8;

    @FunctionalInterface
    public interface Sink {
        void corner(float x, float y, float z, float u, float v, int argb);
    }

    private ArenaMesh() {}

    public static double getBrightness(double darkness) {
        return 1 - (1 - MIN_BRIGHTNESS) * Math.max(0, Math.min(1, darkness));
    }

    public static int packColour(int part, double strength, double value) {
        int strengthByte = (int) Math.round(Math.max(0, Math.min(1, strength)) * 255);
        int valueByte = (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
        return 0xFF000000 | strengthByte << 16 | part << 8 | valueByte;
    }

    public static void drawSky(Sink sink, double radius) {
        double scale = radius / ORIGINAL_RADIUS;
        double domeRadius = DOME_RADIUS * scale;
        double lowestAngle = -0.5;
        float centreY = (float) (DOME_HEIGHT * scale);
        int colour = packColour(SKY, 1, 0);
        for (int band = 0; band < DOME_BANDS; band++) {
            double angle0 = lowestAngle + (Math.PI / 2 - lowestAngle) * band / DOME_BANDS;
            double angle1 = lowestAngle + (Math.PI / 2 - lowestAngle) * (band + 1) / DOME_BANDS;
            float flat0 = (float) (Math.cos(angle0) * domeRadius);
            float flat1 = (float) (Math.cos(angle1) * domeRadius);
            float y0 = centreY + (float) (Math.sin(angle0) * domeRadius);
            float y1 = centreY + (float) (Math.sin(angle1) * domeRadius);
            int step = SIDES / DOME_SIDES;
            for (int i = 0; i < SIDES; i += step) {
                int j = i + step;
                sink.corner(COS[i] * flat1, y1, SIN[i] * flat1, 0, 0, colour);
                sink.corner(COS[j] * flat1, y1, SIN[j] * flat1, 0, 0, colour);
                sink.corner(COS[j] * flat0, y0, SIN[j] * flat0, 0, 0, colour);
                sink.corner(COS[i] * flat0, y0, SIN[i] * flat0, 0, 0, colour);
            }
        }
    }

    public static void drawFloorFade(Sink sink, double radius) {
        double scale = radius / ORIGINAL_RADIUS;
        int colour = packColour(FLOOR_FADE, 1, 0);
        double[] rings = {FADE_IN, (FADE_IN + FADE_OUT) / 2, FADE_OUT, FADE_END};
        for (int ring = 0; ring + 1 < rings.length; ring++) {
            drawRing(sink, 0, 0.02f, 0, rings[ring] * scale, rings[ring + 1] * scale, colour);
        }
    }

    public static void drawFloorDim(Sink sink, float originX, float originY, float originZ, double radius, double brightness) {
        double[] rings = {0, 0.25, 1, FADE_END / ORIGINAL_RADIUS};
        for (int ring = 0; ring + 1 < rings.length; ring++) {
            drawRing(sink, originX, originY + 0.012f, originZ, rings[ring] * radius, rings[ring + 1] * radius,
                    packColour(FLOOR_DIM, 1 - brightness, 0));
        }
    }

    public static void drawFloorLight(Sink sink, double radius) {
        drawRing(sink, 0, 0.015f, 0, radius - LIGHT_INNER_WIDTH, radius, packColour(FLOOR_LIGHT, 1, 0));
        drawRing(sink, 0, 0.015f, 0, radius, radius + LIGHT_OUTER_WIDTH, packColour(FLOOR_LIGHT, 1, 0));
    }

    public static void drawSheen(Sink sink, double radius, double wetness) {
        double[] rings = {0, 0.5, 1, FADE_OUT / ORIGINAL_RADIUS};
        for (int ring = 0; ring + 1 < rings.length; ring++) {
            drawRing(sink, 0, 0.01f, 0, rings[ring] * radius, rings[ring + 1] * radius, packColour(SHEEN, wetness, 0));
        }
    }

    public static void drawCurtain(Sink sink, float originX, float originY, float originZ, double radius) {
        drawCurtain(sink, originX, originY, originZ, radius, radius / ORIGINAL_RADIUS * CURTAIN_HEIGHT,
                isOutside(originX, originZ, radius));
    }

    // The curtain clears near you when you're outside so it has to be drawn again every frame
    public static boolean isOutside(float originX, float originZ, double radius) {
        return Math.hypot(originX, originZ) > radius - 1;
    }

    public static void drawSea(Sink sink) {
        for (int ring = 0; ring + 1 < SEA_RINGS.length; ring++) {
            drawRing(sink, 0, SEA_HEIGHT, 0, SEA_RINGS[ring], SEA_RINGS[ring + 1], packColour(SEA_LIGHT, 1, 0));
        }
        for (int set = 0; set < WATERFALLS.length; set++) {
            for (double[] fall : WATERFALLS[set]) {
                drawFallLight(sink, (float) fall[0], (float) fall[1], fall[3] + 0.75, fall[2], packColour(FALL_LIGHT, 1, set));
            }
        }
    }

    private static final double CURTAIN_CLEAR_RADIUS = 12;
    private static final double CURTAIN_CLEAR_FADE = 4;

    private static void drawCurtain(Sink sink, float originX, float originY, float originZ, double radius, double height,
            boolean isOutside) {
        float top = originY + (float) height;
        for (int i = 0; i < SIDES; i++) {
            float x0 = originX + COS[i] * (float) radius, z0 = originZ + SIN[i] * (float) radius;
            float x1 = originX + COS[i + 1] * (float) radius;
            float z1 = originZ + SIN[i + 1] * (float) radius;
            int colour0 = getCurtainColour(x0, z0, isOutside);
            int colour1 = getCurtainColour(x1, z1, isOutside);
            if ((colour0 & 0xFF0000) == 0 && (colour1 & 0xFF0000) == 0) continue;
            float u0 = (float) i / SIDES;
            float u1 = (float) (i + 1) / SIDES;
            sink.corner(x0, top, z0, u0, (float) height, colour0);
            sink.corner(x1, top, z1, u1, (float) height, colour1);
            sink.corner(x1, originY, z1, u1, 0, colour1);
            sink.corner(x0, originY, z0, u0, 0, colour0);
        }
    }

    private static int getCurtainColour(float x, float z, boolean isOutside) {
        return packColour(CURTAIN, isOutside ? (Math.hypot(x, z) - CURTAIN_CLEAR_RADIUS + CURTAIN_CLEAR_FADE) / CURTAIN_CLEAR_FADE : 1, 0);
    }

    private static final float SEA_HEIGHT = -2.97f;
    private static final double[] SEA_RINGS = {28, 40, 56, 80, 109};
    private static final double[][][] WATERFALLS = {
            {{-35.6, 64.3, 93, 3.1}, {46.4, 46.5, 111, 3.1}, {49, -41.3, 66, 3.1}, {-26.9, -66, 99, 3.1}, {-66.2, 13.1, 72, 3.1},
                    {34.8, 58, 78, 1.7}, {-62.6, 4.6, 56, 1.7}},
            {{26.8, -66.1, 79, 3.1}, {-48.9, -41.5, 113, 3.1}, {-42, 46.5, 68, 3.1}, {35.7, 64.3, 86, 3.1}, {66.2, 13.1, 106, 3.1},
                    {60.3, 15.5, 116, 1.7}, {-49, 39.4, 101, 1.7}}};

    private static void drawFallLight(Sink sink, float x, float z, double radius, double top, int colour) {
        int sides = 20;
        for (int i = 0; i < sides; i++) {
            double angle0 = 2 * Math.PI * i / sides;
            double angle1 = 2 * Math.PI * (i + 1) / sides;
            float x0 = x + (float) (Math.cos(angle0) * radius);
            float z0 = z + (float) (Math.sin(angle0) * radius);
            float x1 = x + (float) (Math.cos(angle1) * radius);
            float z1 = z + (float) (Math.sin(angle1) * radius);
            float u0 = (float) (angle0 * radius);
            float u1 = (float) (angle1 * radius);
            float height = (float) top - SEA_HEIGHT;
            sink.corner(x0, (float) top, z0, u0, height, colour);
            sink.corner(x1, (float) top, z1, u1, height, colour);
            sink.corner(x1, SEA_HEIGHT, z1, u1, 0, colour);
            sink.corner(x0, SEA_HEIGHT, z0, u0, 0, colour);
        }
    }

    public static void drawBaseLine(Sink sink, double radius) {
        float lineRadius = (float) (radius - 0.05);
        float height = (float) LINE_HEIGHT;
        int colour = packColour(BASE_LINE, 1, 0);
        for (int i = 0; i < SIDES; i++) {
            float x0 = COS[i] * lineRadius, z0 = SIN[i] * lineRadius;
            float x1 = COS[i + 1] * lineRadius, z1 = SIN[i + 1] * lineRadius;
            float u0 = (float) i / SIDES;
            float u1 = (float) (i + 1) / SIDES;
            sink.corner(x0, height, z0, u0, height, colour);
            sink.corner(x1, height, z1, u1, height, colour);
            sink.corner(x1, 0, z1, u1, 0, colour);
            sink.corner(x0, 0, z0, u0, 0, colour);
        }
    }

    private static void drawRing(Sink sink, float originX, float y, float originZ, double inner, double outer, int colour) {
        for (int i = 0; i < SIDES; i++) {
            float cos0 = COS[i];
            float sin0 = SIN[i];
            float cos1 = COS[i + 1];
            float sin1 = SIN[i + 1];
            sink.corner(originX + cos0 * (float) inner, y, originZ + sin0 * (float) inner, 0, 0, colour);
            sink.corner(originX + cos1 * (float) inner, y, originZ + sin1 * (float) inner, 0, 0, colour);
            sink.corner(originX + cos1 * (float) outer, y, originZ + sin1 * (float) outer, 0, 0, colour);
            sink.corner(originX + cos0 * (float) outer, y, originZ + sin0 * (float) outer, 0, 0, colour);
        }
    }

    public static void drawHaze(Sink sink, float x, float y, float z, float size, double strength) {
        float textureWidth = 14, textureHeight = 13;
        float width = textureWidth * size, height = textureHeight * size;
        double distance = Math.max(1e-3, Math.hypot(x, z));
        float rightX = (float) (-z / distance) * width / 2;
        float rightZ = (float) (x / distance) * width / 2;
        float backX = (float) (x / distance) * width * 0.12f;
        float backZ = (float) (z / distance) * width * 0.12f;
        int colour = packColour(HAZE, strength, 0);
        sink.corner(x + backX - rightX, y + height, z + backZ - rightZ, -textureWidth / 2, textureHeight, colour);
        sink.corner(x + backX + rightX, y + height, z + backZ + rightZ, textureWidth / 2, textureHeight, colour);
        sink.corner(x + backX + rightX, y, z + backZ + rightZ, textureWidth / 2, 0, colour);
        sink.corner(x + backX - rightX, y, z + backZ - rightZ, -textureWidth / 2, 0, colour);
    }

    // Reused every frame since making new ones would be a lot of garbage
    public static final class Squares {
        private final float[] x, y, z;
        private final float[] size;
        private final float[] u, v;
        private final int[] alphasAndValues;
        private final long[] sortKeys;
        private int count;

        Squares(int maxCount) {
            x = new float[maxCount];
            y = new float[maxCount];
            z = new float[maxCount];
            size = new float[maxCount];
            u = new float[maxCount];
            v = new float[maxCount];
            alphasAndValues = new int[maxCount];
            sortKeys = new long[maxCount];
        }

        private void add(float x, float y, float z, float size, float u, float v, double alpha, double value, float distanceSqr) {
            this.x[count] = x;
            this.y[count] = y;
            this.z[count] = z;
            this.size[count] = size;
            this.u[count] = u;
            this.v[count] = v;
            alphasAndValues[count] = packColour(0, alpha, value);
            sortKeys[count] = (long) -Float.floatToIntBits(distanceSqr) << 32 | count;
            count++;
        }

        private void sort() { Arrays.sort(sortKeys, 0, count); }

        void draw(Sink sink, float[] right, float[] up, int part) {
            boolean isGlow = part == SPARK_GLOW;
            float textureSize = 1;
            if (part == FLAKE) textureSize = FLAKE_PIXELS / ATLAS_SIZE;
            else if (part == SPARK) textureSize = 4 / ATLAS_SIZE;
            for (int position = 0; position < count; position++) {
                int i = (int) sortKeys[position];
                float halfSize = size[i] / 2 * (isGlow ? (float) SPARK_HALO : 1);
                float u0 = 0;
                float v0 = 0;
                if (!isGlow) {
                    u0 = u[i];
                    v0 = v[i];
                }
                int colour = alphasAndValues[i] | part << 8;
                addCorner(sink, i, right, up, -halfSize, halfSize, u0, v0, colour);
                addCorner(sink, i, right, up, halfSize, halfSize, u0 + textureSize, v0, colour);
                addCorner(sink, i, right, up, halfSize, -halfSize, u0 + textureSize, v0 + textureSize, colour);
                addCorner(sink, i, right, up, -halfSize, -halfSize, u0, v0 + textureSize, colour);
            }
        }

        private void addCorner(Sink sink, int i, float[] right, float[] up, float rightOffset, float upOffset, float u, float v,
                int colour) {
            sink.corner(x[i] + right[0] * rightOffset + up[0] * upOffset, y[i] + right[1] * rightOffset + up[1] * upOffset,
                    z[i] + right[2] * rightOffset + up[2] * upOffset, u, v, colour);
        }
    }

    private static final Squares SQUARES = new Squares(SWIRL_COUNT);
    private static final Squares SPARK_SQUARES = new Squares(SPARK_COUNT);

    public static void drawFlakes(Sink sink, float originX, float originY, float originZ, double radius, double frame, float[] right,
            float[] up) {
        SQUARES.count = 0;
        double diagonal = Math.sqrt(0.5);
        double scale = radius / ORIGINAL_RADIUS;
        for (int i = 0; i < FLAKE_COUNT; i++) {
            double life = FLAKE_LIFE + FLAKE_LIFE_RANDOM * hash(i * 13 + 1);
            double cycles = frame / life + hash(i * 13 + 2);
            long cycle = (long) Math.floor(cycles);
            double progress = cycles - cycle;
            double age = progress * life;
            int seed = (int) (cycle * 7919 + i * 104729L);
            double[] direction = getRandomDirection(seed + 3);
            double distance = FLAKE_RADIUS * Math.cbrt(hash(seed + 5));
            double px = direction[0] * distance;
            double py = direction[1] * distance + FLAKE_HEIGHT;
            double pz = direction[2] * distance;
            double length = Math.sqrt(px * px + py * py + pz * pz);
            double speedShare = 1 - hash(seed + 6);
            double travel = (1 - Math.pow(FLAKE_DRAG, age)) / (1 - FLAKE_DRAG) * speedShare;
            px += px / length * FLAKE_OUT_SPEED * travel;
            py += (py / length * FLAKE_OUT_SPEED + diagonal * FLAKE_WIND_SPEED) * travel;
            pz += (pz / length * FLAKE_OUT_SPEED + diagonal * FLAKE_WIND_SPEED) * travel;
            float x = originX + (float) (px * scale);
            float y = originY + (float) (py * scale);
            float z = originZ + (float) (pz * scale);
            float distanceSqr = x * x + y * y + z * z;
            double size = Math.round(getSwell(progress) * (1 - 0.6 * hash(seed + 8)) * FLAKE_SIZE * scale * 16) / 16.0;
            if (py < 0.1 || distanceSqr < 9 || size < 0.12) continue;
            int frameIndex = (int) Math.floor(age / FLAKE_FRAME_TIME) % 16;
            float u0 = (FLAKE_X + frameIndex % 8 * FLAKE_PIXELS) / ATLAS_SIZE;
            float v0 = (FLAKE_Y + frameIndex / 8 * FLAKE_PIXELS) / ATLAS_SIZE;
            double alpha;
            if (progress < 0.16) alpha = progress / 0.16;
            else if (progress < 0.69) alpha = 1;
            else alpha = (1 - progress) / 0.31;
            SQUARES.add(x, y, z, (float) size, u0, v0, alpha, progress, distanceSqr);
        }
        SQUARES.sort();
        SQUARES.draw(sink, right, up, FLAKE);
    }

    private static final double[] SWELL_AGES = {0, 0.14, 0.28, 0.39, 0.66, 0.81, 1};
    private static final double[] SWELL_SIZES = {0.2, 0.69, 0.88, 1.07, 0.92, 0.5, 0};

    private static double getSwell(double age) {
        for (int j = 1; j < SWELL_AGES.length; j++) {
            if (age <= SWELL_AGES[j]) {
                return SWELL_SIZES[j - 1] + (SWELL_SIZES[j] - SWELL_SIZES[j - 1]) * (age - SWELL_AGES[j - 1])
                        / (SWELL_AGES[j] - SWELL_AGES[j - 1]);
            }
        }
        return 0;
    }

    // The sparks and their glow use the same squares so only work them out once a frame
    public static Squares createSparks(float originX, float originY, float originZ, double radius, double frame) {
        SPARK_SQUARES.count = 0;
        double hollowCubed = SPARK_HOLLOW * SPARK_HOLLOW * SPARK_HOLLOW;
        double scale = radius / ORIGINAL_RADIUS;
        for (int i = 0; i < SPARK_COUNT; i++) {
            double cycles = frame / SPARK_LIFE + hash(i * 17 + 5);
            long cycle = (long) Math.floor(cycles);
            double progress = cycles - cycle;
            int seed = (int) (cycle * 6271 + i * 15485863L);
            double[] direction = getRandomDirection(seed + 1);
            double distance = SPARK_RADIUS * Math.cbrt(hollowCubed + (1 - hollowCubed) * hash(seed + 3));
            double py = direction[1] * distance + SPARK_HEIGHT;
            double size = SPARK_SIZE * scale * (progress < 0.5 ? 1 : (1 - progress) * 2);
            if (py < 0.1 || size < 0.03) continue;
            float x = originX + (float) (direction[0] * distance * scale);
            float y = originY + (float) (py * scale);
            float z = originZ + (float) (direction[2] * distance * scale);
            float distanceSqr = x * x + y * y + z * z;
            if (distanceSqr >= MIN_SPARK_DISTANCE_SQR) {
                SPARK_SQUARES.add(x, y, z, (float) size, DOT_X / ATLAS_SIZE, DOT_Y / ATLAS_SIZE, progress, progress, distanceSqr);
            }
        }
        SPARK_SQUARES.sort();
        return SPARK_SQUARES;
    }

    public static void drawSwirl(Sink sink, float x, float y, float z, float size, double frame, float[] right, float[] up) {
        SQUARES.count = 0;
        for (int i = 0; i < SWIRL_COUNT; i++) {
            double cycles = frame / SWIRL_LIFE + hash(i * 31 + 7);
            long cycle = (long) Math.floor(cycles);
            double progress = cycles - cycle;
            int seed = (int) (cycle * 5113 + i * 92821L);
            double angle = Math.PI * (i % 2) + progress * 7.5 - frame * 0.012;
            double radius = SWIRL_RADIUS * (0.75 + 0.55 * Math.sin(progress * 5 + i % 2)) + (hash(seed) - 0.5) * 1.1;
            double px = Math.cos(angle) * radius + (hash(seed + 1) - 0.5) * 0.7;
            double pz = Math.sin(angle) * radius + (hash(seed + 2) - 0.5) * 0.7;
            double py = progress * SWIRL_HEIGHT + (hash(seed + 3) - 0.5) * 0.9;
            double pixels = hash(seed + 4) < 0.3 ? 2 : 1;
            double fade = Math.min(1, Math.min(progress * 6, (1 - progress) * 4));
            if (py < 0.05 || hash((int) (frame / 5) * 131 + i) < 0.18) continue;
            float sx = x + (float) (px * size), sy = y + (float) (py * size), sz = z + (float) (pz * size);
            float distanceSqr = sx * sx + sy * sy + sz * sz;
            if (distanceSqr >= MIN_SPARK_DISTANCE_SQR) {
                SQUARES.add(sx, sy, sz, (float) (pixels / 16), 0, 0, fade, hash(seed + 5), distanceSqr);
            }
        }
        SQUARES.sort();
        SQUARES.draw(sink, right, up, SWIRL);
    }

    private static final double[] DIRECTION = new double[3];

    private static double[] getRandomDirection(int seed) {
        double angle = 2 * Math.PI * hash(seed);
        double height = 2 * hash(seed + 1) - 1;
        double flatLength = Math.sqrt(1 - height * height);
        DIRECTION[0] = Math.cos(angle) * flatLength;
        DIRECTION[1] = height;
        DIRECTION[2] = Math.sin(angle) * flatLength;
        return DIRECTION;
    }

    private static double hash(int i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
