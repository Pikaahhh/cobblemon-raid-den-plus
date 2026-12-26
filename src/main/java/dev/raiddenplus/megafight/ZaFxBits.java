package dev.raiddenplus.megafight;

import static dev.raiddenplus.megafight.ZaFxSim.add;
import static dev.raiddenplus.megafight.ZaFxSim.corners;
import static dev.raiddenplus.megafight.ZaFxSim.cross;
import static dev.raiddenplus.megafight.ZaFxSim.hash;
import static dev.raiddenplus.megafight.ZaFxSim.len;
import static dev.raiddenplus.megafight.ZaFxSim.mul;
import static dev.raiddenplus.megafight.ZaFxSim.norm;
import static dev.raiddenplus.megafight.ZaFxSim.sub;

/** The Mega fight's own Minecraft style effects. */
final class ZaFxBits {
    static final int[][] TYPE_RGB = {{0xE8E2CC, 0xFFFFFF}, {0xFF9A3C, 0xFFF0A0}, {0x9FD8FF, 0xFFFFFF}, {0xB04CE0, 0xF0A8FF},
            {0xC89A50, 0xF4DC98}, {0xB8A060, 0xEADCA8}, {0x9CC820, 0xE8FF88}, {0x7A58D0, 0xD0B4FF}, {0xA8B8CC, 0xFFFFFF},
            {0xFF6A1A, 0xFFE060}, {0x3A8CFF, 0xB8E8FF}, {0x58C838, 0xDCFF98}, {0xFFD820, 0xFFFFC8}, {0xFF5AA0, 0xFFC8E4},
            {0x80E0FF, 0xFFFFFF}, {0x6A5CFF, 0xC4BCFF}, {0xC8205A, 0xFF7AA8}, {0xFF8AD8, 0xFFE4F6}};
    static final String[] BEAM_TEX = {"flow", "flow", "flow", "flow", "flow", "flow", "flow", "flow", "flow", "fire", "water", "flow",
            "spark", "flow", "ice", "flow", "flow", "flow"};

    static final double BURST_LIFE = 0.5;
    static final double BURST_FLASH = 0.22;
    static final double BURST_FLASH_SIZE = 1.3;
    static final double BURST_BIG = 1.35;
    static final int BURST_SPARKS = 12;
    static final int BURST_SPARKS_BIG = 18;
    static final int BURST_CHUNKS = 7;
    static final double BURST_SPARK_SIZE = 0.38;
    static final double BURST_CHUNK_SIZE = 0.28;
    static final double BURST_SPEED = 8.0;
    static final double BURST_DRAG = 3.5;
    static final double BURST_GRAVITY = 9.0;
    static final String HIT_TEX = "rdp_hit";
    static final String SPARK_TEX = "rdp_spark";
    static final String CHUNK_TEX = "rdp_chunk";
    static final String SHIELD_TEX = "rdp_shield";
    static final int HIT_FRAMES = 4;
    static final int SPARK_FRAMES = 4;
    static final int CHUNK_FRAMES = 4;
    static final double TEXEL = FxScript.TEXEL;
    private static final int[] HIT_SIZES = {12, 16, 20, 24, 28, 32, 40, 48};
    private static final int[] BIT_SIZES = {3, 4, 5, 6, 8};
    private static final int BEAM_TEXELS = 32;
    private static final double BEAM_TILE = BEAM_TEXELS * TEXEL;
    private static final double TURN = Math.PI / 8;

    private static int cut(int[] sizes, double blocks) {
        int best = sizes[0];
        for (int n : sizes) {
            if (Math.abs(n - blocks / TEXEL) < Math.abs(best - blocks / TEXEL)) best = n;
        }
        return best;
    }

    private static void bit(String tex, int[] sizes, int f, int frames, double[] at, double blocks, double ang, int rgb, double alpha,
            ZaFxSim.Eye eye, ZaFxSim.Out out) {
        int n = cut(sizes, blocks);
        sprite(tex + "_" + n, f, frames, at, n * TEXEL / 2, Math.round(ang / TURN) * TURN, rgb, Math.ceil(alpha * 4) / 4, false, eye, out);
    }

