package dev.raiddenplus.arena;

import java.util.Random;

/**
 * The streaks from the raised item to the Pokémon in a transformation sequence, drawn by arena.ArenaFx. They are built the way
 * Minecraft's particles and beams are: flat full-bright squares and pixel-art textures with colour in hard steps.
 * <ul>
 * <li>Each streak is a ribbon of square chunks (each as long as the ribbon is wide), turned to the eye, its width a whole number of
 *     model pixels (1/16 block) at every chunk: thinner as it leaves the item and broadening over its first blocks, the last chunks at
 *     its tail stepping down (three quarters, half, a quarter), the tail end jumping a chunk at a time. Across it the texture's bands,
 *     one model pixel each: Mega Evolution's RAINBOW (red, orange, yellow, green, cyan, blue, purple, magenta: 8 px, half a block);
 *     Terastallization's crystal (pale edge, paler, white core, 5 px) in the Tera crystal's pale blue, pink and mint and some in a light
 *     tint of its type; the Dynamax Band's red and pink, a form item's white and gold.</li>
 * <li>Its head: a big pixel-art four-pointed star (Mega, Dynamax, forms; twinkling in steps), or a faceted crystal gem (Tera).</li>
 * <li>Shed behind it as it flies, square pixels (as vanilla's firework sparks): each hangs where it was shed, drifting down, shrinking
 *     a pixel at a time and gone (SHED_LIFE).</li>
 * <li>Where each lands on the Pokémon, a star that pops out in three steps (POP).</li>
 * </ul>
 * Mega Evolution sends MEGA_STREAKS in a fan either side and high over, leaving over 0.24 s; Terastallization sends many more, thinner,
 * over 0.45 s in a wider, more scattered spray. Each is in flight for FLIGHT seconds (eased); ArenaShow starts Mega Showdown's effect as
 * they arrive, and the tail trails the head by the Look's lag.
 * <p>Plain Java with no Minecraft types, including the atlas (atlas()). Quads come out through a Sink in world coordinates, each with
 * one ARGB colour that multiplies the cell's own.
 */
public final class TransformStreaks {
    /** The streaks' flight from the item to the Pokémon (seconds). */
    public static final double FLIGHT = 0.7;
    /** Opacity of each piece: the ribbons about half, the heads and landing stars a little more solid, the shed pixels in between. */
    static final double RIBBON_ALPHA = 0.52, HEAD_ALPHA = 0.72, SHED_ALPHA = 0.6;
    /** ArenaNet's kinds. */
    static final int MEGA = 0, TERA = 1, DYNAMAX = 2;
    /** How many streaks for each kind. */
    public static final int MEGA_STREAKS = 8, TERA_STREAKS = 40, OTHER_STREAKS = 10;
    /** How long a shed pixel lasts (s) and a landing star pops (s). */
    static final double SHED_LIFE = 0.36, POP = 0.18;
    /** The distance from the item (blocks) over which a streak and its head grow to full size, so they start small at the raised arm
     *  (the close shot is 2.8 blocks away) and are full size by the front-on shot. */
    static final double GROW = 3.5;

    /** One kind's streaks: how many, how long they take to leave (s), ribbon width (model px), head size (blocks), how often a pixel is
     *  shed (s) and its size (px), and the tail's lag (share of the flight). The path, in blocks: out of the item rising this high and
     *  this far to the side, then round from this far to the Pokémon's side (times its size) and in from this far in front. */
    record Look(int count, double leave, int px, double head, double shedEvery, int shedPx, double lag, double rise, double out, double wrap,
                double hook) {
    }

    static final Look MEGA_LOOK = new Look(MEGA_STREAKS, 0.24, 8, 0.5, 0.035, 3, 0.42, 3.2, 1.8, 5.0, 2.6);
    static final Look TERA_LOOK = new Look(TERA_STREAKS, 0.45, 5, 0.32, 0.07, 2, 0.38, 3.4, 2.6, 6.0, 3.0);
    static final Look OTHER_LOOK = new Look(OTHER_STREAKS, 0.3, 6, 0.45, 0.05, 2, 0.4, 3.0, 1.8, 4.4, 2.2);

