package dev.raiddenplus.arena;

import dev.raiddenplus.battleanim.Motion;

import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * The Dynamax sequence's own effects, in a blocky Minecraft style using TransformStreaks' pixel-art atlas (the GRID, PUFF, BEAM and
 * RING cells are drawn here), translucent and full bright. Plain Java with no Minecraft types. Every light is made of square texels in
 * hard-edged rings whose size and strength step in quarters like particle frames. The Dynamax ball itself has its own look
 * (battleanim.GiantBall).
 * <p>Quads go out through TransformStreaks.Sink in world blocks (arena.ArenaFx); eye, eyeRight and eyeUp turn the square sprites to
 * face the camera.
 * <ul>
 * <li>beam: the recall beam, a ribbon of square chunks from the ball in the hand that reaches the Pokémon and then draws back, with
 *     blocky lights at its ends and on the Pokémon as it goes in.</li>
 * <li>burst: the ball landing: a flash, a ring running out over the ground, a red cloud of blocky puffs rolling out and up, dust at the
 *     feet and square sparks thrown out.</li>
 * <li>pulse: a smaller burst of red puffs and sparks at the feet for each growth step.</li>
 * </ul>
 */
public final class DynamaxFx {
    /** The GRID cell's panel, CAGE_PX texels square: a solid pink line texel on each edge, a translucent glow strip inside it and a
     *  translucent pink fill. */
    static final int CAGE_PX = 10;
    static final int LINE = 0xFFFF9AD8, LINE_GLOW = 0x80FF6FC0, TINT_FILL = 0xA0FF8AD0;
    /** Colours: the dust, the burst's light and core, the recall light rings, the cloud shades and the sparks. */
    static final int DUST = 0xFFB9A58E;
    /** The burst's light and core. */
    static final int FLASH = 0xFFFF6A9A, FLASH_CORE = 0xFFFFF0F6;
    static final int[] FLASH_RINGS = {0xF2FFF0F6, 0xD9FF9EC0, 0xA6FF6A9A, 0x6BFF6A9A, 0x33E8466E};
    static final int[] RECALL_RINGS = {0xFFFFFFFF, 0xBFCFF4FF, 0x80CFF4FF, 0x40CFF4FF};
    static final int[] CLOUD = {0xFFB8203A, 0xFFD8405A, 0xFF8E1630, 0xFFE8607A};
    static final int[] SPARKS = {0xFFFFFFFF, 0xFFFFB8E6, 0xFFFF6FC0, 0xFFFFE0F4};

    private DynamaxFx() {
    }

    /**
     * A blocky halo facing the camera, the way Minecraft's particle art draws a light: 2n x 2n square texels px across in hard-edged
     * chamfered rings, rings[0] from hole texels out to rings[last] at the edge, each with its own colour and alpha, and nothing inside
     * hole. Drawn as runs of SOLID quads, one per row per ring crossed.
     */
    static void pixelHalo(TransformStreaks.Sink out, double[] at, double px, int n, int hole, int[] rings, double[] eyeRight, double[] eyeUp) {
        if (px <= 0) return;
        float[] uv = TransformStreaks.cellUv(TransformStreaks.SOLID);
        float[] uvs = {uv[0], uv[3], uv[2], uv[3], uv[2], uv[1], uv[0], uv[1]};
        for (int y = -n; y < n; y++) {
            int runFrom = -n, runRing = ring(-n, y, n, hole, rings.length);
            for (int x = -n + 1; x <= n; x++) {
                int k = x < n ? ring(x, y, n, hole, rings.length) : -2;
                if (k == runRing) continue;
                if (runRing >= 0) {
                    double[] l = mul(eyeRight, runFrom * px), r = mul(eyeRight, x * px), d = mul(eyeUp, y * px), u = mul(eyeUp, (y + 1) * px);
                    out.quad(concat(add(at, add(l, d)), add(at, add(r, d)), add(at, add(r, u)), add(at, add(l, u))), uvs, rings[runRing]);
                }
                runFrom = x;
                runRing = k;
            }
        }
    }

