package dev.raiddenplus.arena;

import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * Effects for the Max raid capture, modelled on Sword and Shield's (compat.MaxCatchClient times them to the game's frames). They are
 * drawn in the same blocky style as DynamaxFx, from TransformStreaks' pixel-art atlas: square texels, stepped halos and a few flat bands
 * of light, all in the world. Plain Java with no Minecraft types; quads go out through TransformStreaks.Sink in world blocks.
 * <ul>
 * <li>energy: rings of pink pixels turning round the giant ball, a faint glow open in the middle so the ball always shows, and sparks
 *     coming off it.</li>
 * <li>ring: a hard-edged ring of pink texels running out and fading.</li>
 * <li>gather: square sparks drawn in from round the ball before it grows.</li>
 * <li>aura: red and pink puffs rising round the Dynamax ball, with sparks running up past it.</li>
 * <li>trail: streaks of light left behind the thrown ball.</li>
 * <li>flash: a light swelling and fading, for the ball opening and the last of the giant going in.</li>
 * <li>stream: the giant drawn in as ribbons of square red chunks running from all over it into the ball, with sparks.</li>
 * <li>core: the light gathering in the ball while it fills.</li>
 * <li>dust: grey puffs at the ball's foot as it lands and on each shake.</li>
 * <li>glint: the button's light before each shake and the result.</li>
 * <li>breakOut: the failure: the ball bursts in a flash and the red energy pours out and up.</li>
 * </ul>
 * A successful catch uses Cobblemon's own capture effect (compat.MaxCatchClient).
 */
public final class MaxCatchFx {
    /** The Dynamax colours (DynamaxFx's pinks and the Dynamax red), the energy's shades and the dust. */
    static final int PINK = 0xFFFF9AD8, PINK_DEEP = 0xFFFF6FC0, RED = 0xFFFF2A78, RED_DEEP = 0xFFB8203A, WHITE = 0xFFFFFFFF, DUST = 0xFFB9A58E,
            STAR = 0xFFFFF3B0;
    static final int[] ENERGY = {0xFFFF2A60, 0xFFFF4A80, 0xFFE8205A, 0xFFFF8AB4};
    static final int[] FLASH_RINGS = {0xF2FFF0F6, 0xD9FF9EC0, 0xA6FF6A9A, 0x6BFF6A9A, 0x33E8466E};
    static final int[] RED_RINGS = {0xD9FF4A80, 0xA6FF2A60, 0x6BE8205A, 0x33B8203A};

    private MaxCatchFx() {
    }

    /** The Dynamax energy round a ball of radius r at at, strength 0 to 1: three rings of square pink pixels at different tilts, turning
     *  with a gap running round each, a faint glow with its centre open, and sparks coming off it. */
    public static void energy(TransformStreaks.Sink out, double[] at, double r, double strength, double t, long seed, double[] eyeRight, double[] eyeUp) {
        if (strength <= 0.01 || r <= 0) return;
        double[] tilts = {18, 72, -42}, turns = {0, 2.1, 4.0}, spins = {1.4, -1.1, 0.8};
        for (int ring = 0; ring < 3; ring++) {
            double tilt = Math.toRadians(tilts[ring]), az = turns[ring], spin = t * spins[ring] + ring * 1.3;
            double rad = r * (1.3 + 0.12 * ring);
            int n = 32, gap = (int) Math.floor(t * 10 + ring * 7) % n;
            for (int k = 0; k < n; k++) {
                int d = Math.floorMod(k - gap, n);
                if (d < 3) continue;   // the gap running round
                double a = 2 * Math.PI * k / n + spin;
                double x = Math.cos(a), y = Math.sin(a) * Math.sin(tilt), z = Math.sin(a) * Math.cos(tilt);
                double[] p = {at[0] + (x * Math.cos(az) + z * Math.sin(az)) * rad, at[1] + y * rad, at[2] + (-x * Math.sin(az) + z * Math.cos(az)) * rad};
                sprite(out, TransformStreaks.SOLID, p, r * 0.11, TransformStreaks.alpha(PINK_DEEP, 0.28 * strength), eyeRight, eyeUp);
                sprite(out, TransformStreaks.SOLID, p, r * 0.05, TransformStreaks.alpha(k % 4 == 0 ? WHITE : PINK, 0.95 * strength), eyeRight, eyeUp);
            }
        }
        int beat = (int) Math.floor(t * 5) & 3;
        double b = new double[]{1, 0.85, 0.7, 0.85}[beat] * strength;
        DynamaxFx.pixelHalo(out, at, r * 2.0 / 12, 12, 8, new int[]{TransformStreaks.alpha(PINK, 0.3 * b), TransformStreaks.alpha(RED, 0.2 * b),
                TransformStreaks.alpha(RED_DEEP, 0.1 * b)}, eyeRight, eyeUp);
        for (int k = 0; k < 12; k++) {
            double life = 0.5, phase = t / life + k / 12.0, step = Math.floor(phase), u = phase - step;
            long id = seed * 13 + k * 271L + (long) step * 6007L;
            double az2 = 2 * Math.PI * DynamaxFx.hash(id, 1), el = Math.asin(2 * DynamaxFx.hash(id, 2) - 1);
            double dist = r * (1.15 + 0.6 * u);
            double[] p = {at[0] + Math.cos(el) * Math.cos(az2) * dist, at[1] + Math.sin(el) * dist, at[2] + Math.cos(el) * Math.sin(az2) * dist};
            sprite(out, TransformStreaks.SOLID, p, r * 0.05 * (u < 0.66 ? 1 : 0.5), TransformStreaks.alpha(k % 3 == 0 ? WHITE : PINK, 0.9 * strength), eyeRight, eyeUp);
        }
    }