    static final double BEAM_SEGMENT = 1.0;
    static final double BEAM_FLOW = 6.0;
    static final double BEAM_CORE = 0.4;
    static final double BEAM_GROW = 40.0;
    static final double BEAM_MIN_LIFE = 0.7;
    static final double BEAM_END = 0.25;
    static final double BEAM_SPRAY = 1.5;
    static final double BEAM_SPRAY_LIFE = 0.3;
    static final double BEAM_SPRAY_SIZE = 0.26;
    static final double BEAM_MOST = 40;

    static final int BUBBLE_AROUND = 10;
    static final int BUBBLE_UP = 6;
    static final double BUBBLE_POP = 0.12;
    static final double BUBBLE_SPIN = 0.6;
    static final double BUBBLE_END = 0.15;
    static final int BUBBLE_RGB = 0x5AC8FF;
    static final int BUBBLE_LIGHT = 0xD8F4FF;

    private ZaFxBits() {
    }

    static int typeRgb(int type, boolean light) {
        return TYPE_RGB[Math.floorMod(type, TYPE_RGB.length)][light ? 1 : 0];
    }

    static void burst(double[] at, int type, double k, boolean big, double since, long seed, ZaFxSim.Eye eye, ZaFxSim.Out out) {
        if (since < 0 || since > BURST_LIFE) return;
        int main = typeRgb(type, false);
        int light = typeRgb(type, true);
        double scale = Math.sqrt(k < 0.2 ? k : Math.max(0.5, k)) * (big ? BURST_BIG : 1);
        double near = nearFade(at, eye);
        if (near <= 0) return;
        if (since < BURST_FLASH) {
            int f = Math.min(HIT_FRAMES - 1, (int) Math.floor(since / BURST_FLASH * HIT_FRAMES));
            double size = BURST_FLASH_SIZE * scale;
            bit(HIT_TEX, HIT_SIZES, f, HIT_FRAMES, at, size * 1.3, Math.PI / 4 + seed % 4 * TURN, main, near, eye, out);
            bit(HIT_TEX, HIT_SIZES, f, HIT_FRAMES, at, size, seed % 3 * TURN, light, near, eye, out);
        }
        int sparks = big ? BURST_SPARKS_BIG : BURST_SPARKS;
        for (int i = 0; i < sparks + BURST_CHUNKS; i++) {
            boolean chunk = i >= sparks;
            long s = seed * 7717 + i;
            double life = BURST_LIFE * (0.6 + 0.4 * hash(s, 1, 0));
            if (since > life) continue;
            double ang = 2 * Math.PI * (i + hash(s, 2, 0) * 0.8) / (chunk ? BURST_CHUNKS : sparks);
            double depth = (hash(s, 3, 0) - 0.5) * 0.6;
            double[] dir = norm(add(add(mul(eye.right(), Math.cos(ang)), mul(eye.up(), Math.sin(ang) * 0.85 + 0.15)),
                    mul(norm(sub(at, eye.pos())), depth)));
            double v = BURST_SPEED * scale * (chunk ? 0.5 : 1) * (0.6 + 0.4 * hash(s, 4, 0));
            double travel = v * (1 - Math.exp(-BURST_DRAG * since)) / BURST_DRAG;
            double[] p = add(at, mul(dir, travel));
            p[1] -= 0.5 * BURST_GRAVITY * since * since * (chunk ? 1 : 0.4);
            double step = since / life;
            double grow = step < 0.4 ? 1 : step < 0.7 ? 0.75 : 0.5;
            double size = (chunk ? BURST_CHUNK_SIZE : BURST_SPARK_SIZE) * Math.sqrt(scale) * grow;
            int rgb = chunk ? main : i % 3 == 0 ? 0xFFFFFF : i % 3 == 1 ? light : main;
            int f = (int) Math.floor(hash(s, 5, 0) * (chunk ? CHUNK_FRAMES : SPARK_FRAMES));
            bit(chunk ? CHUNK_TEX : SPARK_TEX, BIT_SIZES, f, chunk ? CHUNK_FRAMES : SPARK_FRAMES, p, size, 0, rgb, near, eye, out);
        }
    }

