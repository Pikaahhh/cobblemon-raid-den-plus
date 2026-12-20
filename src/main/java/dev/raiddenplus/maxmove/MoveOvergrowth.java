package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/**
 * Max Overgrowth, timed from Sword's eg773_shock sequence (60 frames a second). Four great seeds land round the target and grow
 * into mushrooms taller than it, which blow up in yellow light and smoke. A green wind runs out over the field with grass coming up
 * behind it. The mushrooms are built of boxes and the rest is flat.
 */
final class MoveOvergrowth extends MaxMoveFx.Move {
    static final double CHARGE = 5 / 60.0, SEEDS = 40 / 60.0, GROW = 160 / 60.0, BLAST = 205 / 60.0, SMOKE = 237 / 60.0, WILT = 259 / 60.0, LAST = 312 / 60.0;
    private static final int GREEN = 0x58E048, LIME = 0xC8FF50, YELLOW = 0xFFF27A, WHITE = 0xFFFFFF, MINT = 0x9CFFD0;
    /** When each seed is shot, lands, opens and blows up, in frames. */
    private static final double[][] SHOTS = {{40, 106, 137, 209}, {50, 123, 142, 215}, {56, 129, 142, 215}, {60, 142, 152, 212}};
    /**
     * Where each mushroom stands: degrees round the target from the user's side and how far (kt), then its height, its cap's half
     * width and its stem's as a share of that. They leave the shots' side clear.
     */
    private static final double[][] PLACES = {{136, 2.2, 2.0, 1.15, 0.82}, {-64, 2.5, 3.0, 1.25, 0.46}, {-122, 2.9, 2.5, 0.95, 0.5}, {178, 3.0, 1.6, 0.8, 0.6}};

    // the first texel row of each piece in the atlas: the cap's sides (128 x 32) with the lip, its top with the underside, stem and
    // leaves, seed (8 of 32), clods (8 of 32), burst of earth (4 of 64), grass (4 of 64), light (4 of 64 x 128), blast (2 of 128),
    // ground (3 steps of 128, then the wind's ring), smoke (4 of 64), the user's fire (4 of 64), gust (2 of 128 x 64), needles and
    // glints (4 and 4 of 32)
    private static final int T = 512 * CELL, CAPS = T, CAP_TOP = T + 32, SEED = T + 96, CLODS = T + 128, SPLASHES = T + 160, TUFTS = T + 224, LIGHTS = T + 288, STARS = T + 416,
            GROUNDS = T + 544, WHIRL = T + 672, SMOKES = T + 800, FIRES = T + 864, GUSTS = T + 928, NEEDLES = T + 992;

    MoveOvergrowth() {
        super("maxovergrowth", "Max Overgrowth", 773, 6.6);
    }