    static Look look(int kind) {
        return kind == MEGA ? MEGA_LOOK : kind == TERA ? TERA_LOOK : OTHER_LOOK;
    }

    /** Where a sequence's streaks go: the kind, the sequence's token (which seeds its streaks), the Tera type's colour (RGB), from the
     *  item to the Pokémon's centre (with its height and size across), the trainer's right, the Pokémon's facing and its right, and
     *  the camera position with its right and up (world coordinates, unit directions). */
    public record Scene(int kind, long token, int typeColour, double[] from, double[] to, double monH, double span, double[] right,
                        double[] face, double[] faceRight, double[] eye, double[] eyeRight, double[] eyeUp) {
    }

    public interface Sink {
        /** A quad: corners a b c d (12 numbers), their UVs (8) and its colour (ARGB). */
        void quad(double[] corners, float[] uv, int argb);
    }

    private TransformStreaks() {
    }

    /** How long after the release there is anything to draw, in seconds. */
    public static double length(int kind) {
        Look l = look(kind);
        return l.leave + 0.03 + FLIGHT * (1 + l.lag) + Math.max(SHED_LIFE, POP) + 0.05;
    }

    // ---------------------------------------------------------------- the streaks

    /** This frame's streaks, t seconds after the release. */
    public static void draw(Scene s, double t, Sink out) {
        if (t < 0 || t > length(s.kind)) return;
        Look l = look(s.kind);
        Random r = new Random(s.token * 7919L + 3 + s.kind);
        double[] up = {0, 1, 0};
        for (int i = 0; i < l.count; i++) {
            // each streak's random values, drawn in the same order every frame so they stay the same
            double leaveAt = l.leave * i / Math.max(1, l.count - 1) + 0.03 * r.nextDouble();
            double side, out1, rise, wrap, hook, high;
            if (s.kind == MEGA) {
                // a fan: out either side in turn, wider each pair, high and lower in turn
                side = i % 2 == 0 ? 1 : -1;
                double k = (i / 2) / Math.max(1.0, (l.count - 1) / 2);
                out1 = side * l.out * (0.4 + 0.6 * k) + (r.nextDouble() - 0.5) * 0.3;
                rise = l.rise * (i % 4 < 2 ? 1.1 : 0.75) + 0.3 * r.nextDouble();
                wrap = side * l.wrap * (0.55 + 0.75 * k) + (r.nextDouble() - 0.5) * 0.3;
                high = 0.1 + 1.9 * ((i / 2) % 2 == 0 ? k : 1 - k) + 0.3 * r.nextDouble();
                hook = l.hook * (0.7 + 0.5 * r.nextDouble());
            } else {
                // a spray: scattered round
                side = r.nextDouble() < 0.5 ? 1 : -1;
                out1 = side * l.out * r.nextDouble();
                rise = l.rise * (0.4 + 0.8 * r.nextDouble());
                wrap = side * l.wrap * (0.2 + 0.8 * r.nextDouble());
                high = -0.4 + 2.8 * r.nextDouble();
                hook = l.hook * (0.3 + 0.9 * r.nextDouble());
            }
            double landAcross = (r.nextDouble() - 0.5) * 0.7, landUp = (r.nextDouble() - 0.5) * 0.5;
            double[] land = add(add(s.to, mul(s.faceRight, landAcross * s.span)), mul(up, landUp * s.monH));
            // up out of the item and over towards the Pokémon, then round from its side and in from its front, so from the front-on
            // shot they sweep wide across the picture
            double[] fwd = norm(new double[] {land[0] - s.from[0], 0, land[2] - s.from[2]});
            double[] c1 = add(add(add(s.from, mul(fwd, 2.5)), mul(up, rise)), mul(s.right, out1));
            double[] c2 = add(add(add(land, mul(s.faceRight, wrap * Math.max(1, s.span))), mul(up, high * Math.max(1, s.monH))), mul(s.face, hook));
            int cell = ribbonCell(s.kind, i);
            int tint = ribbonTint(s, i, t);
            double u = (t - leaveAt) / FLIGHT;
            Path p = new Path(s.from, c1, c2, land);
            boolean flying = u > 0 && u < 1 + l.lag;
            if (flying) streak(s, l, p, u, cell, alpha(tint, RIBBON_ALPHA), alpha(0xFFFFFFFF, HEAD_ALPHA), i, out);
            sheds(s, l, p, u, i, out);
            // the landing star
            double pop = (u - 1) * FLIGHT / POP;
            if (pop >= 0 && pop < 1) {
                int step = (int) (pop * 3);
                if (glows(s.kind)) halo(s, out, land, l.head * (0.75 + 0.35 * step) * HEAD_GLOW, alpha(glowColour(s, i), HALO_ALPHA));
                sprite(s, out, STAR, land, l.head * (0.75 + 0.35 * step), alpha(s.kind == TERA ? 0xFFE8FBFF : 0xFFFFFFFF, HEAD_ALPHA));
            }
        }
    }

