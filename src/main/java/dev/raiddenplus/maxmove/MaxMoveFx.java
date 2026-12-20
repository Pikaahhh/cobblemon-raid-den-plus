package dev.raiddenplus.maxmove;

import java.util.Arrays;
import java.util.Comparator;

/**
 * The shared building blocks for the Max Move effects, which follow the beats of Sword's effects in a Minecraft style. Plain Java with
 * no Minecraft types, so the server can read each move's length from it for the battle's hold (MaxMoves).
 * <ul>
 * <li>{@link Scene}: the user and its targets as they stand (feet, height, width), the direction from the user to its first target,
 *     the move, whether it landed, and a seed. A landed move ends with the shock over the field (Sword's eg7xx_shock sequences).</li>
 * <li>{@link Painter}: pixel-art quads from textures/max_move/atlas.png (CELL texels per cell, nearest filtered): camera-facing
 *     sprites, flat pieces on the ground, upright pillars turned to the camera, ribbons between two points, and textured blocks. Each
 *     quad is either blended or additive, full bright and depth tested. Animated cells ({@link #ANIMS}) step through their frames on
 *     the move's clock (Move.play).</li>
 * <li>Sizes: everything at the user is measured in its height ({@link Scene#ku}) and everything at a target in {@link Scene#kt}, the
 *     target's height but never less than about half the user's. As in Sword, a giant's Max Move on a small Pokémon still towers
 *     over it, so the moves work for a giant on a raid boss, a giant on one its own size, and two normal-sized Pokémon alike.</li>
 * <li>Brightness moves in quarter steps, like particle frames, and so do pulsing sizes, so nothing reads as a smooth gradient.</li>
 * </ul>
 * Each {@link Move} (all listed in MaxMoveList) gives its length, beats, sounds and camera shots (MaxMoveCam), and draws itself each
 * frame from the time since it started.
 */
public final class MaxMoveFx {
    /**
     * The atlas layout: CELLS cells across and ROWS down, CELL texels each. The first BASE are the cells below in id order, the
     * rest the animated cells' later frames ({@link #ANIMS}). These fill the first SHARED rows. The rows below hold pieces bigger
     * than a cell ({@link Painter#piece}).
     * <p>The file cuts those rows into pages of PAGE rows set side by side, so the texture is never taller than 4096. Only
     * {@link #uv(double, double, double, double)} deals with the pages.
     */
    public static final int CELL = 32, CELLS = 8, SHARED = 32, ROWS = 768, PAGE = 128, SIZE = CELL * CELLS, BASE = 64;
    private static final int WIDTH = SIZE * ((ROWS + PAGE - 1) / PAGE), HEIGHT = CELL * PAGE;
    public static final int SOLID = 0, GLOW = 1, RING = 2, SHOCK = 3, FLASH = 4, SPARK = 5, PUFF = 6, DISC = 7,
            FIREBALL = 8, FLAME = 9, FIREPUFF = 10, BLOBS = 11, SPLASH = 12, SHARD = 13, STREAK = 14, CRACK = 15,
            BOLT = 16, BEAM = 17, WAVE = 18, DROP = 19, SWIRL = 20, WIND = 21, CLOUD = 22, HEX = 23,
            LEAF = 24, BUTTERFLY = 25, MUSHROOM = 26, TREE = 27, ROCK = 28, ICE = 29, STEEL = 30, BUBBLE = 31,
            STAR = 32, FIST = 33, WISP = 34, VORTEX = 35, PSY = 36, WING = 37, SPIKE = 38, CHAIR = 39,
            BOOT = 40, CUP = 41, POT = 42, POISON = 43, GRASS = 44, SAND = 45, HAIL = 46, RAYS = 47,
            SHIELD = 48, BURST = 49, STORM = 50, CAP = 51,
            POP = 52, SLUDGE = 53, POOL = 54, SPLAT = 55, GOO = 56, ICEBALL = 57;