    /** The halo's ring for texel (x, y) (its lower left corner, from the centre), or -1 outside it or in its hole. */
    private static int ring(int x, int y, int n, int hole, int rings) {
        double dx = Math.abs(x + 0.5), dy = Math.abs(y + 0.5), m = Math.max(Math.max(dx, dy), (dx + dy) * 0.7);
        if (m < hole || m >= n) return -1;
        return Math.min(rings - 1, (int) Math.floor((m - hole) / (n - hole) * rings));
    }

    // ---------------------------------------------------------------- the recall beam

    /** The recall beam from the ball at from to the Pokémon's centre at to. reach (0 to 1) is how far its head has gone, tail (0 to 1)
     *  how far it has drawn back from the Pokémon, width its width in blocks, light (0 to 1) the light on the Pokémon as it goes in, and
     *  size the Pokémon's size. */
    public static void beam(TransformStreaks.Sink out, double[] from, double[] to, double reach, double tail, double width, double light, double size, double t,
                            double[] eye, double[] eyeRight, double[] eyeUp) {
        double[] d = sub(to, from);
        double len = len(d);
        if (len < 1e-3) return;
        double[] dir = mul(d, 1 / len);
        // the ribbon: square chunks along it from the hand to its head, with the tail drawing in from the Pokémon's end
        double hs = Math.max(0, Math.min(1, reach)) * len, ts = Math.max(0, Math.min(1, 1 - tail)) * len;
        double end = Math.min(hs, ts);
        if (end > 1e-3) {
            float[] uv = TransformStreaks.cellUv(TransformStreaks.BEAM);
            int k = (int) Math.ceil(end / width);
            for (int i = 0; i < k; i++) {
                double a = i * width, b = Math.min(end, (i + 1) * width);
                double[] pa = add(from, mul(dir, a)), pb = add(from, mul(dir, b));
                double[] side = side(dir, sub(eye, pa), eyeRight);
                double half = width / 2;
                int shimmer = (int) Math.floor(t * 18 + i) % 4 == 0 ? 0xFFFFFFFF : 0xFFE8FAFF;
                out.quad(concat(sub(pa, mul(side, half)), add(pa, mul(side, half)), add(pb, mul(side, half)), sub(pb, mul(side, half))),
                        new float[]{uv[0], uv[1], uv[0], uv[3], uv[2], uv[3], uv[2], uv[1]}, TransformStreaks.alpha(shimmer, 0.62));
            }
            // a light at its head, 16 texels across
            pixelHalo(out, add(from, mul(dir, end)), width * 2.6 / 8, 8, 0, rings(RECALL_RINGS, 0.7), eyeRight, eyeUp);
        }
        pixelHalo(out, from, width * 2.0 / 8, 8, 0, rings(RECALL_RINGS, 0.55 * quarter(Math.min(1, reach * 3))), eyeRight, eyeUp);
        if (light > 0.01) {
            double lit = quarter(light);
            pixelHalo(out, to, Math.max(0.4, size * 0.75) * (0.6 + 0.4 * lit) / 8, 8, 0, rings(RECALL_RINGS, 0.75 * lit), eyeRight, eyeUp);
            sprite(out, TransformStreaks.CORE, to, Math.max(0.15, size * 0.22) * lit, TransformStreaks.alpha(0xFFFFFFFF, 0.9 * lit), eyeRight, eyeUp);
        }
    }

    // ---------------------------------------------------------------- the burst and the growth steps

    /** How long the burst's and the pulses' pieces last, in seconds. */
    public static final double BURST_LIFE = 1.9, PULSE_LIFE = 0.9;

    /** How far the burst's cloud reaches out from the feet and up, in blocks, for a Pokémon that ends size blocks tall (ArenaVfx). */
    public static double burstOut(double size) {
        return 1.4 + 0.55 * size;
    }

    public static double burstUp(double size) {
        return 1.2 + 0.7 * size;
    }