    /** The ribbon and its head, u (in shares of the flight) after it left. */
    private static void streak(Scene s, Look l, Path p, double u, int cell, int tint, int headTint, int i, Sink out) {
        double head = ease(Math.min(1, u)), tail = ease(Math.max(0, Math.min(1, u - l.lag)));
        double total = p.length(), w = l.px / 16.0;
        double hs = head * total, ts = tail * total;
        if (hs - ts < 1e-3) return;
        // chunks on a grid along the path, so the tail end steps a chunk at a time; the head is where it is
        int first = (int) Math.floor(ts / w), last = (int) Math.ceil(hs / w);
        int n = last - first;
        double[] at = new double[n + 1];
        for (int k = 0; k <= n; k++) at[k] = Math.min(hs, Math.max(ts, (first + k) * w));
        at[0] = Math.max(ts, first * w);
        for (int k = 0; k < n; k++) {
            double a = at[k], b = at[k + 1];
            if (b - a < 1e-4) continue;
            // width in whole px, broadening over the first GROW blocks, with the tail's last three chunks stepping down
            int px = (int) Math.round(l.px * (0.35 + 0.65 * Math.min(1, a / GROW)));
            int fromTail = k;
            if (tail > 0) {
                // once the tail has left the item
                if (fromTail == 0) px = Math.min(px, Math.max(1, Math.round(l.px * 0.25f)));
                else if (fromTail == 1) px = Math.min(px, Math.max(1, Math.round(l.px * 0.5f)));
                else if (fromTail == 2) px = Math.min(px, Math.max(1, Math.round(l.px * 0.75f)));
            }
            px = Math.max(1, Math.min(l.px, px));
            double half = px / 32.0;
            double[] pa = p.at(a), pb = p.at(b);
            double[] sa = sideAt(s, p, a), sb = sideAt(s, p, b);
            // a narrower chunk uses the texture's middle bands, so each band stays a pixel wide
            double v0 = 0.5 - px / (2.0 * l.px), v1 = 0.5 + px / (2.0 * l.px);
            float[] c = cellUv(cell);
            float va = (float) (c[1] + (c[3] - c[1]) * v0), vb = (float) (c[1] + (c[3] - c[1]) * v1);
            out.quad(concat(sub(pa, mul(sa, half)), add(pa, mul(sa, half)), add(pb, mul(sb, half)), sub(pb, mul(sb, half))),
                    new float[] {c[0], va, c[0], vb, c[2], vb, c[2], va}, tint);
            if (glows(s.kind)) {
                // the glow: a strip along each edge, narrower with the ribbon
                int wide = Math.max(1, Math.min(GLOW_PX, Math.round(GLOW_PX * px / (float) l.px)));
                double far = half + wide / 16.0;
                float[] f = cellUv(FALL);
                float f0 = 0, f1 = wide / (float) CELL;
                for (int edge = -1; edge <= 1; edge += 2)
                    out.quad(concat(add(pa, mul(sa, edge * half)), add(pa, mul(sa, edge * far)), add(pb, mul(sb, edge * far)), add(pb, mul(sb, edge * half))),
                            new float[] {f[0], f0, f[0], f1, f[2], f1, f[2], f0}, alpha(edgeColour(s, i, edge), GLOW_ALPHA * (GLOW_NEAR + (1 - GLOW_NEAR) * Math.min(1, a / GROW))));
            }
        }
        if (u < 1) {
            // the head: a star twinkling in steps, or a gem for Tera
            int step = (int) Math.floor(u * FLIGHT * 14) % 3;
            double size = l.head * (s.kind == TERA ? 1 : 0.85 + 0.15 * step) * (0.25 + 0.75 * Math.min(1, hs / GROW));
            if (glows(s.kind)) halo(s, out, p.at(hs), size * HEAD_GLOW, alpha(glowColour(s, i), HALO_ALPHA * Math.min(1, hs / GROW)));
            sprite(s, out, s.kind == TERA ? GEM : STAR, p.at(hs), size, headTint);
        }
    }