    @Override
    public double launch() {
        return SEEDS;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("green power gathers", CHARGE), new Beat("seeds shot out", SEEDS), new Beat("the mushrooms grow", GROW), new Beat("hit: the blast", BLAST),
                new Beat("leafy smoke", SMOKE), new Beat("shock: green over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("overgrowth_shock", 8 / 60.0, Cue.HIT), new Cue("overgrowth", 6 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 1.4, MaxMoveCam.USER, MaxMoveCam.pose(-18, 1.55, 0.3, 0.5, 64), MaxMoveCam.pose(-14, 1.65, 0.32, 0.6, 66)),
                MaxMoveCam.shot(1.4, GROW, MaxMoveCam.TARGET, MaxMoveCam.pose(24, 5.0, 1.9, 0.3, 62), MaxMoveCam.pose(20, 4.6, 1.5, 0.3, 62)),
                MaxMoveCam.shot(GROW, BLAST, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 4.7, 0.3, 1.2, 66), MaxMoveCam.pose(14, 5.0, 0.3, 1.3, 66)),
                MaxMoveCam.shot(BLAST, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 5.2, 0.6, 1.1, 64), MaxMoveCam.pose(9, 5.6, 0.8, 1.2, 64)),
                MaxMoveCam.shot(LAST, 6.6, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.6, 62), MaxMoveCam.pose(-3, 6.8, 2.5, 0.5, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            seeds(s, p, b, t);
            target(s, p, b, t);
        }
    }

    /** Green needles drawn in to its front, then a burst of fire as each seed goes. */
    private static void user(Scene s, Painter p, double t) {
        double ku = s.ku(), left = window(t, CHARGE, 1.6, 0.15, 0.25);
        if (left <= 0) return;
        double[] front = s.atStart(0.25);
        p.light(front, p.fit(front, ku * (0.25 + 0.15 * smooth(t / SEEDS))), MINT, 0.5 * left);
        for (int i = 0; i < 20; i++) {
            double born = 1.1 * i / 20, a = (t - CHARGE - born) / 0.42;
            if (a < 0 || a >= 1) continue;
            double ang = 2 * Math.PI * hash(s.seed + 802, i), far = ku * (0.15 + 0.95 * (1 - a));
            double[] way = add(mul(p.right, Math.cos(ang)), mul(p.up, Math.sin(ang))), at = add(front, mul(way, far));
            card(p, at, ku * (0.10 + 0.12 * hash(s.seed + 803, i)), ang + Math.PI / 4, 0, NEEDLES, 32, argb(WHITE, left * near(p, at, 0.1)), false);
        }
        double heart = smooth((t - CHARGE) / 0.4) * left * (t < SEEDS + 0.5 ? 1 : 0);
        if (heart > 0) card(p, front, ku * 0.17 * heart, 0, 64 * Math.floorMod((int) Math.floor(t * 12), 2), FIRES, 64, argb(WHITE, 1), false);
        for (int i = 0; i < SHOTS.length; i++) {
            double since = t - SHOTS[i][0] / 60.0, u = since / 0.3;
            if (u >= 0 && u < 1) card(p, front, ku * (0.34 + 0.12 * u), i * Math.PI / 2, 64 * (int) (u * 4), FIRES, 64, argb(WHITE, near(p, front, 0.2)), false);
            leaves(s, p, front, ku * 0.6, 5, since, 0.8, 806 + i);
        }
    }

    private static double[] place(Scene s, Body b, int i) {
        double az = Math.toRadians(PLACES[i][0]), d = s.kt(b) * PLACES[i][1], c = Math.cos(az) * d, q = Math.sin(az) * d;
        return new double[]{b.x() - s.fwd[0] * c + s.side[0] * q, b.y() + 0.03, b.z() - s.fwd[2] * c + s.side[2] * q};
    }

    /** The seeds' flight, the earth they throw up and the light as they open. */
    private static void seeds(Scene s, Painter p, Body b, double t) {
        double ku = s.ku(), kt = s.kt(b);
        double[] front = s.atStart(0.3);
        for (int i = 0; i < SHOTS.length; i++) {
            double shot = SHOTS[i][0] / 60, land = SHOTS[i][1] / 60, open = SHOTS[i][2] / 60;
            double[] spot = place(s, b, i);
            if (t >= shot && t < land) {
                double k = (t - shot) / (land - shot), r = lerp(ku * 0.24, kt * SEED_SIZE, smooth(k));
                double[] apex = add(lerp(front, spot, 0.5), new double[]{0, Math.max(ku, kt) * 2.4, 0}), at = curve(front, apex, add(spot, new double[]{0, r * 0.4, 0}), k);
                seed(p, at, r, (int) Math.floor(t * 14) + 3 * i);
            }
            double since = t - land;
            if (since < 0 || t >= WILT) continue;
            double up = smooth((t - GROW) / 0.15);
            if (up < 1) seed(p, add(spot, new double[]{0, kt * SEED_SIZE * (0.35 - up), 0}), kt * SEED_SIZE, 2 + i);
            // the ring of clods
            for (int k = 0; k < 9; k++) {
                double az = 2 * Math.PI * (k + 0.3 * hash(s.seed + 813 + i, k)) / 9, half = kt * (0.17 + 0.08 * hash(s.seed + 814 + i, k)), rise = outCubic(since / 0.12);
                double wide = kt * (0.46 + PLACES[i][3] * PLACES[i][4] * 0.75 * up);
                double[] c = {spot[0] + Math.cos(az) * wide, spot[1] + half * (1.5 * rise - 0.9), spot[2] + Math.sin(az) * wide};
                card(p, c, half, 0, 32 * ((k * 3 + i) % 8), CLODS, 32, argb(WHITE, near(p, c, half)), false);
            }
            for (int k = 0; k < 7; k++) {
                double az = 2 * Math.PI * (k + 0.5) / 7, u = (since - 0.02 * (k % 3)) / 0.42;
                if (u < 0 || u >= 1) continue;
                double half = kt * 0.46, d = kt * (0.4 + 0.45 * outCubic(u));
                double[] foot = {spot[0] + Math.cos(az) * d, spot[1] + half * 0.82, spot[2] + Math.sin(az) * d};
                card(p, foot, half, 0, 64 * (int) (u * 4), SPLASHES, 64, argb(WHITE, near(p, foot, half)), false);
            }
            if (since < 0.2) p.light(add(spot, new double[]{0, kt * 0.3, 0}), kt * 0.7, YELLOW, 0.5 * (1 - since / 0.2));
            clods(s, p, add(spot, new double[]{0, kt * 0.2, 0}), kt, 9, since, 1.0, 831 + 3 * i);
            double lit = t - open;
            if (lit >= 0 && lit < 0.55) {
                double h = kt * 3.0 * outCubic(lit / 0.12), w = kt * 0.5 * quarter((0.55 - lit) / 0.2);
                pillar(p, spot, w, h, 64 * Math.floorMod((int) Math.floor(t * 14) + i, 2), LIGHTS, 64, 128, argb(WHITE, 0.94), false);
                p.light(add(spot, new double[]{0, kt * 0.35, 0}), kt * 0.9, MINT, 0.25 * quarter((0.55 - lit) / 0.2));
            }
        }
    }

    /** A seed's half width once it has landed, times kt. */
    private static final double SEED_SIZE = 0.40;

    private static void seed(Painter p, double[] at, double r, int f) {
        card(p, at, r, 0, 32 * Math.floorMod(f, 8), SEED, 32, argb(WHITE, near(p, at, r)), false);
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.04, b.z()};
        grass(s, p, b, t);
        for (int i = 0; i < PLACES.length; i++) {
            double up = t - GROW - 0.05 * i;
            if (up < 0 || t >= WILT + 0.1) continue;
            // springs up, then is torn away in the smoke
            double grow = up < 0.16 ? 1.14 * outCubic(up / 0.16) : 1 + 0.14 * Math.cos((up - 0.16) * 22) * Math.exp(-(up - 0.16) * 9), gone = 1 - smooth((t - WILT + 0.05) / 0.15);
            double size = kt * PLACES[1][3] / CAP_TEXELS;
            int r = (int) Math.round(PLACES[i][3] * kt / size);
            mushroom(p, place(s, b, i), size, (2 - grow) * Math.min(1, up / 0.1) * gone, grow * gone, r, (int) Math.round(PLACES[i][2] * kt / size), (int) Math.round(r * PLACES[i][4] * 0.62), 0.5 + 0.4 * i);
        }
        if (t >= GROW) leaves(s, p, b.at(0.6), kt * 1.5, 16, t - GROW, 1.1, 845);
        if (t < BLAST) return;
        double since = t - BLAST, flash = since < 0.08 ? since / 0.08 : 1 - (since - 0.08) / 0.4;
        // the target's own blast, then each mushroom's
        blast(p, p.onFront(b, 0.6, 0.5), kt * 2.7, since, 0.5, 0);
        beams(s, p, b.at(0.5), kt, since);
        if (flash > 0) p.lightOn(b, 0.45, kt * 1.4, YELLOW, flash);
        for (int i = 0; i < SHOTS.length; i++) blast(p, add(place(s, b, i), new double[]{0, kt * PLACES[i][2] * 0.8, 0}), kt * 1.35, t - SHOTS[i][3] / 60, 0.38, i + 1);
        double wide = 1 - smooth((t - LAST) / 0.1);
        if (since < 1.5 && wide > 0) {
            int f = since < 0.07 ? 0 : since < 0.75 ? 1 : 2;
            flat(p, feet, kt * 3.2, 0.5, 128 * (f % 2), GROUNDS + 128 * (f / 2), 128, argb(WHITE, 1), false);
        }
        leaves(s, p, b.at(0.5), kt * 2.6, 40, since, 2.2, 851);
        clods(s, p, b.at(0.2), kt * 1.4, 16, since, 1.3, 857);
        smoke(s, p, b, t - SMOKE);
        wind(s, p, b, feet, t - LAST);
    }

    /** One blast: a star of white and yellow light that tears open, over life seconds. */
    private static void blast(Painter p, double[] at, double half, double since, double life, int i) {
        if (since < 0 || since >= life) return;
        double u = since / life;
        int f = u < 0.45 ? 0 : 1;
        card(p, at, half * (0.55 + 0.45 * outCubic(u * 3)), 0.9 * i + Math.PI / 2 * f, 128 * f, STARS, 128, argb(WHITE, near(p, at, half * 0.3)), false);
    }

    /** Beams of yellow light shooting out every way above the ground. */
    private static void beams(Scene s, Painter p, double[] from, double kt, double since) {
        if (since < 0 || since >= 0.5) return;
        double u = since / 0.5;
        for (int i = 0; i < 14; i++) {
            double az = 2 * Math.PI * (i + 0.6 * hash(s.seed + 891, i)) / 14, el = Math.toRadians(4 + 70 * hash(s.seed + 892, i)), late = 0.1 * hash(s.seed + 893, i), k = clamp01((u - late) / (1 - late));
            if (k <= 0) continue;
            double[] way = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)};
            double near = kt * 4.2 * inCubic(k * 1.05), far = kt * (1.2 + 3.6 * outCubic(k * 1.6)) * (0.7 + 0.3 * hash(s.seed + 894, i));
            if (far <= near) continue;
            double[] a = add(from, mul(way, near)), b = add(from, mul(way, far));
            ribbon(p, a, b, kt * 0.26 * quarter((1 - k) / 0.4), 128 + 64 * (i % 2), LIGHTS, 64, 128, argb(WHITE, 0.94 * Math.min(near(p, a, 0.5), near(p, b, 0.5))), false);
        }
    }

    /** Grass: up all round until the wind goes over it, then more of it out to where the wind has been. */
    private static void grass(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b), wind = t - LAST, left = quarter((6.6 - t) / 0.25);
        if (t < GROW || wind > 0 && !s.hit && wind > 0.3) return;
        double reach = kt * (3.6 + 2.6 * outCubic(wind / 0.8));
        double[] see = sub(p.eye, b.feet());
        for (int i = 0; i < 74; i++) {
            double az = 2.39996 * i + 0.5 * hash(s.seed + 871, i), d = kt * (0.75 + 5.4 * Math.sqrt(i / 74.0));
            if (d > reach || t >= BLAST + 0.1 && wind <= 0.2 && d < kt * 1.7) continue;
            // short on the camera's side, and shorter still in front of the target, so it never hides it
            double side = Math.cos(az) * -s.fwd[0] + Math.sin(az) * -s.fwd[2], ahead = (Math.cos(az) * see[0] + Math.sin(az) * see[2]) / Math.max(1e-6, Math.hypot(see[0], see[2]));
            double small = (side > 0.4 ? 0.62 : 1) * (1 - 0.7 * smooth((ahead - 0.88) / 0.09));
            double from = d > kt * 3.6 ? LAST + 0.8 * (d / kt - 3.6) / 3.2 : GROW + 0.08 * d / kt, up = t - from;
            if (up <= 0) continue;
            double grow = up < 0.12 ? 1.2 * outCubic(up / 0.12) : 1 + 0.2 * Math.max(0, 1 - (up - 0.12) / 0.1);
            double h = kt * (0.60 + 0.45 * hash(s.seed + 872, i)) * grow * small, half = kt * (0.42 + 0.12 * hash(s.seed + 873, i)) * small;
            double[] foot = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
            // bent away from the target by the blast and the wind, in steps
            double push = Math.max(1 - (t - BLAST) / 0.5, wind > 0 ? 1 - wind / 0.7 : 0), lean = h * 0.5 * quarter(t < BLAST ? 0 : push) + h * 0.10 * Math.round(Math.sin(t * 4 + d * 2));
            double[] eye = sub(p.eye, foot), right = norm(new double[]{eye[2], 0, -eye[0]}), tip = {Math.cos(az) * lean / 2, h / 2, Math.sin(az) * lean / 2};
            double[] at = add(foot, tip);
            plane(p, at, mul(right, half), tip, 64 * (i % 4), TUFTS, 64, 64, argb(WHITE, left * near(p, at, half)), false);
        }
    }

    /** The widest cap's half width in texels. */
    private static final int CAP_TEXELS = 32;
    private static final Skin BARK = new Skin(new int[]{128, CAP_TOP, 64, 64}, new int[]{128, CAP_TOP, 64, 64});
    private static final int[] GILLS = {64, CAP_TOP, 64, 64}, LIP = {128, CAPS, 16, 16};
    private static final Skin CAP = new Skin(new int[]{0, CAPS, 128, 32}, new int[]{0, CAP_TOP, 64, 64}, GILLS), EDGE = new Skin(LIP, LIP, GILLS);

    /**
     * A mushroom built of boxes: a square stem, a cap r across in three steps with its corners cut, and a bright lip under it. r
     * and h are in texels of size blocks, wide is how far it is squeezed or spread as it springs up, and stem the stem's half
     * width.
     */
    private static void mushroom(Painter p, double[] base, double size, double wide, double high, int r, int h, int stem, double yaw) {
        if (wide <= 0.02 || high <= 0.02) return;
        int tall = (int) Math.round(r * 0.9), foot = h - tall;
        double[][] way = turned(yaw, 0, 0);
        way = new double[][]{mul(way[0], wide), mul(way[1], high), mul(way[2], wide)};
        int[][] cap = new int[6][];
        int under = foot;
        for (int j = 0; j < 3; j++) {
            int half = (int) Math.round(r * new double[]{1, 0.8, 0.5}[j]), in = half - Math.max(1, (int) Math.round(r * (j < 2 ? 0.2 : 0.16))), top = j == 2 ? h : foot + (int) Math.round(tall * (j == 0 ? 0.45 : 0.78));
            cap[2 * j] = new int[]{-half, under, -in, half, top, in};
            cap[2 * j + 1] = new int[]{-in, under, -half, in, top, half};
            under = top;
        }
        int c = r - Math.max(1, (int) Math.round(r * 0.2)) - 1;
        model(p, base, way, size, new int[][]{{-stem, 0, -stem, stem, foot, stem}, {-stem - 2, 0, -stem - 2, stem + 2, 5, stem + 2}, {-stem - 1, foot - 4, -stem - 1, stem + 1, foot, stem + 1}}, BARK, h, argb(WHITE, 1));
        model(p, base, way, size, cap, CAP, h, argb(WHITE, 1));
        model(p, base, way, size, new int[][]{{-r - 1, foot, -c, r + 1, foot + 2, c}, {-c, foot, -r - 1, c, foot + 2, r + 1}}, EDGE, h, argb(WHITE, 1));
    }

    /** Rose and sage smoke over the target, rolling up and shrinking away, with white glints in it. */
    private static void smoke(Scene s, Painter p, Body b, double since) {
        double kt = s.kt(b);
        if (since < 0 || since > 1.75) return;
        for (int i = 0; i < 16; i++) {
            double age = since - 0.35 * hash(s.seed + 861, i), life = 1.15;
            if (age < 0 || age >= life) continue;
            double u = age / life, az = 2 * Math.PI * (i + hash(s.seed + 862, i)) / 18, d = kt * (0.5 + 1.7 * hash(s.seed + 863, i)) * (0.5 + 0.5 * outCubic(u * 1.5));
            double half = kt * (0.55 + 0.35 * hash(s.seed + 864, i)) * Math.min(1, age / 0.1) * (1 - 0.4 * smooth((u - 0.72) / 0.28));
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.3 + 1.9 * hash(s.seed + 865, i) * outCubic(u * 1.2)), b.z() + Math.sin(az) * d};
            card(p, at, half, 0, 64 * (i % 4), SMOKES, 64, argb(WHITE, 0.94 * quarter((1 - u) / 0.2) * near(p, at, half)), false);
        }
        for (int i = 0; i < 22; i++) {
            double az = 2 * Math.PI * hash(s.seed + 866, i), d = kt * (0.4 + 2.4 * hash(s.seed + 867, i)), u = (since - 0.4 * hash(s.seed + 868, i)) / 1.1;
            if (u < 0 || u >= 1) continue;
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.2 + 2.2 * u * hash(s.seed + 869, i)), b.z() + Math.sin(az) * d};
            card(p, at, kt * 0.13 * quarter((1 - u) / 0.3), 0, 128 + 32 * (i % 4), NEEDLES, 32, argb(WHITE, near(p, at, 0.1)), false);
        }
    }

    /** The shock: a ring of green wind running out over the field, with gusts whirling inside it and leaves carried up. */
    private static void wind(Scene s, Painter p, Body b, double[] feet, double since) {
        if (b == s.target()) shock(s, p, since, GREEN, LIME, 3.6);
        if (!s.hit || since < 0 || since >= 1.3) return;
        double kt = s.kt(b), u = since / 1.3, gone = quarter((1 - u) / 0.25), r = kt * (1.5 + 3.6 * outCubic(u * 1.3)), spin = -Math.floor(since * 20) / 20 * 2.2;
        flat(p, feet, r, spin, 128, WHIRL, 128, argb(WHITE, gone), false);
        flat(p, add(feet, new double[]{0, 0.03 * kt, 0}), r * 0.56, spin * 1.7 + 1, 128, WHIRL, 128, argb(WHITE, gone), false);
        for (int i = 0; i < 6; i++) {
            double az = 2 * Math.PI * i / 6 + spin * 2.4, q = r * (0.34 + 0.07 * (i % 3));
            double[] way = {Math.cos(az), 0, Math.sin(az)}, at = {b.x() + way[0] * q, b.y() + kt * (0.15 + 0.22 * i), b.z() + way[2] * q};
            plane(p, at, new double[]{way[2] * q * 0.95, 0, -way[0] * q * 0.95}, mul(way, q * 0.5), 128 * (i % 2), GUSTS, 128, 64, argb(WHITE, gone), false);
        }
        for (int i = 0; i < 34; i++) {
            double k = clamp01((since - 0.25 * hash(s.seed + 881, i)) / 1.0);
            if (k <= 0 || k >= 1) continue;
            double az = 2 * Math.PI * hash(s.seed + 882, i) + k * 3.4, d = r * (0.35 + 0.6 * hash(s.seed + 883, i));
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.1 + 1.9 * k * hash(s.seed + 884, i)), b.z() + Math.sin(az) * d};
            leaf(p, at, kt * 0.17, i, since, gone);
        }
    }

    private static void leaf(Painter p, double[] at, double half, int i, double t, double a) {
        int k = i % 7 == 0 ? 3 : i % 3;
        card(p, at, half, Math.PI / 4 * Math.floorMod((int) Math.floor(t * 7 + i * 1.7), 8), 192 + 32 * (k % 2), CAP_TOP + 32 * (k / 2), 32, argb(WHITE, a * near(p, at, half)), false);
    }

    /** n leaves thrown out of a point k blocks across and fluttering down, over life seconds. */
    private static void leaves(Scene s, Painter p, double[] from, double k, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + salt, i)) / n, u = since / life, d = k * (0.25 + 1.0 * hash(s.seed + salt + 1, i)) * outCubic(u * 1.6);
            double y = k * (0.9 * hash(s.seed + salt + 2, i) * outCubic(u * 2) - 0.55 * u * u);
            double[] at = {from[0] + Math.cos(az) * d + 0.07 * k * Math.sin(since * 5 + i), from[1] + y, from[2] + Math.sin(az) * d};
            leaf(p, at, Math.min(0.22, 0.10 + 0.02 * k) * Math.max(1, k * 0.55) * quarter((1 - u) / 0.2), i, since, 1);
        }
    }

    /** n clods of earth thrown out of a point and falling back. */
    private static void clods(Scene s, Painter p, double[] from, double k, int n, double since, double life, long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), v = k * (0.8 + 1.8 * hash(s.seed + salt + 1, i)), y = k * (2.4 + 2.8 * hash(s.seed + salt + 2, i)) * since - 0.5 * k * 8 * since * since;
            if (y < -0.3 * k) continue;
            double half = k * (0.07 + 0.09 * hash(s.seed + salt + 1, i + 50));
            double[] at = {from[0] + Math.cos(az) * v * since, from[1] + y, from[2] + Math.sin(az) * v * since};
            card(p, at, half, Math.PI / 4 * Math.floor(since * 8 + i), 32 * (i % 8), CLODS, 32, argb(WHITE, near(p, at, half)), false);
        }
    }
}