    /** The ball's burst at the Pokémon's feet (at, on the ground), since seconds ago, for a Pokémon that ends size blocks tall. */
    public static void burst(TransformStreaks.Sink out, double[] at, double size, double since, long seed, double[] eye, double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > BURST_LIFE) return;
        double s = Math.max(1, size);
        double[] mid = add(at, new double[]{0, 0.35 * s, 0});
        // the atlas's GLOW and CORE cells, swelling fast and fading over the next half second
        double swell = smooth(since / 0.14), fade = 1 - smooth((since - 0.12) / 0.6);
        if (fade > 0) {
            sprite(out, TransformStreaks.GLOW, mid, (0.9 + 1.4 * swell) * 0.75 * s, TransformStreaks.alpha(FLASH, 0.85 * fade), eyeRight, eyeUp);
            sprite(out, TransformStreaks.CORE, mid, (0.25 + 0.4 * swell) * 0.6 * s, TransformStreaks.alpha(FLASH_CORE, 0.95 * fade), eyeRight, eyeUp);
        }
        // the ring over the ground
        double ring = since / 0.55;
        if (ring < 1) {
            double rr = (0.4 + burstOut(size) * smooth(ring)), y = at[1] + 0.06;
            float[] uv = TransformStreaks.cellUv(TransformStreaks.RING);
            out.quad(new double[]{at[0] - rr, y, at[2] - rr, at[0] + rr, y, at[2] - rr, at[0] + rr, y, at[2] + rr, at[0] - rr, y, at[2] + rr},
                    new float[]{uv[0], uv[1], uv[2], uv[1], uv[2], uv[3], uv[0], uv[3]}, TransformStreaks.alpha(0xFFFF8AB4, 0.7 * (1 - ring)));
        }
        clouds(out, at, size, since, BURST_LIFE, 22, burstOut(size), seed, eyeRight, eyeUp);
        dust(out, at, size, since, seed, eyeRight, eyeUp);
        sparks(out, mid, size, since, 0.7, 30, seed, eyeRight, eyeUp);
    }

    /** A growth step's pulse at the feet (on the ground), since seconds ago. */
    public static void pulse(TransformStreaks.Sink out, double[] at, double size, double since, long seed, double[] eye, double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > PULSE_LIFE) return;
        clouds(out, at, size, since, PULSE_LIFE, 12, burstOut(size) * 0.75, seed + 17, eyeRight, eyeUp);
        sparks(out, add(at, new double[]{0, 0.5 * Math.max(1, size), 0}), size, since, 0.5, 14, seed + 5, eyeRight, eyeUp);
    }

    // ---------------------------------------------------------------- the Dynamax end (DynamaxShrinkClient)

    /** How long the Dynamax end's pieces last, in seconds. */
    public static final double SHRINK_LIFE = 2.0;

    /**
     * The Dynamax end, as Sword's: the giant's red energy flares and bursts off its whole body in red clouds that blow out and up and
     * fade while it shrinks, then a shine as it is its normal size again. at: its feet; giant, own: its height before and after, in
     * blocks; since: seconds from the shrink's start; shrink: the shrink's length in seconds.
     */
    public static void shrink(TransformStreaks.Sink out, double[] at, double giant, double own, double since, double shrink, long seed, double[] eye,
                              double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > SHRINK_LIFE) return;
        double g = Math.max(1, giant), o = Math.max(0.4, own);
        double u = Math.min(1, since / Math.max(0.1, shrink)), h = g + (o - g) * smooth(u);
        // the red light over its body: up at once, fading out as it shrinks (in the world, never over the screen)
        double light = smooth(since / 0.1) * (1 - smooth((since - 0.1) / (shrink * 0.85)));
        if (light > 0.01) {
            double[] mid = add(at, new double[]{0, 0.5 * h, 0});
            sprite(out, TransformStreaks.GLOW, mid, (0.55 * h + 0.6) * quarterStep(light), TransformStreaks.alpha(FLASH, 0.6 * light), eyeRight, eyeUp);
            sprite(out, TransformStreaks.CORE, mid, (0.18 * h + 0.3) * quarterStep(light), TransformStreaks.alpha(FLASH_CORE, 0.5 * light), eyeRight, eyeUp);
        }
        // the energy and clouds bursting off it: puffs from all up its body (as tall as it was), blown out and up, a step smaller each
        // fifth of their life
        int n = 30;
        double life = 1.6;
        if (since < life) {
            for (int k = 0; k < n; k++) {
                double share = hash(seed + 21, k), az = 2 * Math.PI * (k + 0.5 * hash(seed + 22, k)) / n;
                double r0 = g * 0.22 * (1 - 0.45 * share), push = smooth(Math.min(1, since / (life * 0.6)));
                double dist = r0 + (0.18 * g + 1.2) * (0.6 + 0.6 * hash(seed + 23, k)) * push;
                double[] p = {at[0] + Math.cos(az) * dist, at[1] + g * (0.05 + 0.9 * share) + (0.1 * g + 0.8) * since, at[2] + Math.sin(az) * dist};
                double left = 1 - since / life;
                double half = (0.35 + 0.35 * hash(seed + 24, k)) * (0.45 + 0.1 * g) * Math.ceil(left * 5) / 5;
                sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(CLOUD[k % CLOUD.length], 0.8 * Math.min(1, left * 2.5)), eyeRight, eyeUp);
            }
        }
        sparks(out, add(at, new double[]{0, 0.45 * g, 0}), Math.min(6, g * 0.4), since, 0.8, 26, seed + 25, eyeRight, eyeUp);
        // its normal size again: a shine on it and a small puff of red at its feet
        double s = since - shrink;
        if (s > -0.08) {
            double[] mid = add(at, new double[]{0, 0.5 * o, 0});
            double swell = smooth((s + 0.08) / 0.16), fade = 1 - smooth((s - 0.05) / 0.45);
            if (fade > 0) {
                sprite(out, TransformStreaks.GLOW, mid, (0.6 + 0.9 * swell) * Math.max(1, o), TransformStreaks.alpha(0xFFFFFFFF, 0.75 * fade), eyeRight, eyeUp);
                sprite(out, TransformStreaks.CORE, mid, (0.2 + 0.3 * swell) * Math.max(1, o), TransformStreaks.alpha(FLASH_CORE, 0.9 * fade), eyeRight, eyeUp);
            }
            if (s >= 0) clouds(out, at, o, s, PULSE_LIFE, 12, burstOut(o) * 0.6, seed + 26, eyeRight, eyeUp);
        }
    }

    /** x (0 to 1) stepped up in quarters, as the burst's lights step. */
    private static double quarterStep(double x) {
        return 0.25 + 0.75 * Math.ceil(Math.max(0, Math.min(1, x)) * 4) / 4;
    }

    /** Blocky red puffs rolling out from the feet and up, a step smaller each fifth of their life. */
    private static void clouds(TransformStreaks.Sink out, double[] at, double size, double since, double life, int n, double reach, long seed, double[] eyeRight, double[] eyeUp) {
        double s = Math.max(1, size);
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * (k + 0.4 * hash(seed, k)) / n, own = 0.75 + 0.5 * hash(seed + 1, k);
            double u = smooth(Math.min(1, since / (life * 0.55)));
            double dist = reach * own * (0.25 + 0.75 * u);
            double up = (0.15 + 0.6 * hash(seed + 2, k)) * s * (0.3 + 0.7 * u) + 0.25 * since;
            double[] p = {at[0] + Math.cos(az) * dist, at[1] + up, at[2] + Math.sin(az) * dist};
            double left = 1 - since / life;
            if (left <= 0) continue;
            double steps = Math.ceil(left * 5) / 5;
            double half = (0.35 + 0.35 * hash(seed + 3, k)) * (0.55 + 0.45 * s) * steps;
            sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(CLOUD[k % CLOUD.length], 0.78 * Math.min(1, left * 2.5)), eyeRight, eyeUp);
        }
    }

    /** Dust kicked up round the feet as the Pokémon comes out. */
    private static void dust(TransformStreaks.Sink out, double[] at, double size, double since, long seed, double[] eyeRight, double[] eyeUp) {
        double s = Math.max(1, size), life = 1.2;
        if (since > life) return;
        for (int k = 0; k < 10; k++) {
            double az = 2 * Math.PI * (k + 0.5 * hash(seed + 9, k)) / 10, d = (0.5 + 0.35 * s) * (0.5 + 0.8 * smooth(since / 0.5));
            double[] p = {at[0] + Math.cos(az) * d, at[1] + 0.15 + 0.4 * since, at[2] + Math.sin(az) * d};
            double half = (0.25 + 0.2 * hash(seed + 10, k)) * (0.6 + 0.4 * s) * Math.ceil((1 - since / life) * 4) / 4;
            sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(DUST, 0.65 * (1 - since / life)), eyeRight, eyeUp);
        }
    }

    /** Square sparks thrown out from at, falling a little, a step smaller each third of their life. */
    private static void sparks(TransformStreaks.Sink out, double[] at, double size, double since, double life, int n, long seed, double[] eyeRight, double[] eyeUp) {
        if (since > life) return;
        double s = Math.max(1, size);
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * hash(seed + 4, k), el = Math.asin(2 * hash(seed + 5, k) - 1) * 0.8;
            double speed = (2.2 + 2.0 * hash(seed + 6, k)) * (0.6 + 0.4 * s);
            double d = speed * since * (1 - 0.35 * since / life);
            double[] p = {at[0] + Math.cos(el) * Math.cos(az) * d, at[1] + Math.sin(el) * d - 1.5 * since * since, at[2] + Math.cos(el) * Math.sin(az) * d};
            double half = 0.06 * (0.7 + 0.3 * s) * (3 - Math.floor(since / life * 3)) / 3;
            sprite(out, TransformStreaks.SOLID, p, half, TransformStreaks.alpha(SPARKS[k % SPARKS.length], 0.9), eyeRight, eyeUp);
        }
    }

    // ---------------------------------------------------------------- the Pokémon's size and the ball's way (DynamaxShow)

    /** The ball's flight time from the hands to the Pokémon's spot (s), and how high its arc goes above the higher end (blocks). */
    public static final double FLIGHT = 1.44, APEX = 3.4;
    /** Timing from Sword's ball sequence (eg_ball01, 60 frames a second), so the sounds line up: the ball lands FLIGHT after the throw
     *  (frames 260 to 346), rests on its spot for SIT and bursts (408), and the giant comes out of the red cloud EMERGE after the burst
     *  (488). TO_BURST is from the release to the burst. */
    public static final double SIT = 1.03, EMERGE = 1.05, TO_BURST = FLIGHT + SIT;
    /** Seconds after the burst: out at FIRST times its size over APPEAR (with a slight OVERSHOOT), the two growth steps' starts, each
     *  step's swell and settle, settled (handed back to Mega Showdown), and the sequence's end. */
    public static final double APPEAR = 0.28, STEP1 = 0.70, STEP2 = 1.35, SWELL = 0.2, SETTLE = 0.22, SETTLED = 1.85, AFTER = 2.45;
    public static final double FIRST = 2.0, OVERSHOOT = 0.06;

    /** The sizes it comes out at, relative to its own: FIRST, then two equal steps up to ratio (Mega Showdown's Dynamax size over its
     *  own; 4.0 gives 2.00, 2.83, 4.00). Fewer when ratio isn't bigger than FIRST. Returns {first, second, last}. */
    public static double[] steps(double ratio) {
        double first = Math.min(FIRST, ratio), second = ratio > FIRST ? FIRST * Math.sqrt(ratio / FIRST) : ratio;
        return new double[]{first, second, ratio};
    }

    /** Its drawn size relative to its own a seconds after the burst (0 before it). */
    public static double outSize(double a, double ratio) {
        if (a < 0) return 0;
        double[] s = steps(ratio);
        double v = s[0] * Motion.curve(a, 0, 0.15, APPEAR * 0.7, 1 + OVERSHOOT, APPEAR, 1);
        if (ratio > FIRST) {
            v += (s[1] - s[0]) * step(a - STEP1);
            v += (s[2] - s[1]) * step(a - STEP2);
        }
        return v;
    }

    /** Its drawn size relative to its own during the recall: full until the beam reaches it, then shrinking to nothing at the catch. */
    public static double recallSize(double u, double reach, double caught) {
        if (u < reach) return 1;
        if (u >= caught) return 0;
        double k = (u - reach) / (caught - reach);
        return Math.max(0, 1 - k * k * (3 - 2 * k));
    }

    /** A growth step's progress u seconds in: a quick swell past it and a settle back. */
    static double step(double u) {
        if (u <= 0) return 0;
        return Motion.curve(u, 0, 0, SWELL, 1 + OVERSHOOT / 0.4, SWELL + SETTLE, 1);
    }

    /** The ball on its arc u of the way (0 to 1) from a to b: even across, a parabola APEX above the higher end and down onto b. */
    public static double[] arc(double[] a, double[] b, double u) {
        double top = Math.max(a[1], b[1]) + APEX, dy = b[1] - a[1];
        // the peak of a + dy u + k u (1 - u) is a + (dy + k)^2 / (4 k); find k by bisection
        double lo = Math.abs(dy) + 1e-3, hi = 200;
        for (int i = 0; i < 60; i++) {
            double k = (lo + hi) / 2, peak = a[1] + (dy + k) * (dy + k) / (4 * k);
            if (peak > top) hi = k;
            else lo = k;
        }
        double k = (lo + hi) / 2;
        return new double[]{a[0] + (b[0] - a[0]) * u, a[1] + dy * u + k * u * (1 - u), a[2] + (b[2] - a[2]) * u};
    }

    // ---------------------------------------------------------------- the cells (TransformStreaks.atlas draws them)

    /** A pixel of one of the Dynamax cells (ARGB; white or grey where the colour comes from the quad). */
    static int pixel(int cell, int x, int y) {
        int n = TransformStreaks.CELL;
        switch (cell) {
            case TransformStreaks.GRID: {
                // a cage panel, CAGE_PX texels square in the cell's corner: a solid line texel on each edge, a glow strip inside it, and
                // a flat translucent fill
                int m = CAGE_PX;
                if (x >= m || y >= m) return 0;
                int k = Math.min(Math.min(x, m - 1 - x), Math.min(y, m - 1 - y));
                if (k == 0) return LINE;
                if (k == 1) return LINE_GLOW;
                return TINT_FILL;
            }
            case TransformStreaks.PUFF: {
                // a blocky round puff: lumpy rim, darker underside, lighter top
                double u = x - 7.5, v = y - 7.5, r = Math.sqrt(u * u + v * v);
                double lump = 6.6 + 0.9 * Math.sin(Math.atan2(v, u) * 5 + 1.3);
                if (r > lump) return 0;
                int g = v < -2 ? 0xFF : v < 2 ? 0xE6 : 0xC8;
                if (r > lump - 1.2) g = Math.min(g, 0xB4);
                return 0xFF000000 | g << 16 | g << 8 | g;
            }
            case TransformStreaks.BEAM: {
                // the beam's bands: pale cyan edge, paler, white core (3, 3, 4, 3, 3 rows)
                int band = y < 3 || y > 12 ? 0 : y < 6 || y > 9 ? 1 : 2;
                return 0xFF000000 | new int[]{0xA8E6FF, 0xDDF6FF, 0xFFFFFF}[band];
            }
            case TransformStreaks.RING: {
                double u = x - 7.5, v = y - 7.5, r = Math.sqrt(u * u + v * v);
                return r > 5.6 && r < 7.6 ? 0xFFFFFFFF : r > 4.6 && r <= 5.6 ? 0x80FFFFFF : 0;
            }
            default:
                return 0;
        }
    }

    // ---------------------------------------------------------------- small sums

    /** x (0 to 1) rounded up to the next quarter, so sizes and strengths step like particle frames. */
    static double quarter(double x) {
        return Math.ceil(Math.max(0, Math.min(1, x)) * 4 - 1e-9) / 4;
    }

    /** The rings with their alphas times a. */
    private static int[] rings(int[] rings, double a) {
        int[] out = new int[rings.length];
        for (int k = 0; k < rings.length; k++) out[k] = TransformStreaks.alpha(rings[k], a);
        return out;
    }

    private static void sprite(TransformStreaks.Sink out, int cell, double[] at, double half, int argb, double[] eyeRight, double[] eyeUp) {
        double[] x = mul(eyeRight, half), y = mul(eyeUp, half);
        float[] c = TransformStreaks.cellUv(cell);
        out.quad(concat(sub(sub(at, x), y), sub(add(at, x), y), add(add(at, x), y), add(sub(at, x), y)),
                new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb);
    }

    private static double[] side(double[] dir, double[] toEye, double[] fallback) {
        double[] s = cross(dir, toEye);
        double n = len(s);
        return n < 1e-6 ? fallback : mul(s, 1 / n);
    }

    static double hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] mul(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double len(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] concat(double[] a, double[] b, double[] c, double[] d) {
        return new double[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
    }
}