    /** The pixels shed behind a streak (u: its flight share now). Each hangs where it was shed, drifting down and shrinking. */
    private static void sheds(Scene s, Look l, Path p, double u, int i, Sink out) {
        double now = u * FLIGHT;
        int most = (int) Math.floor(Math.min(now, FLIGHT) / l.shedEvery);
        for (int k = Math.max(1, (int) Math.floor((now - SHED_LIFE) / l.shedEvery)); k <= most; k++) {
            double born = k * l.shedEvery, age = now - born;
            if (age < 0 || age >= SHED_LIFE) continue;
            double along = ease(born / FLIGHT) * p.length();
            double[] at = p.at(along);
            // jitter and drift from a hash, not Random, so it doesn't depend on frame order
            double j1 = hash(s.token, i, k, 1) - 0.5, j2 = hash(s.token, i, k, 2) - 0.5, j3 = hash(s.token, i, k, 3) - 0.5;
            at = add(at, add(mul(s.eyeRight, j1 * 0.22), mul(s.eyeUp, j2 * 0.22)));
            at = add(at, new double[] {j3 * 0.2 * age, -0.9 * age * age - 0.15 * age, 0});
            // smaller near the item like the streak, a pixel less each third of its life
            int full = Math.max(1, (int) Math.round(l.shedPx * (0.35 + 0.65 * Math.min(1, along / GROW))));
            int px = Math.max(1, full - (int) (age / SHED_LIFE * full));
            if (glows(s.kind)) {
                // the glow: a texel round it, and another fainter
                int glow = s.kind == MEGA ? 0xFF000000 | BOLD_RAINBOW[(i + k) % BOLD_RAINBOW.length] : glowColour(s, i);
                if (px > 1) sprite(s, out, SOLID, at, (px + 4) / 32.0, alpha(glow, SHED_GLOW * 0.5));
                sprite(s, out, SOLID, at, (px + 2) / 32.0, alpha(glow, SHED_GLOW));
            }
            sprite(s, out, SOLID, at, px / 32.0, alpha(shedColour(s, i, k), SHED_ALPHA));
        }
    }

    // ---------------------------------------------------------------- the glow (Mega and Tera)

    /**
     * The glow round Mega Evolution's and Terastallization's streaks: a strip of GLOW_PX model pixels along each ribbon edge fading in
     * hard steps (FALL, fainter near the item where they all leave together: GLOW_NEAR), a stepped halo round each head and landing star,
     * and a texel or two round each shed pixel. All are in a deeper shade of the streak's own colour. They are alpha blended rather than
     * additive, so where many streaks cross the colours stay put instead of running to white.
     */
    static final int GLOW_PX = 4;
    static final double GLOW_ALPHA = 0.5, GLOW_NEAR = 0.2, HALO_ALPHA = 0.6, HEAD_GLOW = 1.5, SHED_GLOW = 0.28;
    /** The glow's steps out from the ribbon's edge (FALL's rows). */
    private static final double[] FALL_STEPS = {0.85, 0.55, 0.32, 0.14};
    /** The crystal streaks' glow colours (CRYSTALS' blue, pink and mint, deep enough to show over a bright sky). */
    static final int[] CRYSTAL_GLOW = {0x4FB4FF, 0xF072E0, 0x4FE0B4};

    static boolean glows(int kind) {
        return kind == MEGA || kind == TERA;
    }