    /**
     * The animated cells, done Minecraft's way: a strip of frames played at a frame rate, like its water and lava. Each entry is {cell,
     * frames, frames per second}. Frame 0 is the cell itself and the rest follow on from BASE in table order. A cell with a rate loops
     * on the move's clock wherever it is drawn (Painter.clock, offset by Painter.phase so pieces side by side don't move in step); one
     * with rate 0 plays once, stepped by hand ({@link Painter#once}). The frames follow the flipbooks and flowing textures of each
     * move's own Sword effect:
     * <ul>
     * <li>WAVE: water running up the column; BEAM: the same water running along the beam to its head.</li>
     * <li>BUBBLE: a wobbling bubble outline, POP its burst; SPLAT: a splash breaking up; GOO: sludge breaking into drops.</li>
     * <li>BLOBS: each lump a wobbling blob; SLUDGE: Max Ooze's pools with their surface drifting; POOL: Max Geyser's water over the
     *     field; POISON: a flow running up the crystals.</li>
     * <li>FLAME: Max Flare's flame tongue, its 8 frames' outlines taken down to the cell with flat steps inside; FIREBALL and
     *     FIREPUFF: Max Flare's fire flowing up through them.</li>
     * <li>BOLT: four bolt shapes; SPARK: four sparks; BURST: Max Knuckle's hit breaking up, played once. WISP, SWIRL, VORTEX, PSY,
     *     WIND, CLOUD (with its lightning), STORM, HEX, SHIELD, ICE, STEEL, SPIKE and RAYS run a flowing texture over the cell.</li>
     * <li>DROP (Max Geyser's cluster of drops), STAR, BUTTERFLY and GRASS stay still, as Sword has no animated texture for them (Max
     *     Flutterby flaps its butterflies' card instead).</li>
     * </ul>
     */
    public static final int[][] ANIMS = {
            {WAVE, 8, 12}, {BEAM, 8, 15}, {BUBBLE, 8, 10}, {POP, 4, 0}, {BLOBS, 8, 8}, {SLUDGE, 8, 8}, {POOL, 8, 10},
            {POISON, 8, 10}, {SPLAT, 8, 0}, {GOO, 8, 0},
            {FLAME, 8, 14}, {FIREBALL, 8, 10}, {FIREPUFF, 8, 10},
            {BOLT, 4, 20}, {SPARK, 4, 12}, {WISP, 8, 10}, {SWIRL, 8, 12}, {VORTEX, 8, 10}, {PSY, 8, 10}, {WIND, 8, 12},
            {CLOUD, 8, 10}, {STORM, 8, 6}, {HEX, 8, 8}, {SHIELD, 8, 8}, {ICE, 8, 8}, {STEEL, 8, 8}, {SPIKE, 8, 10}, {RAYS, 8, 10},
            {BURST, 4, 0}};

    /** Per base cell: where its frames after the first start, how many it has (0: not animated) and its rate. */
    private static final int[] FIRST = new int[BASE], FRAMES = new int[BASE], RATE = new int[BASE];

    /** A cell already picked (a frame, or a cell kept still): drawn as it is, not stepped on the clock. */
    public static final int STILL = 1 << 16;

    static {
        int next = BASE;
        for (int[] a : ANIMS) {
            FIRST[a[0]] = next;
            FRAMES[a[0]] = a[1];
            RATE[a[0]] = a[2];
            next += a[1] - 1;
        }
        if (next > CELLS * SHARED) throw new IllegalStateException("max move atlas: " + next + " cells");
    }

    /** Frame f (wrapped) of a cell (the cell itself when it isn't animated), marked STILL. */
    public static int frameOf(int cell, int f) {
        cell &= ~STILL;
        int n = cell < BASE ? FRAMES[cell] : 0;
        if (n <= 1) return cell | STILL;
        f = Math.floorMod(f, n);
        return (f == 0 ? cell : FIRST[cell] + f - 1) | STILL;
    }

    /** Receives quads: corners a, b, c, d (12 numbers in world blocks), their UVs (8, atlas 0 to 1), an ARGB colour multiplied with
     *  the cell's, and whether it is additive or blended. */
    public interface Sink {
        void quad(double[] p, float[] uv, int argb, boolean add);
    }

    /** A Pokémon: its feet, and height and width in blocks as drawn (hitbox, scale and Dynamax). reach holds how far the drawn model
     *  extends forward from its centre, one value per height band from the bottom up, measured on the client by MaxMoveReach; null
     *  when not measured, in which case the box's half width is used. */
    public record Body(double x, double y, double z, double h, double w, double[] reach) {
        public Body(double x, double y, double z, double h, double w) {
            this(x, y, z, h, w, null);
        }

        public double[] at(double up) {
            return new double[]{x, y + h * up, z};
        }

        /** How far its front is from its centre at a height (a share of h): the furthest its drawn body reaches forward in the bands
         *  round that height, so effects in front of it start outside it. Never less than FRONT_LEAST of its width. */
        public double front(double up) {
            return front(up, 0);
        }

        /** Its drawn half width: the furthest its model reaches out, or the box's half width if that is more. The camera keeps clear
         *  of this rather than the box, which can be much smaller than the model. */
        public double half() {
            double most = w * 0.5;
            if (reach != null) for (double r : reach) if (!Double.isNaN(r)) most = Math.max(most, r);
            return most;
        }

        /** Its front over the heights from up - span to up + span (shares of h, at least one band each way), for placing something
         *  that tall in front of it. */
        public double front(double up, double span) {
            if (reach == null || reach.length == 0) return w * 0.5;
            int n = reach.length;
            double half = Math.max(span, 1.0 / n);
            int lo = (int) Math.floor((up - half) * n), hi = (int) Math.floor((up + half) * n);
            double most = Double.NEGATIVE_INFINITY, all = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (Double.isNaN(reach[i])) continue;
                all = Math.max(all, reach[i]);
                if (i >= Math.max(0, lo) && i <= Math.min(n - 1, hi)) most = Math.max(most, reach[i]);
            }
            if (most == Double.NEGATIVE_INFINITY) most = all == Double.NEGATIVE_INFINITY ? w * 0.5 : all;
            return Math.max(most, w * FRONT_LEAST);
        }