    /** A ring of pink texels round at, running out to size blocks across over 0.45 s and gone, a step thinner each quarter. */
    public static void ring(TransformStreaks.Sink out, double[] at, double size, double since, double[] eyeRight, double[] eyeUp) {
        double life = 0.45;
        if (since < 0 || since > life) return;
        double u = since / life, step = DynamaxFx.quarter(u);
        int n = 12, hole = (int) Math.round(4 + 7 * step);
        double px = size * (0.35 + 0.65 * smooth(u)) / (2 * n);
        double a = 1 - step * 0.85;
        DynamaxFx.pixelHalo(out, at, px, n, Math.min(n - 1, hole), new int[]{TransformStreaks.alpha(WHITE, a), TransformStreaks.alpha(PINK, a * 0.85),
                TransformStreaks.alpha(PINK_DEEP, a * 0.6)}, eyeRight, eyeUp);
    }

    /** Square sparks running in to at from up to reach blocks round it, each in turn, for as long as strength is up (0 to 1). */
    public static void gather(TransformStreaks.Sink out, double[] at, double reach, double t, double strength, long seed, double[] eyeRight, double[] eyeUp) {
        if (strength <= 0.01) return;
        int n = 18;
        for (int k = 0; k < n; k++) {
            double life = 0.5, phase = t / life + k / (double) n, step = Math.floor(phase), u = phase - step;
            long id = seed * 41 + k * 131L + (long) step * 7919L;
            double az = 2 * Math.PI * DynamaxFx.hash(id, 1), el = (DynamaxFx.hash(id, 2) - 0.5) * 2.2;
            double d = reach * (0.6 + 0.4 * DynamaxFx.hash(id, 3)) * (1 - u * u);
            double[] dir = {Math.cos(el) * Math.cos(az), Math.sin(el), Math.cos(el) * Math.sin(az)};
            double[] p = add(at, mul(dir, d));
            double half = reach * 0.035 * (u < 0.66 ? 1 : 0.5);
            sprite(out, TransformStreaks.SOLID, p, half, TransformStreaks.alpha(k % 3 == 0 ? WHITE : PINK, 0.9 * strength), eyeRight, eyeUp);
            // its tail, a second texel behind it
            sprite(out, TransformStreaks.SOLID, add(at, mul(dir, d + half * 3)), half * 0.6, TransformStreaks.alpha(PINK_DEEP, 0.6 * strength), eyeRight, eyeUp);
        }
    }