    /** A streak's own glow colour. */
    private static int glowColour(Scene s, int i) {
        return 0xFF000000 | (s.kind == MEGA ? BOLD_RAINBOW[i % BOLD_RAINBOW.length] : i % 4 == 3 ? mixRgb(s.typeColour, 0xFFFFFF, 0.1) : CRYSTAL_GLOW[i % 3]);
    }

    /** The glow along one edge of a ribbon (-1 the texture's top row, 1 its bottom): for Mega the rainbow's red and magenta. */
    private static int edgeColour(Scene s, int i, int edge) {
        return s.kind == MEGA ? 0xFF000000 | BOLD_RAINBOW[edge < 0 ? 0 : BOLD_RAINBOW.length - 1] : glowColour(s, i);
    }

    /** A pixel halo facing the camera, half its width: four quarters of the HALO cell. */
    private static void halo(Scene s, Sink out, double[] at, double half, int argb) {
        float[] c = cellUv(HALO);
        for (int q = 0; q < 4; q++) {
            double[] x = mul(s.eyeRight, (q & 1) == 0 ? half : -half), y = mul(s.eyeUp, (q & 2) == 0 ? half : -half);
            out.quad(concat(at, add(at, x), add(add(at, x), y), add(at, y)), new float[] {c[0], c[1], c[2], c[1], c[2], c[3], c[0], c[3]}, argb);
        }
    }

    // ---------------------------------------------------------------- colours

    /** Mega Evolution's rainbow, one band per model pixel (two texels each in the RAINBOW cell): BOLD_RAINBOW taken PASTEL of the way
     *  to white. */
    static final int[] BOLD_RAINBOW = {0xE8312F, 0xF7861E, 0xFCE13A, 0x5FD13D, 0x36C6E6, 0x3B6EE8, 0x8F4BE0, 0xE24BC6};
    static final double PASTEL = 0.45;
    static final int[] RAINBOW_BANDS = pastel(BOLD_RAINBOW, PASTEL);
    /** Terastallization's crystal ribbons: edge, paler, core, in the Tera crystal's pale blue, pink and mint. */
    static final int[][] CRYSTALS = {{0xB6D9EE, 0xDDEFF8, 0xF6FAFC}, {0xE6C8E4, 0xF3E3F2, 0xFBF6FA}, {0xBEE2D7, 0xE0F2EC, 0xF6FBF9}};

    private static int[] pastel(int[] rgb, double k) {
        int[] out = new int[rgb.length];
        for (int i = 0; i < rgb.length; i++) out[i] = mixRgb(rgb[i], 0xFFFFFF, k);
        return out;
    }

    /** The colour with its alpha times a (0 to 1). */
    static int alpha(int argb, double a) {
        int al = (int) Math.round(((argb >>> 24) & 255) * Math.max(0, Math.min(1, a)));
        return al << 24 | (argb & 0xFFFFFF);
    }

    private static int ribbonCell(int kind, int i) {
        if (kind == MEGA) return RAINBOW;
        if (kind == TERA) return i % 4 == 3 ? TINTED : CRYSTAL_A + i % 3;
        return TINTED;
    }

    private static int ribbonTint(Scene s, int i, double t) {
        return switch (s.kind) {
            case MEGA -> 0xFFFFFFFF;
            case TERA -> i % 4 == 3 ? 0xFF000000 | mixRgb(0xFFFFFF, s.typeColour, 0.35) : 0xFFFFFFFF;
            case DYNAMAX -> 0xFF000000 | (i % 2 == 0 ? 0xF2A0B2 : 0xF7CAD8);
            default -> 0xFF000000 | (i % 2 == 0 ? 0xFFF6DC : 0xF4DE9C);
        };
    }

    private static int shedColour(Scene s, int i, int k) {
        return switch (s.kind) {
            case MEGA -> 0xFF000000 | RAINBOW_BANDS[(i + k) % RAINBOW_BANDS.length];
            case TERA -> 0xFF000000 | (k % 3 == 0 ? CRYSTALS[i % 3][0] : k % 3 == 1 ? CRYSTALS[i % 3][1] : 0xFFFFFF);
            default -> ribbonTint(s, i + k, 0);
        };
    }

    static int mixRgb(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }

    // ---------------------------------------------------------------- the atlas: pixel-art cells, CELL px square, side by side