    static void beam(double[] from, double[] to, int type, double width, double since, double life, long seed, ZaFxSim.Eye eye,
            ZaFxSim.Out out) {
        life = Math.max(BEAM_MIN_LIFE, life);
        if (since < 0 || since > life + BEAM_END) return;
        double[] d = sub(to, from);
        double full = Math.min(BEAM_MOST, len(d));
        if (full < 0.1) return;
        d = norm(d);
        double head = Math.min(full, BEAM_GROW * since);
        double tail = 0;
        double w = width;
        if (since > life) {
            double u = (since - life) / BEAM_END;
            tail = head * u;
            w = width * (u < 0.33 ? 1 : u < 0.66 ? 0.66 : 0.33);
        }
        int main = typeRgb(type, false);
        int light = typeRgb(type, true);
        String tex = "rdp_beam_" + BEAM_TEX[Math.floorMod(type, BEAM_TEX.length)] + "_" + BEAM_TEXELS;
        int wide = Math.max(2, Math.min(BEAM_TEXELS, (int) Math.round(w / TEXEL)));
        int core = Math.max(1, (int) Math.round(wide * BEAM_CORE));
        double hw = wide * TEXEL / 2;
        double flow = Math.floor(since * BEAM_FLOW / TEXEL) * TEXEL;
        head = Math.floor(head / TEXEL) * TEXEL;
        tail = Math.floor(tail / TEXEL) * TEXEL;
        for (double s = tail; s < head - 1e-3; s += BEAM_SEGMENT) {
            double e = Math.min(head, s + BEAM_SEGMENT);
            double[] a = add(from, mul(d, s));
            double[] b = add(from, mul(d, e));
            double near = nearFade(mul(add(a, b), 0.5), eye);
            if (near <= 0) continue;
            float u0 = (float) ((s - flow) / BEAM_TILE);
            float u1 = (float) ((e - flow) / BEAM_TILE);
            near = Math.ceil(near * 4) / 4;
            ribbon(tex, a, b, hw, u0, u1, (float) wide / BEAM_TEXELS, main, near, false, eye, out);
            ribbon(tex, a, b, core * TEXEL / 2, u0, u1, (float) core / BEAM_TEXELS, light, near * 0.5, true, eye, out);
        }
        int n = (int) Math.ceil((head - tail) * BEAM_SPRAY);
        double[] side = norm(cross(d, Math.abs(d[1]) < 0.9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0}));
        double[] up = cross(side, d);
        for (int i = 0; i < n; i++) {
            long s = seed * 4099 + i;
            double phase = hash(s, 1, 0);
            double cycle = since / BEAM_SPRAY_LIFE + phase;
            double age = cycle - Math.floor(cycle);
            long round = (long) Math.floor(cycle);
            double along = tail + (head - tail) * hash(s, 2, round);
            double ang = 2 * Math.PI * hash(s, 3, round);
            double r = hw * (1 + 1.6 * age);
            double[] p = add(add(from, mul(d, along + age * 0.6)), add(mul(side, Math.cos(ang) * r), mul(up, Math.sin(ang) * r)));
            double near = nearFade(p, eye);
            if (near <= 0) continue;
            bit(CHUNK_TEX, BIT_SIZES, (int) (hash(s, 4, round) * CHUNK_FRAMES), CHUNK_FRAMES, p,
                    BEAM_SPRAY_SIZE * (age < 0.5 ? 1 : 0.6) * Math.max(0.7, w), 0, i % 2 == 0 ? main : light, near, eye, out);
        }
        if (since <= life) {
            double[] h = add(from, mul(d, head));
            double near = nearFade(h, eye);
            if (near > 0) {
                int f = (int) Math.floor(since * 16) % 2;
                bit(HIT_TEX, HIT_SIZES, f, HIT_FRAMES, h, w * 1.7, since * 3, light, near, eye, out);
            }
        }
    }

    static void bubble(double[] centre, double radius, double since, double life, ZaFxSim.Eye eye, ZaFxSim.Out out) {
        if (since < 0 || since > life + BUBBLE_END) return;
        double r = radius * (since < BUBBLE_POP ? (since < BUBBLE_POP / 2 ? 0.5 : 0.8) : since > life ? 1.15 : 1);
        double near = nearFade(centre, eye);
        if (near <= 0) return;
        float alpha = (float) (since > life ? 0.5 * near : near);
        double turn = since * BUBBLE_SPIN;
        for (int j = 0; j < BUBBLE_UP; j++) {
            double p0 = -Math.PI / 2 + Math.PI * j / BUBBLE_UP;
            double p1 = -Math.PI / 2 + Math.PI * (j + 1) / BUBBLE_UP;
            for (int i = 0; i < BUBBLE_AROUND; i++) {
                double a0 = turn + 2 * Math.PI * i / BUBBLE_AROUND;
                double a1 = turn + 2 * Math.PI * (i + 1) / BUBBLE_AROUND;
                double[][] pts = {{a0, p0}, {a1, p0}, {a1, p1}, {a0, p1}};
                double[] q = new double[12];
                for (int k = 0; k < 4; k++) {
                    double rr = r * Math.cos(pts[k][1]);
                    q[k * 3] = centre[0] + Math.cos(pts[k][0]) * rr;
                    q[k * 3 + 1] = centre[1] + r * Math.sin(pts[k][1]);
                    q[k * 3 + 2] = centre[2] + Math.sin(pts[k][0]) * rr;
                }
                out.quad(SHIELD_TEX, false, q, new float[]{0, 1, 1, 1, 1, 0, 0, 0},
                        ZaFxSim.argb(rgb((i + j) % 3 == 0 ? BUBBLE_LIGHT : BUBBLE_RGB), alpha));
            }
        }
    }

    static void sprite(String tex, int f, int frames, double[] at, double half, double ang, int rgb, double alpha, boolean add,
            ZaFxSim.Eye eye, ZaFxSim.Out out) {
        if (half <= 0 || alpha <= ZaFxSim.MIN_ALPHA) return;
        double c = Math.cos(ang);
        double s = Math.sin(ang);
        double[] a = add(mul(eye.right(), c * half), mul(eye.up(), s * half));
        double[] b = add(mul(eye.right(), -s * half), mul(eye.up(), c * half));
        float u0 = f / (float) frames;
        float u1 = (f + 1) / (float) frames;
        out.quad(tex, add, corners(at, a, b), new float[]{u0, 1, u1, 1, u1, 0, u0, 0}, ZaFxSim.argb(rgb(rgb), (float) alpha));
    }

    static void ribbon(String tex, double[] a, double[] b, double half, float u0, float u1, float v1, int rgb, double alpha, boolean add,
            ZaFxSim.Eye eye, ZaFxSim.Out out) {
        double[] d = sub(b, a);
        double[] mid = mul(add(a, b), 0.5);
        double[] across = cross(d, sub(eye.pos(), mid));
        double n = len(across);
        if (n < 1e-6 || half <= 0) return;
        across = mul(across, half / n);
        double[] h = mul(d, 0.5);
        out.quad(tex, add, corners(mid, h, across), new float[]{u0, v1, u1, v1, u1, 0, u0, 0}, ZaFxSim.argb(rgb(rgb), (float) alpha));
    }

    static double nearFade(double[] at, ZaFxSim.Eye eye) {
        return Math.max(0, Math.min(1, (len(sub(at, eye.pos())) - ZaFxSim.NEAR_EYE) / ZaFxSim.NEAR_FADE));
    }

    static float[] rgb(int c) {
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }
}