    /** The Dynamax ball's auras round a ball of radius r at at: puffs rising past it, sparks running up its sides, a red halo
     *  beating behind it; strength 0 to 1. */
    public static void aura(TransformStreaks.Sink out, double[] at, double r, double t, double strength, long seed, double[] eyeRight, double[] eyeUp) {
        if (strength <= 0.01) return;
        int beat = (int) Math.floor(t * 5) & 3;
        double b = new double[]{1, 0.8, 0.65, 0.8}[beat] * strength;
        int[] rings = new int[RED_RINGS.length];
        for (int k = 0; k < rings.length; k++) rings[k] = TransformStreaks.alpha(RED_RINGS[k], b * 0.7);
        DynamaxFx.pixelHalo(out, at, r * 2.2 / 14, 14, 6, rings, eyeRight, eyeUp);
        int n = 14;
        for (int k = 0; k < n; k++) {
            double life = 0.9, phase = t / life + k / (double) n, step = Math.floor(phase), u = phase - step;
            long id = seed * 17 + k * 389L + (long) step * 104729L;
            double az = 2 * Math.PI * DynamaxFx.hash(id, 1), d = r * (1.1 + 0.7 * DynamaxFx.hash(id, 2));
            double[] p = {at[0] + Math.cos(az) * d, at[1] - r * 1.2 + r * 3.2 * u, at[2] + Math.sin(az) * d};
            double half = r * (0.28 + 0.2 * DynamaxFx.hash(id, 3)) * Math.ceil((1 - u) * 4) / 4;
            int colour = k % 2 == 0 ? RED : RED_DEEP;
            sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(colour, 0.6 * strength * Math.min(1, (1 - u) * 3)), eyeRight, eyeUp);
            if (k % 3 == 0) {
                double[] s = {at[0] + Math.cos(az + 1) * r * 1.3, at[1] - r + r * 4 * u, at[2] + Math.sin(az + 1) * r * 1.3};
                sprite(out, TransformStreaks.SOLID, s, r * 0.06, TransformStreaks.alpha(k % 2 == 0 ? WHITE : PINK, 0.9 * strength), eyeRight, eyeUp);
            }
        }
    }

    /** Streaks of light left behind a ball of radius r flying from `from` (where it was a moment ago) to at, strength 0 to 1. */
    public static void trail(TransformStreaks.Sink out, double[] at, double[] from, double r, double strength, long seed, double[] eye) {
        double[] d = sub(at, from);
        double len = len(d);
        if (len < 1e-3 || strength <= 0.01) return;
        double[] dir = mul(d, 1 / len);
        double[] side = cross(dir, sub(eye, at));
        double sl = len(side);
        if (sl < 1e-6) return;
        side = mul(side, 1 / sl);
        double[] up = cross(side, dir);
        float[] uv = TransformStreaks.cellUv(TransformStreaks.SOLID);
        for (int k = 0; k < 9; k++) {
            double ang = 2 * Math.PI * k / 9 + DynamaxFx.hash(seed, k);
            double[] off = add(mul(side, Math.cos(ang) * r * 1.15), mul(up, Math.sin(ang) * r * 1.15));
            double back = len * (1.5 + 1.5 * DynamaxFx.hash(seed + 1, k));
            double w = r * 0.07;
            double[] a = add(at, off), b = sub(a, mul(dir, back));
            double[] wv = mul(cross(dir, sub(eye, a)), 1);
            double wl = len(wv);
            if (wl < 1e-6) continue;
            wv = mul(wv, w / wl);
            out.quad(concat(sub(a, wv), add(a, wv), add(b, wv), sub(b, wv)), new float[]{uv[0], uv[1], uv[2], uv[1], uv[2], uv[3], uv[0], uv[3]},
                    TransformStreaks.alpha(k % 3 == 0 ? WHITE : PINK, 0.75 * strength));
        }
    }

    /** A light at at swelling to size blocks across and going over life seconds: the atlas's stepped GLOW and CORE, pink rings. */
    public static void flash(TransformStreaks.Sink out, double[] at, double size, double since, double life, double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > life) return;
        double swell = smooth(since / (life * 0.25)), fade = 1 - smooth((since - life * 0.2) / (life * 0.8));
        if (fade <= 0) return;
        sprite(out, TransformStreaks.GLOW, at, size * (0.35 + 0.65 * swell), TransformStreaks.alpha(0xFFFF6A9A, 0.85 * fade), eyeRight, eyeUp);
        sprite(out, TransformStreaks.CORE, at, size * (0.12 + 0.18 * swell), TransformStreaks.alpha(0xFFFFF0F6, 0.95 * fade), eyeRight, eyeUp);
        int[] rings = new int[FLASH_RINGS.length];
        for (int k = 0; k < rings.length; k++) rings[k] = TransformStreaks.alpha(FLASH_RINGS[k], DynamaxFx.quarter(fade));
        DynamaxFx.pixelHalo(out, at, size * (0.4 + 0.6 * swell) / 20, 10, 0, rings, eyeRight, eyeUp);
    }

    /**
     * The giant drawn into the ball as red energy: from each of starts (points over the giant as it is drawn now) a ribbon of square
     * red chunks width blocks across running into the ball at to, the chunks moving in along it (t seconds, a steady clock), strength
     * 0 to 1, with red and white sparks carried in.
     */
    public static void stream(TransformStreaks.Sink out, double[][] starts, double[] to, double width, double t, double strength, long seed, double[] eye,
                              double[] eyeRight, double[] eyeUp) {
        if (strength <= 0.01) return;
        float[] uv = TransformStreaks.cellUv(TransformStreaks.SOLID);
        float[] quv = {uv[0], uv[1], uv[2], uv[1], uv[2], uv[3], uv[0], uv[3]};
        for (int s = 0; s < starts.length; s++) {
            double[] from = starts[s], d = sub(to, from);
            double len = len(d);
            if (len < 1e-3) continue;
            double[] dir = mul(d, 1 / len);
            double w = width * (0.7 + 0.6 * DynamaxFx.hash(seed + 3, s)) * strength;
            // the ribbon in chunks a chunk apart, every other one lit as they run in (the run's speed: 1.6 lengths a second)
            int n = Math.max(2, (int) Math.ceil(len / (w * 2.2)));
            double run = t * 1.6 + DynamaxFx.hash(seed + 5, s);
            for (int i = 0; i < n; i++) {
                double a = (i + (run * n) % 1) / n;
                if (a > 1) continue;
                double[] pa = add(from, mul(d, a));
                double[] side = cross(dir, sub(eye, pa));
                double sl = len(side);
                if (sl < 1e-6) continue;
                side = mul(side, 1 / sl);
                double half = w / 2 * (0.6 + 0.4 * a);
                double[] pb = add(pa, mul(dir, w * 1.2));
                int colour = ENERGY[(i + s) % ENERGY.length];
                out.quad(concat(sub(pa, mul(side, half)), add(pa, mul(side, half)), add(pb, mul(side, half)), sub(pb, mul(side, half))), quv,
                        TransformStreaks.alpha(colour, (0.55 + 0.35 * a) * strength));
            }
            // a spark carried in along it
            double u = (t * 0.9 + DynamaxFx.hash(seed + 7, s)) % 1;
            sprite(out, TransformStreaks.SOLID, add(from, mul(d, u)), width * 0.45, TransformStreaks.alpha(s % 2 == 0 ? WHITE : PINK, 0.9 * strength), eyeRight, eyeUp);
        }
    }

    /** The light gathering in the ball (radius r) as it fills: red rings to white, size and strength stepping with fill (0 to 1). */
    public static void core(TransformStreaks.Sink out, double[] at, double r, double fill, double t, double[] eyeRight, double[] eyeUp) {
        if (fill <= 0.01) return;
        double f = DynamaxFx.quarter(fill), beat = ((int) Math.floor(t * 8) & 1) == 0 ? 1 : 0.85;
        int[] rings = {TransformStreaks.alpha(WHITE, 0.85 * f * beat), TransformStreaks.alpha(PINK, 0.7 * f * beat), TransformStreaks.alpha(RED, 0.5 * f * beat),
                TransformStreaks.alpha(RED_DEEP, 0.3 * f * beat)};
        DynamaxFx.pixelHalo(out, at, r * (1.2 + 1.6 * f) / 12, 12, 0, rings, eyeRight, eyeUp);
    }

    /** Grey puffs at the foot of a ball of radius r (at: the ground under it), since seconds ago, lasting life. */
    public static void dust(TransformStreaks.Sink out, double[] at, double r, double since, double life, int n, long seed, double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > life) return;
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * (k + 0.5 * DynamaxFx.hash(seed + 9, k)) / n, d = r * (1.0 + 1.6 * smooth(since / (life * 0.6)));
            double[] p = {at[0] + Math.cos(az) * d, at[1] + r * 0.25 + r * 0.6 * since / life, at[2] + Math.sin(az) * d};
            double half = r * (0.35 + 0.25 * DynamaxFx.hash(seed + 10, k)) * Math.ceil((1 - since / life) * 4) / 4;
            sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(DUST, 0.7 * (1 - since / life)), eyeRight, eyeUp);
        }
    }

    /** The button's light: a pixel-art star winking at at, size blocks across, over 0.4 s. */
    public static void glint(TransformStreaks.Sink out, double[] at, double size, double since, double[] eyeRight, double[] eyeUp) {
        double life = 0.4;
        if (since < 0 || since > life) return;
        double u = since / life, k = u < 0.3 ? DynamaxFx.quarter(u / 0.3) : DynamaxFx.quarter((1 - u) / 0.7);
        sprite(out, TransformStreaks.STAR, at, size * 0.5 * k, TransformStreaks.alpha(WHITE, 0.95), eyeRight, eyeUp);
        sprite(out, TransformStreaks.GLOW, at, size * 0.6 * k, TransformStreaks.alpha(PINK, 0.5 * k), eyeRight, eyeUp);
    }

    /** The failure: the ball (radius r, at at) bursts in a flash, red energy pours out and up (puffs and sparks), all gone in 1.8 s. */
    public static void breakOut(TransformStreaks.Sink out, double[] at, double r, double since, long seed, double[] eyeRight, double[] eyeUp) {
        if (since < 0 || since > 1.8) return;
        flash(out, at, r * 7, since, 0.7, eyeRight, eyeUp);
        int n = 20;
        for (int k = 0; k < n; k++) {
            double az = 2 * Math.PI * (k + 0.4 * DynamaxFx.hash(seed, k)) / n, u = smooth(Math.min(1, since / 1.1));
            double d = r * (1 + 3.5 * u * (0.6 + 0.4 * DynamaxFx.hash(seed + 1, k)));
            double up = r * (0.5 + 9 * since * (0.5 + 0.5 * DynamaxFx.hash(seed + 2, k)));
            double[] p = {at[0] + Math.cos(az) * d, at[1] + up, at[2] + Math.sin(az) * d};
            double left = 1 - since / 1.8, half = r * (0.6 + 0.5 * DynamaxFx.hash(seed + 3, k)) * Math.ceil(left * 5) / 5;
            sprite(out, TransformStreaks.PUFF, p, half, TransformStreaks.alpha(ENERGY[k % ENERGY.length], 0.8 * Math.min(1, left * 2.5)), eyeRight, eyeUp);
        }
        for (int k = 0; k < 24; k++) {
            double az = 2 * Math.PI * DynamaxFx.hash(seed + 4, k), sp = r * (4 + 4 * DynamaxFx.hash(seed + 5, k));
            double[] p = {at[0] + Math.cos(az) * sp * since * 0.5, at[1] + sp * since, at[2] + Math.sin(az) * sp * since * 0.5};
            double half = r * 0.12 * (3 - Math.floor(Math.min(0.99, since / 1.2) * 3)) / 3;
            if (since < 1.2) sprite(out, TransformStreaks.SOLID, p, half, TransformStreaks.alpha(k % 3 == 0 ? WHITE : RED, 0.9), eyeRight, eyeUp);
        }
    }

    // ---------------------------------------------------------------- small sums

    private static void sprite(TransformStreaks.Sink out, int cell, double[] at, double half, int argb, double[] eyeRight, double[] eyeUp) {
        if (half <= 0) return;
        double[] x = mul(eyeRight, half), y = mul(eyeUp, half);
        float[] c = TransformStreaks.cellUv(cell);
        out.quad(concat(sub(sub(at, x), y), sub(add(at, x), y), add(add(at, x), y), add(sub(at, x), y)),
                new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb);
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