    public static final int CELL = 16;
    /** The cells: ArenaFx's item light (GLOW, CORE), a plain square (SOLID), the ribbons (RAINBOW, three CRYSTAL, and TINTED, grey steps
     *  to be coloured), and the heads (STAR, GEM). */
    public static final int GLOW = 0, CORE = 1, SOLID = 2, RAINBOW = 3, CRYSTAL_A = 4, TINTED = 7, STAR = 8, GEM = 9;
    /** The Dynamax cells (arena.DynamaxFx): the ball's grid panel, a cloud puff, the recall beam's bands and a hollow ring. */
    public static final int GRID = 10, PUFF = 11, BEAM = 12, RING = 13;
    /** The glow cells: the fall-off along a ribbon's edge (row 0 at the ribbon) and a quarter of a halo (its centre at the top left). */
    public static final int FALL = 14, HALO = 15, CELLS = 16;

    /** The atlas's pixels, ARGB, CELL * CELLS wide and CELL high (row by row). */
    public static int[] atlas() {
        int w = CELL * CELLS;
        int[] px = new int[w * CELL];
        for (int cell = 0; cell < CELLS; cell++)
            for (int y = 0; y < CELL; y++)
                for (int x = 0; x < CELL; x++) px[y * w + cell * CELL + x] = pixel(cell, x, y);
        return px;
    }

    private static int pixel(int cell, int x, int y) {
        double u = (x + 0.5) / CELL * 2 - 1, v = (y + 0.5) / CELL * 2 - 1, sq = Math.max(Math.abs(u), Math.abs(v)), rr = Math.sqrt(u * u + v * v);
        switch (cell) {
            case GLOW: {
                // a glow in hard steps, like Minecraft's glow particles
                double a = rr >= 1 ? 0 : Math.round(Math.pow(1 - rr, 1.6) * 4) / 4.0;
                return argb(a, 0xFFFFFF);
            }
            case CORE:
                return argb(sq < 0.5 ? 1 : sq < 0.75 ? 0.6 : 0, 0xFFFFFF);
            case SOLID:
                return 0xFFFFFFFF;
            case RAINBOW:
                return 0xFF000000 | RAINBOW_BANDS[y / 2];
            case STAR:
                return star(x, y);
            case GEM:
                return gem(x, y);
            case FALL:
                return argb(y < FALL_STEPS.length ? FALL_STEPS[y] : 0, 0xFFFFFF);
            case HALO: {
                double d = Math.sqrt((x + 0.5) * (x + 0.5) + (y + 0.5) * (y + 0.5)) / CELL;
                return argb(d < 0.4 ? 0.8 : d < 0.58 ? 0.55 : d < 0.76 ? 0.32 : d < 0.94 ? 0.14 : 0, 0xFFFFFF);
            }
            case GRID:
            case PUFF:
            case BEAM:
            case RING:
                return DynamaxFx.pixel(cell, x, y);
            default: {
                // a crystal ribbon: edge, paler, core, paler, edge (3, 3, 4, 3, 3 rows)
                int band = y < 3 || y > 12 ? 0 : y < 6 || y > 9 ? 1 : 2;
                if (cell == TINTED) return 0xFF000000 | new int[] {0xC4C4C4, 0xE4E4E4, 0xFFFFFF}[band];
                return 0xFF000000 | CRYSTALS[cell - CRYSTAL_A][band];
            }
        }
    }

    /** A pixel-art four-pointed star: white arms two px wide out to the edges, a white centre, and a pale yellow one px rim. */
    private static int star(int x, int y) {
        if (inStar(x, y)) return 0xFFFFFFFF;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                if ((dx != 0 || dy != 0) && inStar(x + dx, y + dy)) return 0x99FFF3B0;
        return 0;
    }

    private static boolean inStar(int x, int y) {
        if (x < 0 || y < 0 || x >= CELL || y >= CELL) return false;
        double ax = Math.abs(x - 7.5), ay = Math.abs(y - 7.5);
        return ax < 1 && ay < 7 || ay < 1 && ax < 7 || ax + ay < 3.5;
    }

