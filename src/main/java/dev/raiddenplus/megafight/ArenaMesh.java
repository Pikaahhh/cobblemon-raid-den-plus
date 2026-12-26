package dev.raiddenplus.megafight;

import java.util.ArrayList;
import java.util.List;

/** The Rogue Mega arena's geometry: everything MegaFlameWall and MegaFightFog draw round a fight, as plain quads for the mega_area
 * shader. */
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
    public static final double UNITS = 14.5;
    public static final double DOME_RADIUS = 37.5;
    public static final double DOME_UP = 5;
    public static final double FADE_IN = 22;
    public static final double FADE_OUT = 33;
    public static final double FADE_END = 40;
    public static final double CURTAIN_HIGH = 2.6;
    public static final double LINE_HIGH = 0.5;
    public static final double LIGHT_IN = 5;
    public static final double LIGHT_OUT = 8;
    public static final double LOW = 0.25;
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
    static final double FLAKE_LIFE_RAND = 30;
    static final double FLAKE_RADIUS = 35;
    static final double FLAKE_UP = 2;
    static final double FLAKE_OUT = 0.05;
    static final double FLAKE_CARRY = 0.035;
    static final double FLAKE_AIR = 0.99;
    static final double FLAKE_SIZE = 1.5 * 0.25;
    static final double FLAKE_FRAME = 6;
    static final int FLAKES = 80;
    static final double SPARK_LIFE = 60;
    static final double SPARK_RADIUS = 15;
    static final double SPARK_HOLLOW = 0.85;
    static final double SPARK_UP = 5;
    static final double SPARK_SIZE = 0.12;
    static final double SPARK_HALO = 3;
    static final int SPARKS = 80;
    static final float SPARK_NEAR = 25;
    static final float ATLAS = 512;
    static final int DOT_X = 384;
    static final int DOT_Y = 384;
    static final int FLAKE_X = 384;
    static final int FLAKE_Y = 400;
    static final int FLAKE_PX = 8;

    @FunctionalInterface
    public interface Sink {
        void corner(float x, float y, float z, float u, float v, int argb);
    }

    private ArenaMesh() {
    }

    public static double lit(double dark) {
        return 1 - (1 - LOW) * Math.max(0, Math.min(1, dark));
    }

    public static int colour(int part, double strength, double value) {
        int s = (int) Math.round(Math.max(0, Math.min(1, strength)) * 255);
        int b = (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
        return 0xFF000000 | s << 16 | part << 8 | b;
    }

    public static void sky(Sink out, float ox, float oy, float oz, double r) {
        double unit = r / UNITS;
        double rad = DOME_RADIUS * unit;
        double low = -0.5;
        float cy = oy + (float) (DOME_UP * unit);
        int c = colour(SKY, 1, 0);
        for (int b = 0; b < DOME_BANDS; b++) {
            double e0 = low + (Math.PI / 2 - low) * b / DOME_BANDS;
            double e1 = low + (Math.PI / 2 - low) * (b + 1) / DOME_BANDS;
            float flat0 = (float) (Math.cos(e0) * rad);
            float flat1 = (float) (Math.cos(e1) * rad);
            float y0 = cy + (float) (Math.sin(e0) * rad);
            float y1 = cy + (float) (Math.sin(e1) * rad);
            int step = SIDES / DOME_SIDES;
            for (int i = 0; i < SIDES; i += step) {
                int j = i + step;
                out.corner(ox + COS[i] * flat1, y1, oz + SIN[i] * flat1, 0, 0, c);
                out.corner(ox + COS[j] * flat1, y1, oz + SIN[j] * flat1, 0, 0, c);
                out.corner(ox + COS[j] * flat0, y0, oz + SIN[j] * flat0, 0, 0, c);
                out.corner(ox + COS[i] * flat0, y0, oz + SIN[i] * flat0, 0, 0, c);
            }
        }
    }

    public static void fade(Sink out, float ox, float oy, float oz, double r) {
        double unit = r / UNITS;
        int c = colour(FLOOR_FADE, 1, 0);
        double[] rings = {FADE_IN, (FADE_IN + FADE_OUT) / 2, FADE_OUT, FADE_END};
        for (int k = 0; k + 1 < rings.length; k++) {
            flat(out, ox, oy + 0.02f, oz, rings[k] * unit, rings[k + 1] * unit, c);
        }
    }

    public static void dim(Sink out, float ox, float oy, float oz, double r, double lit) {
        double[] rings = {0, 0.25, 1, FADE_END / UNITS};
        for (int k = 0; k + 1 < rings.length; k++) {
            flat(out, ox, oy + 0.012f, oz, rings[k] * r, rings[k + 1] * r, colour(FLOOR_DIM, 1 - lit, 0));
        }
    }

    public static void light(Sink out, float ox, float oy, float oz, double r) {
        flat(out, ox, oy + 0.015f, oz, r - LIGHT_IN, r, colour(FLOOR_LIGHT, 1, 0));
        flat(out, ox, oy + 0.015f, oz, r, r + LIGHT_OUT, colour(FLOOR_LIGHT, 1, 0));
    }

    public static void sheen(Sink out, float ox, float oy, float oz, double r, double wet) {
        double[] rings = {0, 0.5, 1, FADE_OUT / UNITS};
        for (int k = 0; k + 1 < rings.length; k++) {
            flat(out, ox, oy + 0.01f, oz, rings[k] * r, rings[k + 1] * r, colour(SHEEN, wet, 0));
        }
    }

    public static void curtain(Sink out, float ox, float oy, float oz, double r) {
        curtain(out, ox, oy, oz, r, r / UNITS * CURTAIN_HIGH, Math.hypot(ox, oz) > r - 1);
    }

    public static void sea(Sink out, float ox, float oy, float oz) {
        for (int k = 0; k + 1 < SEA_RINGS.length; k++) {
            flat(out, ox, oy + SEA, oz, SEA_RINGS[k], SEA_RINGS[k + 1], colour(SEA_LIGHT, 1, 0));
        }
        for (int set = 0; set < FALLS.length; set++) {
            for (double[] f : FALLS[set]) {
                fallLight(out, ox + (float) f[0], oy, oz + (float) f[1], f[3] + 0.75, f[2], colour(FALL_LIGHT, 1, set));
            }
        }
    }

    private static final double SPARES = 12;
    private static final double SPARES_OVER = 4;

    private static void curtain(Sink out, float ox, float oy, float oz, double r, double high, boolean outside) {
        float top = oy + (float) high;
        for (int i = 0; i < SIDES; i++) {
            float x0 = ox + COS[i] * (float) r;
            float z0 = oz + SIN[i] * (float) r;
            float x1 = ox + COS[i + 1] * (float) r;
            float z1 = oz + SIN[i + 1] * (float) r;
            int c0 = left(x0, z0, outside);
            int c1 = left(x1, z1, outside);
            if ((c0 & 0xFF0000) == 0 && (c1 & 0xFF0000) == 0) continue;
            float u0 = (float) i / SIDES;
            float u1 = (float) (i + 1) / SIDES;
            out.corner(x0, top, z0, u0, (float) high, c0);
            out.corner(x1, top, z1, u1, (float) high, c1);
            out.corner(x1, oy, z1, u1, 0, c1);
            out.corner(x0, oy, z0, u0, 0, c0);
        }
    }

    private static int left(float x, float z, boolean outside) {
        return colour(CURTAIN, outside ? (Math.hypot(x, z) - SPARES + SPARES_OVER) / SPARES_OVER : 1, 0);
    }

    private static final float SEA = -2.97f;
    private static final double[] SEA_RINGS = {28, 40, 56, 80, 109};
    private static final double[][][] FALLS = {
            {{-35.6, 64.3, 93, 3.1}, {46.4, 46.5, 111, 3.1}, {49, -41.3, 66, 3.1}, {-26.9, -66, 99, 3.1}, {-66.2, 13.1, 72, 3.1},
                    {34.8, 58, 78, 1.7}, {-62.6, 4.6, 56, 1.7}},
            {{26.8, -66.1, 79, 3.1}, {-48.9, -41.5, 113, 3.1}, {-42, 46.5, 68, 3.1}, {35.7, 64.3, 86, 3.1}, {66.2, 13.1, 106, 3.1},
                    {60.3, 15.5, 116, 1.7}, {-49, 39.4, 101, 1.7}}};

    private static void fallLight(Sink out, float x, float oy, float z, double r, double top, int c) {
        int sides = 20;
        for (int i = 0; i < sides; i++) {
            double a0 = 2 * Math.PI * i / sides;
            double a1 = 2 * Math.PI * (i + 1) / sides;
            float x0 = x + (float) (Math.cos(a0) * r);
            float z0 = z + (float) (Math.sin(a0) * r);
            float x1 = x + (float) (Math.cos(a1) * r);
            float z1 = z + (float) (Math.sin(a1) * r);
            float u0 = (float) (a0 * r);
            float u1 = (float) (a1 * r);
            float high = (float) top - SEA;
            out.corner(x0, oy + (float) top, z0, u0, high, c);
            out.corner(x1, oy + (float) top, z1, u1, high, c);
            out.corner(x1, oy + SEA, z1, u1, 0, c);
            out.corner(x0, oy + SEA, z0, u0, 0, c);
        }
    }

    public static void line(Sink out, float ox, float oy, float oz, double r) {
        upright(out, ox, oy, oz, r - 0.05, LINE_HIGH, colour(BASE_LINE, 1, 0));
    }

    private static void flat(Sink out, float ox, float y, float oz, double in, double far, int c) {
        for (int i = 0; i < SIDES; i++) {
            float c0 = COS[i];
            float s0 = SIN[i];
            float c1 = COS[i + 1];
            float s1 = SIN[i + 1];
            out.corner(ox + c0 * (float) in, y, oz + s0 * (float) in, 0, 0, c);
            out.corner(ox + c1 * (float) in, y, oz + s1 * (float) in, 0, 0, c);
            out.corner(ox + c1 * (float) far, y, oz + s1 * (float) far, 0, 0, c);
            out.corner(ox + c0 * (float) far, y, oz + s0 * (float) far, 0, 0, c);
        }
    }

    private static void upright(Sink out, float ox, float oy, float oz, double r, double high, int c) {
        float top = oy + (float) high;
        for (int i = 0; i < SIDES; i++) {
            float x0 = ox + COS[i] * (float) r;
            float z0 = oz + SIN[i] * (float) r;
            float x1 = ox + COS[i + 1] * (float) r;
            float z1 = oz + SIN[i + 1] * (float) r;
            float u0 = (float) i / SIDES;
            float u1 = (float) (i + 1) / SIDES;
            out.corner(x0, top, z0, u0, (float) high, c);
            out.corner(x1, top, z1, u1, (float) high, c);
            out.corner(x1, oy, z1, u1, 0, c);
            out.corner(x0, oy, z0, u0, 0, c);
        }
    }

    public static void haze(Sink out, float x, float y, float z, float size, double strength) {
        float w = 14;
        float h = 13;
        float wide = w * size;
        float high = h * size;
        double len = Math.max(1e-3, Math.hypot(x, z));
        float rx = (float) (-z / len) * wide / 2;
        float rz = (float) (x / len) * wide / 2;
        float bx = (float) (x / len) * wide * 0.12f;
        float bz = (float) (z / len) * wide * 0.12f;
        int c = colour(HAZE, strength, 0);
        out.corner(x + bx - rx, y + high, z + bz - rz, -w / 2, h, c);
        out.corner(x + bx + rx, y + high, z + bz + rz, w / 2, h, c);
        out.corner(x + bx + rx, y, z + bz + rz, w / 2, 0, c);
        out.corner(x + bx - rx, y, z + bz - rz, -w / 2, 0, c);
    }

    private record Sprite(float x, float y, float z, float size, float u0, float v0, float u1, float v1, double alpha, double value,
            float far) {
    }

    public static void flakes(Sink out, float ox, float oy, float oz, double r, double frame, float[] right, float[] up) {
        List<Sprite> list = new ArrayList<>();
        double cy = Math.sqrt(0.5);
        double unit = r / UNITS;
        for (int i = 0; i < FLAKES; i++) {
            double life = FLAKE_LIFE + FLAKE_LIFE_RAND * hash(i * 13 + 1);
            double run = frame / life + hash(i * 13 + 2);
            long cycle = (long) Math.floor(run);
            double u = run - cycle;
            double age = u * life;
            int seed = (int) (cycle * 7919 + i * 104729L);
            double[] d = way(seed + 3);
            double rr = FLAKE_RADIUS * Math.cbrt(hash(seed + 5));
            double px = d[0] * rr;
            double py = d[1] * rr + FLAKE_UP;
            double pz = d[2] * rr;
            double len = Math.sqrt(px * px + py * py + pz * pz);
            double keep = 1 - hash(seed + 6);
            double travel = (1 - Math.pow(FLAKE_AIR, age)) / (1 - FLAKE_AIR) * keep;
            px += px / len * FLAKE_OUT * travel;
            py += (py / len * FLAKE_OUT + cy * FLAKE_CARRY) * travel;
            pz += (pz / len * FLAKE_OUT + cy * FLAKE_CARRY) * travel;
            float x = ox + (float) (px * unit);
            float y = oy + (float) (py * unit);
            float z = oz + (float) (pz * unit);
            float far = x * x + y * y + z * z;
            double size = Math.round(swell(u) * (1 - 0.6 * hash(seed + 8)) * FLAKE_SIZE * unit * 16) / 16.0;
            if (py < 0.1 || far < 9 || size < 0.12) continue;
            int f = (int) Math.floor(age / FLAKE_FRAME) % 16;
            float u0 = (FLAKE_X + f % 8 * FLAKE_PX) / ATLAS;
            float v0 = (FLAKE_Y + f / 8 * FLAKE_PX) / ATLAS;
            float s = FLAKE_PX / ATLAS;
            list.add(
                    new Sprite(x, y, z, (float) size, u0, v0, u0 + s, v0 + s, u < 0.16 ? u / 0.16 : u < 0.69 ? 1 : (1 - u) / 0.31, u, far));
        }
        draw(out, list, right, up, FLAKE, 1);
    }

    private static double swell(double age) {
        double[] at = {0, 0.14, 0.28, 0.39, 0.66, 0.81, 1};
        double[] v = {0.2, 0.69, 0.88, 1.07, 0.92, 0.5, 0};
        for (int j = 1; j < at.length; j++) {
            if (age <= at[j]) return v[j - 1] + (v[j] - v[j - 1]) * (age - at[j - 1]) / (at[j] - at[j - 1]);
        }
        return 0;
    }

    public static void sparks(Sink out, float ox, float oy, float oz, double r, double frame, float[] right, float[] up, boolean glow) {
        List<Sprite> list = new ArrayList<>();
        double h3 = SPARK_HOLLOW * SPARK_HOLLOW * SPARK_HOLLOW;
        double unit = r / UNITS;
        for (int i = 0; i < SPARKS; i++) {
            double run = frame / SPARK_LIFE + hash(i * 17 + 5);
            long cycle = (long) Math.floor(run);
            double u = run - cycle;
            int seed = (int) (cycle * 6271 + i * 15485863L);
            double[] d = way(seed + 1);
            double rr = SPARK_RADIUS * Math.cbrt(h3 + (1 - h3) * hash(seed + 3));
            double py = d[1] * rr + SPARK_UP;
            double size = SPARK_SIZE * unit * (u < 0.5 ? 1 : (1 - u) * 2);
            if (py < 0.1 || size < 0.03) continue;
            float x = ox + (float) (d[0] * rr * unit);
            float y = oy + (float) (py * unit);
            float z = oz + (float) (d[2] * rr * unit);
            if (x * x + y * y + z * z < SPARK_NEAR) continue;
            float u0 = DOT_X / ATLAS;
            float v0 = DOT_Y / ATLAS;
            float s = 4 / ATLAS;
            list.add(new Sprite(x, y, z, (float) size, u0, v0, u0 + s, v0 + s, u, u, x * x + y * y + z * z));
        }
        draw(out, list, right, up, glow ? SPARK_GLOW : SPARK, glow ? (float) SPARK_HALO : 1);
    }

    static final int SWIRL_COUNT = 240;
    static final double SWIRL_RISE = 170;
    static final double SWIRL_HIGH = 8.5;
    static final double SWIRL_WIDE = 2.7;

    public static void swirl(Sink out, float x, float y, float z, float size, double frame, float[] right, float[] up) {
        List<Sprite> list = new ArrayList<>();
        for (int i = 0; i < SWIRL_COUNT; i++) {
            double run = frame / SWIRL_RISE + hash(i * 31 + 7);
            long cycle = (long) Math.floor(run);
            double p = run - cycle;
            int seed = (int) (cycle * 5113 + i * 92821L);
            double turn = Math.PI * (i % 2) + p * 7.5 - frame * 0.012;
            double wide = SWIRL_WIDE * (0.75 + 0.55 * Math.sin(p * 5 + i % 2)) + (hash(seed) - 0.5) * 1.1;
            double px = Math.cos(turn) * wide + (hash(seed + 1) - 0.5) * 0.7;
            double pz = Math.sin(turn) * wide + (hash(seed + 2) - 0.5) * 0.7;
            double py = p * SWIRL_HIGH + (hash(seed + 3) - 0.5) * 0.9;
            double pixels = hash(seed + 4) < 0.3 ? 2 : 1;
            double fade = Math.min(1, Math.min(p * 6, (1 - p) * 4));
            if (py < 0.05 || hash((int) (frame / 5) * 131 + i) < 0.18) continue;
            float sx = x + (float) (px * size);
            float sy = y + (float) (py * size);
            float sz = z + (float) (pz * size);
            if (sx * sx + sy * sy + sz * sz < SPARK_NEAR) continue;
            list.add(new Sprite(sx, sy, sz, (float) (pixels / 16), 0, 0, 1, 1, fade, hash(seed + 5), sx * sx + sy * sy + sz * sz));
        }
        draw(out, list, right, up, SWIRL, 1);
    }

    private static void draw(Sink out, List<Sprite> list, float[] right, float[] up, int part, float grow) {
        list.sort((p, q) -> Float.compare(q.far, p.far));
        for (Sprite s : list) {
            float h = s.size / 2 * grow;
            int c = colour(part, s.alpha, s.value);
            boolean whole = part == SPARK_GLOW;
            float u0 = whole ? 0 : s.u0;
            float v0 = whole ? 0 : s.v0;
            float u1 = whole ? 1 : s.u1;
            float v1 = whole ? 1 : s.v1;
            corner(out, s, right, up, -h, h, u0, v0, c);
            corner(out, s, right, up, h, h, u1, v0, c);
            corner(out, s, right, up, h, -h, u1, v1, c);
            corner(out, s, right, up, -h, -h, u0, v1, c);
        }
    }

    private static void corner(Sink out, Sprite s, float[] right, float[] up, float a, float b, float u, float v, int c) {
        out.corner(s.x + right[0] * a + up[0] * b, s.y + right[1] * a + up[1] * b, s.z + right[2] * a + up[2] * b, u, v, c);
    }

    private static double[] way(int seed) {
        double th = 2 * Math.PI * hash(seed);
        double cz = 2 * hash(seed + 1) - 1;
        double flat = Math.sqrt(1 - cz * cz);
        return new double[]{Math.cos(th) * flat, cz, Math.sin(th) * flat};
    }

    private static double hash(int i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }
}