        public double[] feet() {
            return new double[]{x, y, z};
        }
    }

    /** Nothing bright is drawn within NEAR_EYE blocks of the camera, fading in over NEAR_FADE more. A glow's half size is at most
     *  GLOW_MOST of its distance from the camera, about a third of the frame's height at the moves' fields of view. */
    public static final double NEAR_EYE = 2.0, NEAR_FADE = 1.0, GLOW_MOST = 0.18;

    /** A Pokémon's front is never closer to its centre than this share of its width, for bands where only a thin neck is. */
    public static final double FRONT_LEAST = 0.35;

    /** Where a move starts on its user (Scene.atStart): half its drawn height up, clear of its front over MIDDLE_SPAN of it each way. */
    public static final double MIDDLE = 0.5, MIDDLE_SPAN = 0.25;

    /** One Max Move playing: the user, its targets, the move, whether it landed, and a seed for its scatter. */
    public static final class Scene {
        public final String move;
        public final Body user;
        public final Body[] targets;
        /** Every other Pokémon nearby (other raiders' Pokémon, the boss when it isn't a target). The camera keeps out of them too
         *  (MaxMoveCam.clear); nothing is drawn on them. */
        public final Body[] others;
        public final boolean hit;
        public final long seed;
        /** Flat unit vectors: from the user to its first target (its own facing when alone), and that direction's right. */
        public final double[] fwd, side;
        /** Flat distance from the user to its first target (0 when alone). */
        public final double dist;

        public Scene(String move, Body user, Body[] targets, boolean hit, long seed, double userYaw) {
            this(move, user, targets, new Body[0], hit, seed, userYaw);
        }

        public Scene(String move, Body user, Body[] targets, Body[] others, boolean hit, long seed, double userYaw) {
            this.move = move;
            this.user = user;
            this.targets = targets;
            this.others = others;
            this.hit = hit;
            this.seed = seed;
            Body t = targets.length > 0 ? targets[0] : null;
            double dx = t == null ? 0 : t.x - user.x, dz = t == null ? 0 : t.z - user.z, d = Math.sqrt(dx * dx + dz * dz);
            if (t == null || d < 0.5) {
                // alone (Max Guard) or on top of each other: use its facing (Minecraft's yaw: 0 is +z, 90 is -x)
                dx = -Math.sin(Math.toRadians(userYaw));
                dz = Math.cos(Math.toRadians(userYaw));
                d = t == null ? 0 : d;
                double n = Math.sqrt(dx * dx + dz * dz);
                fwd = new double[]{dx / n, 0, dz / n};
            } else {
                fwd = new double[]{dx / d, 0, dz / d};
            }
            side = new double[]{-fwd[2], 0, fwd[0]};
            dist = d;
        }

        /** The first target (the user when it has none). */
        public Body target() {
            return targets.length > 0 ? targets[0] : user;
        }

        /** The user's size unit in blocks. */
        public double ku() {
            return Math.max(1.0, user.h);
        }

        /** A target's size unit in blocks: its height, but at least 0.45 of the user's and at least 1.2. */
        public double kt(Body b) {
            return Math.max(1.2, Math.max(b.h, user.h * 0.45));
        }

        public double kt() {
            return kt(target());
        }

        /** A point just in front of the user's drawn body, towards its target: up (times its height), margin past its front and right
         *  (times ku). Used where Sword puts a charge, a muzzle flash or the start of a shot, so it is never inside the body. */
        public double[] atFront(double up, double margin, double right) {
            return atFront(up, margin, right, 0);
        }

        /** Where a move starts (its muzzle, a beam's or shot's start, a charge): the middle of the user's drawn body, half its drawn
         *  height up (MaxMoveReach measures it, so a Dynamax giant drawn far taller than its box counts at its real size) and at its
         *  drawn middle across (where MaxMovesClient puts its Body), margin (times ku) out past its drawn front over at least
         *  MIDDLE_SPAN each way, so nothing bulging just above or below the middle leaves it inside the body. */
        public double[] atStart(double margin) {
            return atStart(margin, 0);
        }

        /** The same for something span of its height tall each way. */
        public double[] atStart(double margin, double span) {
            return atFront(MIDDLE, margin, 0, Math.max(span, MIDDLE_SPAN));
        }

        /** The same for something span of its height tall each way (a disc, a spiral, a shield), clear of its front over all those
         *  heights. */
        public double[] atFront(double up, double margin, double right, double span) {
            double k = ku(), out = user.front(up, span) + margin * k;
            return new double[]{user.x + fwd[0] * out + side[0] * right * k, user.y + user.h * up, user.z + fwd[2] * out + side[2] * right * k};
        }
    }

    /** The shared hit sound every damaging Max Move plays as it strikes (Move.cues, sounds/max_move/hit.ogg), and how far into it its
     *  loudest point is, in seconds. */
    public static final String HIT_SOUND = "hit";
    public static final double HIT_PEAK = 0.1;

    /** A named beat of a move and its time in seconds. Names starting "hit:" and "shock" also drive hurts(). */
    public record Beat(String name, double at) {
    }

    /** A sound cue: the event (raid_den_plus:max_move.&lt;name&gt;), its time in seconds, and whether it always plays, only when the move
     *  landed (HIT) or only when it didn't (MISS). */
    public record Cue(String sound, double at, int when) {
        public static final int ALWAYS = 0, HIT = 1, MISS = -1;
    }

    /** One Max Move's whole sequence. */
    public abstract static class Move {
        public final String id, name;
        public final int sword;
        public final double length;

        protected Move(String id, String name, int sword, double length) {
            this.id = id;
            this.name = name;
            this.sword = sword;
            this.length = length;
        }

        public abstract Beat[] beats();

        /** When the user lets the move go, in seconds; MaxMovesClient plays the user's attack animation then. */
        public abstract double launch();

        /** When the targets are struck, in seconds: the "hit:" beat and the shock after it. Each target's hurt animation plays then. */
        public double[] hurts() {
            double hit = -1, shock = -1;
            for (Beat b : beats()) {
                if (hit < 0 && b.name().startsWith("hit:")) hit = b.at();
                else if (hit >= 0 && shock < 0 && b.name().startsWith("shock") && b.at() > hit + 0.3) shock = b.at();
            }
            return hit < 0 ? new double[0] : shock < 0 ? new double[]{hit} : new double[]{hit, shock};
        }

        public abstract Cue[] sounds();

        /** Its own sounds plus the shared hit sound, in time order. The hit is the Dynamax hit Sword's short Max Moves play as they
         *  strike, timed so its loudest point (HIT_PEAK in) falls on the first "hit:" beat, and only played when the move landed. */
        public final Cue[] cues() {
            Cue[] own = sounds();
            double[] h = hurts();
            if (h.length == 0) return own;
            Cue[] all = Arrays.copyOf(own, own.length + 1);
            all[own.length] = new Cue(HIT_SOUND, Math.max(0, h[0] - HIT_PEAK), Cue.HIT);
            Arrays.sort(all, Comparator.comparingDouble(Cue::at));
            return all;
        }

        public abstract MaxMoveCam.Shot[] shots();

        /** Draws this frame's quads, t seconds in. */
        public abstract void draw(Scene s, double t, Painter p);

        /** Draws on the move's clock, so the animated cells step with t; MaxMoveRenderer draws through this. */
        public final void play(Scene s, double t, Painter p) {
            p.clock = t;
            p.phase = 0;
            draw(s, t, p);
        }
    }

    private MaxMoveFx() {
    }

    /** Draws one frame into a sink, given the camera position and its right and up unit vectors. */
    public static final class Painter {
        public final Sink out;
        public final double[] eye, right, up;
        /** The move's clock in seconds, which the animated cells loop on, and how far through a loop (0 to 1) the next pieces drawn
         *  are offset, set per piece so a ring of them doesn't move in step. */
        public double clock, phase;

        public Painter(Sink out, double[] eye, double[] right, double[] up) {
            this.out = out;
            this.eye = eye;
            this.right = right;
            this.up = up;
        }

        /** The frame an animated cell shows now (its loop on the clock, ahead by phase); a still or unanimated cell as it is. */
        public int frame(int cell) {
            if ((cell & STILL) != 0 || cell >= BASE || FRAMES[cell] <= 1 || RATE[cell] <= 0) return cell;
            return frameOf(cell, (int) Math.floor(clock * RATE[cell] + phase * FRAMES[cell]));
        }

        /** The frame of a cell u of the way through it (0 to 1), played once: a splash breaking up, a bubble popping. */
        public int once(int cell, double u) {
            int n = cell < BASE ? FRAMES[cell] : 1;
            return frameOf(cell, Math.min(n - 1, (int) Math.floor(clamp01(u) * n)));
        }

        /** A cell's first frame, kept still (a big aura that shouldn't wobble). */
        public int still(int cell) {
            return cell | STILL;
        }

        /** A camera-facing cell, half blocks across. */
        public void sprite(int cell, double[] at, double half, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            quad(cell, at, mul(right, half), mul(up, half), argb, add);
        }

        /** A camera-facing cell, half across, rotated ang radians on screen. */
        public void spin(int cell, double[] at, double half, double ang, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            double c = Math.cos(ang), s = Math.sin(ang);
            double[] a = add(mul(right, c * half), mul(up, s * half)), b = add(mul(right, -s * half), mul(up, c * half));
            quad(cell, at, a, b, argb, add);
        }

        /** A camera-facing cell stretched to halfW across and halfH up. */
        public void card(int cell, double[] at, double halfW, double halfH, int argb, boolean add) {
            if (halfW <= 0 || halfH <= 0 || (argb >>> 24) < 3) return;
            quad(cell, at, mul(right, halfW), mul(up, halfH), argb, add);
        }

        /** A cell lying flat, half across, turned ang radians about the vertical. */
        public void flat(int cell, double[] at, double half, double ang, int argb, boolean add) {
            if (half <= 0 || (argb >>> 24) < 3) return;
            double c = Math.cos(ang), s = Math.sin(ang);
            quad(cell, at, new double[]{c * half, 0, s * half}, new double[]{-s * half, 0, c * half}, argb, add);
        }

        /** A cell standing up from base, height tall and halfW across, turned to the camera about the vertical, its bottom at base. */
        public void pillar(int cell, double[] base, double halfW, double height, int argb, boolean add) {
            if (halfW <= 0 || height <= 0 || (argb >>> 24) < 3) return;
            double dx = eye[0] - base[0], dz = eye[2] - base[2], n = Math.sqrt(dx * dx + dz * dz);
            double[] across = n < 1e-6 ? right : new double[]{dz / n, 0, -dx / n};
            double[] mid = {base[0], base[1] + height / 2, base[2]};
            quad(cell, mid, mul(across, halfW), new double[]{0, height / 2, 0}, argb, add);
        }

        /** A cell standing up from base facing way (a flat unit vector), halfW across and height tall: a fixed wall in the world. */
        public void wall(int cell, double[] base, double[] way, double halfW, double height, int argb, boolean add) {
            if (halfW <= 0 || height <= 0 || (argb >>> 24) < 3) return;
            double[] across = {-way[2], 0, way[0]};
            double[] mid = {base[0], base[1] + height / 2, base[2]};
            quad(cell, mid, mul(across, halfW), new double[]{0, height / 2, 0}, argb, add);
        }

        /** A cell in the plane through at with half axes a and b, such as a shield face or a ring facing a direction. */
        public void plane(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
            if ((argb >>> 24) < 3) return;
            quad(cell, at, a, b, argb, add);
        }

        /** A cell stretched from a to b, halfW wide, turned to the camera about its length (beams, streaks, bolts), u along it. */
        public void ribbon(int cell, double[] a, double[] b, double halfW, int argb, boolean add) {
            if (halfW <= 0 || (argb >>> 24) < 3) return;
            double[] d = sub(b, a);
            double len = len(d);
            if (len < 1e-6) return;
            double[] mid = mul(add(a, b), 0.5);
            double[] across = cross(d, sub(eye, mid));
            double n = len(across);
            across = n < 1e-6 ? right : mul(across, halfW / n);
            quad(cell, mid, mul(d, 0.5), across, argb, add);
        }

        /** A textured block: centre c, half sizes hx, hy, hz on its own axes (turned yaw about the vertical, then pitch about its x),
         *  faces shaded like Minecraft's blocks (BLOCK_SHADES), blended. */
        public void block(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb) {
            block(cell, c, hx, hy, hz, yaw, pitch, argb, BLOCK_SHADES);
        }

        /** A textured block with its own face shades: {top, bottom, x sides, z sides}, for example a cloud with a lighter underside. */
        public void block(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb, double[] shades) {
            if ((argb >>> 24) < 3) return;
            double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
            double[] ax = {cy, 0, sy}, az0 = {-sy, 0, cy};
            double[] ay = add(mul(new double[]{0, 1, 0}, cp), mul(az0, sp)), az = add(mul(az0, cp), mul(new double[]{0, -1, 0}, sp));
            double[][] n = {mul(ax, hx), mul(ay, hy), mul(az, hz)};
            for (int f = 0; f < 6; f++) {
                int k = f / 2;
                double[] face = f % 2 == 0 ? n[k] : mul(n[k], -1);
                double[] at = add(c, face);
                // only the faces turned towards the camera
                if (dot(face, sub(eye, at)) <= 0) continue;
                double s = k == 1 ? (f % 2 == 0 ? shades[0] : shades[1]) : k == 0 ? shades[2] : shades[3];
                quad(cell, at, n[(k + 1) % 3], n[(k + 2) % 3], shade(argb, s), false);
            }
        }

        /** Only a block's far faces (turned away from the camera), blended and unshaded. Drawn a little bigger than a block, it shows
         *  only round the block's edges, giving a glowing rim that follows its shape. */
        public void shell(int cell, double[] c, double hx, double hy, double hz, double yaw, double pitch, int argb) {
            if ((argb >>> 24) < 3) return;
            double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
            double[] ax = {cy, 0, sy}, az0 = {-sy, 0, cy};
            double[] ay = add(mul(new double[]{0, 1, 0}, cp), mul(az0, sp)), az = add(mul(az0, cp), mul(new double[]{0, -1, 0}, sp));
            double[][] n = {mul(ax, hx), mul(ay, hy), mul(az, hz)};
            for (int f = 0; f < 6; f++) {
                int k = f / 2;
                double[] face = f % 2 == 0 ? n[k] : mul(n[k], -1);
                double[] at = add(c, face);
                if (dot(face, sub(eye, at)) > 0) continue;
                quad(cell, at, n[(k + 1) % 3], n[(k + 2) % 3], argb, false);
            }
        }

        /** A low faceted dome over base: around by up flat faces (few, so it looks blocky), radius r, height h, turned about the
         *  vertical, with the whole cell on each face. */
        public void dome(int cell, double[] base, double r, double h, int around, int up, double turn, int argb, boolean add) {
            if (r <= 0 || h <= 0 || (argb >>> 24) < 3) return;
            float[] c = uv(frame(cell));
            float[] uvs = {c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]};
            for (int j = 0; j < up; j++) {
                double p0 = Math.PI / 2 * j / up, p1 = Math.PI / 2 * (j + 1) / up;
                for (int i = 0; i < around; i++) {
                    double a0 = turn + 2 * Math.PI * i / around, a1 = turn + 2 * Math.PI * (i + 1) / around;
                    double[] q = new double[12];
                    double[][] pts = {{a0, p0}, {a1, p0}, {a1, p1}, {a0, p1}};
                    for (int k = 0; k < 4; k++) {
                        double rr = r * Math.cos(pts[k][1]);
                        q[k * 3] = base[0] + Math.cos(pts[k][0]) * rr;
                        q[k * 3 + 1] = base[1] + h * Math.sin(pts[k][1]);
                        q[k * 3 + 2] = base[2] + Math.sin(pts[k][0]) * rr;
                    }
                    out.quad(q, uvs, argb, add);
                }
            }
        }

        /** A raw quad: the cell over the parallelogram at ± a ± b. */
        public void quad(int cell, double[] at, double[] a, double[] b, int argb, boolean add) {
            float[] c = uv(frame(cell));
            double[] p = {
                    at[0] - a[0] - b[0], at[1] - a[1] - b[1], at[2] - a[2] - b[2],
                    at[0] + a[0] - b[0], at[1] + a[1] - b[1], at[2] + a[2] - b[2],
                    at[0] + a[0] + b[0], at[1] + a[1] + b[1], at[2] + a[2] + b[2],
                    at[0] - a[0] + b[0], at[1] - a[1] + b[1], at[2] - a[2] + b[2]};
            out.quad(p, new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb, add);
        }

        /**
         * Draws the atlas's texels (x0, y0) to (x1, y1) on four corners (12 numbers): bottom left, bottom right, top right, top
         * left. Pulled in slightly from the edges so neighbouring pieces don't bleed in.
         */
        public void piece(double[] corners, double x0, double y0, double x1, double y1, int argb, boolean add) {
            if ((argb >>> 24) < 3) return;
            double edge = Math.ceil(y0 / HEIGHT + 1e-9) * HEIGHT;
            if (edge < y1) {
                // it runs over the foot of a page, so draw the two parts separately
                double k = (edge - y0) / (y1 - y0);
                double[] above = corners.clone(), below = corners.clone();
                for (int d = 0; d < 3; d++) {
                    above[d] = below[9 + d] = corners[9 + d] + (corners[d] - corners[9 + d]) * k;
                    above[3 + d] = below[6 + d] = corners[6 + d] + (corners[3 + d] - corners[6 + d]) * k;
                }
                piece(above, x0, y0, x1, edge, argb, add);
                piece(below, x0, edge, x1, y1, argb, add);
                return;
            }
            double e = 0.02;
            float[] c = uv(x0 + e, y0 + e, x1 - e, y1 - e);
            out.quad(corners, new float[]{c[0], c[3], c[2], c[3], c[2], c[1], c[0], c[1]}, argb, add);
        }

        /** How visible something at a point is given its distance from the camera: not at all within NEAR_EYE blocks, fully from
         *  NEAR_FADE beyond that, so nothing flashes across the whole screen. */
        public double nearFade(double[] at) {
            return Math.max(0, Math.min(1, (len(sub(at, eye)) - NEAR_EYE) / NEAR_FADE));
        }

        /** A half size capped at GLOW_MOST of its distance from the camera, so it covers no more than about a third of the frame. */
        public double fit(double[] at, double half) {
            return Math.min(half, GLOW_MOST * len(sub(at, eye)));
        }

        /**
         * A glow at a user's front (Scene.atFront) in a torn, flickering ring. Close front-on shots put it right at the camera, so
         * its size is capped by fit() and it fades near the eye.
         */
        public void glow(double[] at, double half, int rgb, double a) {
            half = fit(at, half);
            light(at, half * 0.8, rgb, a);
            MaxMoveKit.corona(this, at, half * 1.25, clock, argb(mixRgb(rgb, 0xFFFFFF, 0.3), quarter(a) * nearFade(at)));
        }

        /** A light on a Pokémon's body at up (times its height), moved out of the body towards the camera so the body doesn't hide it. */
        public void lightOn(Body b, double up, double half, int rgb, double a) {
            double[] at = onFront(b, up, Math.min(0.5, half / Math.max(0.3, b.h())));
            light(at, half * kept(b.at(up), at), rgb, a);
        }

        /** The scale for something moved from one point to another nearer the camera, so it keeps its size on screen. */
        public double kept(double[] from, double[] to) {
            return Math.min(1, len(sub(to, eye)) / Math.max(1e-3, len(sub(from, eye))));
        }

        /** A point on the camera side of a Pokémon at a height (a share of its height), just outside its drawn body, so a flash or glow
         *  there isn't hidden inside it. */
        public double[] onFront(Body b, double up) {
            return onFront(b, up, 0);
        }

        /** The same for something span of its height tall each way: moved out past the whole body (as a box as wide as its front
         *  reaches) so none of it covers the effect. */
        public double[] onFront(Body b, double up, double span) {
            double[] at = b.at(up), toEye = norm(sub(eye, at));
            double reach = Math.max(b.w() * 0.5, b.front(up, span));
            return add(at, mul(toEye, reach * (Math.abs(toEye[0]) + Math.abs(toEye[2])) + 0.1));
        }

        /** A light at a point: the GLOW cell and a brighter core, faded out near the camera (nearFade). */
        public void light(double[] at, double half, int rgb, double a) {
            a *= nearFade(at);
            if (a <= 0.01) return;
            sprite(GLOW, at, half, argb(rgb, quarter(a) * 0.9), true);
            sprite(GLOW, at, half * 0.45, argb(mixRgb(rgb, 0xFFFFFF, 0.6), quarter(a)), true);
        }
    }

    /** Minecraft's block shading: top full, bottom half, the x sides 0.6, the z sides 0.8. */
    public static final double[] BLOCK_SHADES = {1.0, 0.5, 0.6, 0.8};

    /** A cell's UVs (u0, v0, u1, v1), inset slightly from its edges; works for a frame or a cell marked STILL. */
    public static float[] uv(int cell) {
        cell &= ~STILL;
        double e = 0.02;
        int x = (cell % CELLS) * CELL, y = (cell / CELLS) * CELL;
        return uv(x + e, y + e, x + CELL - e, y + CELL - e);
    }

    /**
     * The UVs (u0, v0, u1, v1) of the atlas's texels (x0, y0) to (x1, y1), which must all be on one page (Painter.piece splits
     * those that aren't).
     */
    private static float[] uv(double x0, double y0, double x1, double y1) {
        double page = Math.floor(Math.min(y0, y1) / HEIGHT), x = page * SIZE, y = page * HEIGHT;
        return new float[]{(float) ((x + x0) / WIDTH), (float) ((y0 - y) / HEIGHT), (float) ((x + x1) / WIDTH), (float) ((y1 - y) / HEIGHT)};
    }

    /**
     * The ending every Max Move finishes on (MaxMoveKit.ending), since seconds after it starts, spreading out to reach (times kt).
     * rgb and edge are the colours when MaxMoveKit has no look for the move. Only drawn when the move landed.
     */
    public static void shock(Scene s, Painter p, double since, int rgb, int edge, double reach) {
        MaxMoveKit.ending(s, p, since, MaxMoveKit.look(s.move, rgb, edge), reach);
    }

    /** The same with a look of the move's own. */
    public static void shock(Scene s, Painter p, double since, MaxMoveKit.Look look, double reach) {
        MaxMoveKit.ending(s, p, since, look, reach);
    }

    /** n embers or sparks rising round a point (within radius r, up to height h), each living life seconds, cycling through the
     *  colours. t is the move's clock; they are spawned between from and to. */
    public static void rising(Scene s, Painter p, double[] base, double r, double h, int n, double life, double t, double from, double to, int cell,
                              double half, int[] colours, long salt) {
        rising(s, p, base, r, h, n, life, t, from, to, cell, half, colours, salt, 0.95);
    }

    /** rising with each sprite at the given alpha (bubbles still burst at full). */
    public static void rising(Scene s, Painter p, double[] base, double r, double h, int n, double life, double t, double from, double to, int cell,
                              double half, int[] colours, long salt, double alpha) {
        if (t < from || t > to + life) return;
        for (int i = 0; i < n; i++) {
            double born = from + (to - from) * hash(s.seed + salt, i);
            double age = (t - born) / life;
            if (age < 0 || age >= 1) continue;
            double az = 2 * Math.PI * hash(s.seed + salt + 1, i), rr = r * Math.sqrt(hash(s.seed + salt + 2, i));
            double[] at = {base[0] + Math.cos(az) * rr * (1 + 0.3 * age), base[1] + h * age * (0.6 + 0.4 * hash(s.seed + salt + 3, i)), base[2] + Math.sin(az) * rr * (1 + 0.3 * age)};
            p.phase = hash(s.seed + salt + 4, i);
            if (cell == BUBBLE && age >= POP_AT) {
                // a bubble bursts at its full size at the end of its rise
                p.sprite(p.once(POP, (age - POP_AT) / (1 - POP_AT)), at, half * 1.15, argb(colours[i % colours.length], 0.95), true);
                continue;
            }
            double size = cell == BUBBLE ? half : half * (3 - Math.floor(age * 3)) / 3;
            p.sprite(cell, at, size, argb(colours[i % colours.length], alpha), true);
        }
        p.phase = 0;
    }

    /** How far through its rise a bubble bursts (rising). */
    static final double POP_AT = 0.72;

    /** A burst of n pieces thrown out from at (speed in blocks per second, gravity g), since seconds ago, each living life seconds. */
    public static void burst(Scene s, Painter p, double[] at, double speed, double g, int n, double since, double life, int cell, double half,
                             int[] colours, boolean add, long salt) {
        if (since < 0 || since > life) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), el = Math.asin(2 * hash(s.seed + salt + 1, i) - 1) * 0.85;
            double v = speed * (0.55 + 0.45 * hash(s.seed + salt + 2, i));
            double d = v * since * (1 - 0.35 * since / life);
            double[] q = {at[0] + Math.cos(el) * Math.cos(az) * d, at[1] + Math.abs(Math.sin(el)) * d - 0.5 * g * since * since, at[2] + Math.cos(el) * Math.sin(az) * d};
            double size = half * (0.6 + 0.4 * hash(s.seed + salt + 3, i)) * (3 - Math.floor(since / life * 3)) / 3;
            p.phase = hash(s.seed + salt + 5, i);
            p.spin(cell, q, size, Math.floor((hash(s.seed + salt + 4, i) * 4 + since * 6)) * Math.PI / 2 * 0.5, argb(colours[i % colours.length], add ? 0.9 : 1), add);
        }
        p.phase = 0;
    }

    public static int argb(int rgb, double a) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | (rgb & 0xFFFFFF);
    }

    /** Multiplies the colour's alpha by a. */
    public static int fade(int argb, double a) {
        int al = (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, a)));
        return al << 24 | (argb & 0xFFFFFF);
    }

    static int shade(int argb, double k) {
        int r = (int) ((argb >> 16 & 255) * k), g = (int) ((argb >> 8 & 255) * k), b = (int) ((argb & 255) * k);
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static int mixRgb(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }

    /** Rounds x (0 to 1) up to the next quarter, for stepped brightness. */
    public static double quarter(double x) {
        return Math.ceil(Math.max(0, Math.min(1, x)) * 4 - 1e-9) / 4;
    }

    /** 1 between a and b, easing in over fadeIn and out over fadeOut seconds, in quarter steps. */
    public static double window(double t, double a, double b, double fadeIn, double fadeOut) {
        if (t < a || t > b) return 0;
        double in = fadeIn <= 0 ? 1 : Math.min(1, (t - a) / fadeIn), out = fadeOut <= 0 ? 1 : Math.min(1, (b - t) / fadeOut);
        return quarter(Math.min(in, out));
    }

    public static double clamp01(double x) {
        return Math.max(0, Math.min(1, x));
    }

    public static double smooth(double x) {
        x = clamp01(x);
        return x * x * (3 - 2 * x);
    }

    public static double smoother(double x) {
        x = clamp01(x);
        return x * x * x * (x * (6 * x - 15) + 10);
    }

    public static double outCubic(double x) {
        x = clamp01(x);
        double y = 1 - x;
        return 1 - y * y * y;
    }

    public static double inCubic(double x) {
        x = clamp01(x);
        return x * x * x;
    }

    public static double lerp(double a, double b, double k) {
        return a + (b - a) * k;
    }

    public static double[] lerp(double[] a, double[] b, double k) {
        return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    public static double hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    public static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    public static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    public static double[] mul(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    public static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    public static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    public static double[] norm(double[] a) {
        double n = len(a);
        return n < 1e-9 ? new double[]{0, 0, 1} : mul(a, 1 / n);
    }

    public static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** A point u of the way along a quadratic curve from a to b with control point c. */
    public static double[] curve(double[] a, double[] c, double[] b, double u) {
        double v = 1 - u;
        return new double[]{v * v * a[0] + 2 * v * u * c[0] + u * u * b[0], v * v * a[1] + 2 * v * u * c[1] + u * u * b[1], v * v * a[2] + 2 * v * u * c[2] + u * u * b[2]};
    }
}