    /** A pixel-art faceted crystal gem: a tall diamond, its upper left facet white, upper right pale cyan, lower half pale blue, a
     *  deeper blue rim, a white glint. */
    private static int gem(int x, int y) {
        double ax = Math.abs(x - 7.5), dy = y - 7.5, k = ax / 6.5 + Math.abs(dy) / 7.5;
        if (k > 1) return 0;
        if (k > 0.82) return 0xFF6FB8EE;
        if (x == 5 && y == 4 || x == 5 && y == 5) return 0xFFFFFFFF;
        if (dy < 0) return x < 8 ? 0xFFFFFFFF : 0xFFCFF4FF;
        return x < 8 ? 0xFFA8DDFF : 0xFF8ECCF6;
    }

    /** A cell's u0, v0, u1, v1 (half a texel in from its edges). */
    public static float[] cellUv(int cell) {
        float w = CELL * CELLS, pad = 0.5f / w;
        return new float[] {cell * CELL / w + pad, 0.5f / CELL, (cell + 1) * CELL / w - pad, 1 - 0.5f / CELL};
    }

    static int argb(double a, int rgb) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | (rgb & 0xFFFFFF);
    }

    // ---------------------------------------------------------------- the path and the quads

    /** A streak's arc: a cubic Bézier from the item over c1 and c2 to where it lands, looked up by length along it. */
    private static final class Path {
        static final int SAMPLES = 64;
        final double[] a, c1, c2, b;
        final double[] lengths = new double[SAMPLES + 1];

        Path(double[] a, double[] c1, double[] c2, double[] b) {
            this.a = a;
            this.c1 = c1;
            this.c2 = c2;
            this.b = b;
            double[] last = a;
            for (int k = 1; k <= SAMPLES; k++) {
                double[] p = bezier(k / (double) SAMPLES);
                lengths[k] = lengths[k - 1] + len(sub(p, last));
                last = p;
            }
        }

        double length() {
            return lengths[SAMPLES];
        }

        double param(double s) {
            if (s <= 0) return 0;
            if (s >= length()) return 1;
            int k = 1;
            while (lengths[k] < s) k++;
            double f = (s - lengths[k - 1]) / Math.max(1e-9, lengths[k] - lengths[k - 1]);
            return (k - 1 + f) / SAMPLES;
        }

        double[] at(double s) {
            return bezier(param(s));
        }

        double[] tangent(double s) {
            double v = param(s), k = 1 - v;
            double[] d = add(add(mul(sub(c1, a), 3 * k * k), mul(sub(c2, c1), 6 * k * v)), mul(sub(b, c2), 3 * v * v));
            return norm(d);
        }

        double[] bezier(double v) {
            double k = 1 - v;
            return add(add(mul(a, k * k * k), mul(c1, 3 * k * k * v)), add(mul(c2, 3 * k * v * v), mul(b, v * v * v)));
        }
    }

    /** The ribbon's sideways direction at a point along the path: perpendicular to the path and to the camera. */
    private static double[] sideAt(Scene s, Path p, double at) {
        double[] t = p.tangent(at), toEye = norm(sub(s.eye, p.at(at)));
        double[] side = cross(t, toEye);
        double n = len(side);
        return n < 1e-6 ? s.eyeRight : mul(side, 1 / n);
    }

    /** A square facing the camera; half is half its width. */
    private static void sprite(Scene s, Sink out, int cell, double[] at, double half, int argb) {
        double[] x = mul(s.eyeRight, half), y = mul(s.eyeUp, half);
        float[] c = cellUv(cell);
        out.quad(concat(sub(sub(at, x), y), sub(add(at, x), y), add(add(at, x), y), add(sub(at, x), y)),
                new float[] {c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb);
    }

    private static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static double hash(long token, int i, int k, int salt) {
        long h = token * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + k * 0x165667B19E3779F9L + salt * 0x27D4EB2F165667C5L;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    private static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] mul(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    private static double len(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    private static double[] norm(double[] a) {
        double n = len(a);
        return n < 1e-12 ? new double[] {0, 0, 1} : mul(a, 1 / n);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] concat(double[] a, double[] b, double[] c, double[] d) {
        return new double[] {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
    }
}
