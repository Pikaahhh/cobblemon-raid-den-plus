package dev.raiddenplus.compat;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleFunction;

/**
 * The Tera Raid catch's timing, cameras and ball path, on the frames of Scarlet and Violet's own scene (ej_raid_hokaku01,
 * 60 a second). TeraCatchClient runs it and TeraCatchFx draws its effects. It doesn't depend on the running game.
 * <ul>
 * <li>The throw (START to THROWN): the game's recorded camera round the player (sv_raid/catch_cameras.json). The ball
 *     leaves the hand at RELEASE.</li>
 * <li>The flight (THROWN to ARRIVE): one continuous shot through a space of its own. The ball gathers a galaxy (GALAXY)
 *     that closes in (DRAWN), shines (LIGHT) and turns to crystal (CRYSTAL), then darts past the camera to the Pokémon
 *     (QUICKENS).</li>
 * <li>The capture (ARRIVE to HOVER): the ball opens (OPEN) and Cobblemon's recall beam takes the Pokémon in (BEAM to BACK),
 *     at Cobblemon's own speed.</li>
 * <li>The crystal (HOVER to FLOOR): the ball hangs in the air while its light grows (SWELL), then the crystal bursts
 *     (BURST) and the ball drops (DROP).</li>
 * <li>The ground (FLOOR on): it lands (LAND), rocks (ROCK) and clicks (Show.click).</li>
 * </ul>
 * The throw is scaled from the game's metres to fit the larger player here (BODY_K). From THROWN the ball is
 * Cobblemon's size, and K blocks make a metre.
 */
final class TeraCatchPlan {
    static final double FPS = 60;
    static final int START = 2, RELEASE = 284, THROWN = 294, GATHER = 330, AFTER = 372, GALAXY = 432, DRAWN = 548, LIGHT = 622, CRYSTAL = 643, QUICKENS = 668,
            ARRIVE = 728, PULL = 732, OPEN = 736, BEAM = 766, SUCK = 778, GONE = 802, BACK = 814, IN = 818, HOVER = 826, SWELL = 847, ZOOM = 892, BURST = 918, WIDE = 978, DROP = 1047,
            FLOOR = 1064, LAND = 1094, ROCK = 1190;
    /**
     * When the space's dark background comes in from ahead (OPENS to CLOSED_IN) and clears again the same way (FALLS to
     * GONE_AGAIN).
     */
    static final int OPENS = 284, CLOSED_IN = 300, FALLS = 680, GONE_AGAIN = 702;
    /** How many strips the background comes and goes in. */
    static final int STRIPS = 144;
    /**
     * The frames Cobblemon's beam takes to shrink a Pokémon (PokemonClientDelegate.BEAM_SHRINK_TIME, 0.4 s). It goes out
     * and comes back in half that.
     */
    private static final int SUCKED = GONE - SUCK;
    /** The ball's radius in blocks during the throw, and from THROWN on. */
    static final double SMALL = 0.16, BALL = 0.175;
    /** Blocks a metre round the ball, which is 3.8 cm in the game. */
    static final double K = BALL / 0.038;
    /** Blocks a metre across, up and out for each of the throw's shots. */
    private static final double[][] BODY_K = {{1.05, 1.10, 1.92}, {1.0, 1.2, 1.36}, {1.05, 1.16, 1.5}};
    /** How far the third shot stands to the side, in blocks. In the game the trainer leans over into it instead. */
    private static final double BESIDE = 0.42;
    /** The frame each recorded throw shot starts on. */
    private static final int[] CUTS = {2, 132, 253};
    /** Vertical lenses in degrees: the shots after the flight, and the throw and flight. */
    private static final double LENS = 40, THROW_LENS = 45.89;
    /**
     * The shortest glide, in blocks, where there is room for it, and the steepest (rise over run). A player standing close
     * throws higher to get it.
     */
    private static final double GLIDE = 3.4, STEEP = 1;
    /** The frame by which the ball is gliding along the throw's line. */
    private static final int GLIDES = 408;
    /** The share of the straight covered inside the space. The dash covers the rest. */
    private static final double INSIDE = 0.14;
    /**
     * The furthest the shot over the Pokémon may be, as Stage.k. Past this a giant is cut off so the ball doesn't get too
     * small.
     */
    private static final double FAR = 3.4;
    /**
     * Where the ball lands relative to the Pokémon, towards the camera in blocks. It lands a little behind the middle so
     * the low shot looks along the plinth.
     */
    private static final double REST_OUT = -0.35;
    /**
     * Angles the den's shots are tried from, in degrees from the throw's direction. Side views come first, with the ball on
     * the left and the Pokémon in front of it.
     */
    private static final double[] TURNS = {64, 50, 78, 38, 92, -64, -50, -78, -38, -92, 110, -110, 135, -135, 22, -22, 180};

    /**
     * How a catch goes. Ancient balls hop instead of rocking. As in the game the ball rocks once, whatever Cobblemon's
     * shake count. The scene's length follows from these, so the server can work it out too.
     */
    record Show(int shakes, boolean caught, boolean critical, boolean ancient) {
        boolean rocks() {
            return caught || shakes > 0;
        }

        /** When the ball clicks or breaks open. */
        int click() {
            return !rocks() ? ROCK : ROCK + (ancient ? 92 : 45);
        }

        int words() {
            return click() + (ancient ? 78 : 42);
        }

        int end() {
            return caught ? words() + 122 : click() + 84;
        }

        double seconds() {
            return (end() - START) / FPS;
        }
    }

    /** How far the crystal's light has grown before it bursts (0 to 1). */
    static double swell(double f) {
        return smooth(in(f, SWELL, BURST - 4));
    }

    /** What the plan needs to know about the world. */
    interface Sight {
        /** Whether a camera at cam is outside blocks with nothing between it and to. */
        boolean clear(Vec3 cam, Vec3 to);

        /** The height of the ground at or just below at, or NaN when there is none near. */
        double ground(Vec3 at);

        /** The picture's width over its height. */
        double aspect();
    }

    /** A camera: its position, direction and lens. */
    record Cam(Vec3 at, Vec3 way, double lens) {
        Vec3 right() {
            Vec3 r = way.cross(new Vec3(0, 1, 0));
            return r.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : r.normalize();
        }

        Vec3 up() {
            return right().cross(way).normalize();
        }
    }

    /**
     * The ball: its centre, radius and the direction its button faces. shown is false while the player's model draws it in
     * the hand.
     */
    record Ball(Vec3 at, double r, Vec3 front, boolean shown) {
    }

    /**
     * The set-up of the den's shots: the direction to the camera's side and its right, the overhead shot's scale and
     * target, where the ball hangs and where it lands.
     */
    private record Stage(Vec3 fwd, Vec3 side, double k, Vec3 aim, Vec3 hang, Vec3 rest) {
    }

    /**
     * The ball's flight: a curve through four points, then straight to the last. Places on it are given as the share of its
     * length covered (0 to 1).
     */
    private static final class Path {
        private static final int N = 120;
        private final Vec3 a, b, c, d, e;
        private final double reach;
        private final double[] run = new double[N + 1];
        /** The share covered at each frame from THROWN to ARRIVE. */
        private final double[] flown = new double[ARRIVE - THROWN + 1];

        /** off is how fast the ball leaves the hand, in blocks a frame. */
        Path(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 e, double reach, double off) {
            this.reach = reach;
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.e = e;
            for (int i = 1; i <= N; i++) run[i] = run[i - 1] + point(i / (double) N).distanceTo(point((i - 1) / (double) N));
            // starts at the throw's speed and eases down to the glide, goes slowly through the space, where the scenery gives the
            // speed (drift), then covers most of the rest in one dash
            double curve = run[N / 2], straight = run[N] - curve, slow = straight * INSIDE / (QUICKENS - GLIDES), eased = Math.max(0.01, curve - slow * (GLIDES - THROWN)), quick = 0, more = 0, rush = 0;
            double fall = Math.max(1.5, Math.min(16, (GLIDES - THROWN) * Math.max(0.01, off - slow) / eased - 1));
            for (int f = THROWN; f < ARRIVE; f++) {
                quick += eased(f + 0.5, fall);
                more += faster(f + 0.5);
                rush += dash(f + 0.5);
            }
            double most = Math.min(eased, Math.max(0, off - slow) * quick);   // a long flight also speeds up after the start
            for (int i = 1; i < flown.length; i++) {
                double f = THROWN + i - 0.5;
                flown[i] = flown[i - 1] + slow * (1 - smooth(in(f, QUICKENS, ARRIVE - 20))) + most * eased(f, fall) / quick + (eased - most) * faster(f) / more + straight * (1 - INSIDE) * dash(f) / rush;
            }
            for (int i = 0; i < flown.length; i++) flown[i] /= flown[flown.length - 1];
        }

        private static double eased(double f, double fall) {
            return Math.pow(1 - in(f, THROWN, GLIDES), fall);
        }

        private static double faster(double f) {
            double u = in(f, THROWN, GLIDES);
            return u * (1 - u) * (1 - u);
        }

        /** The dash's speed, 1 at its fastest. */
        private static double dash(double f) {
            return smooth(in(f, QUICKENS, QUICKENS + 24)) * (1 - smooth(in(f, QUICKENS + 24, ARRIVE + 1)));
        }

        double flown(double f) {
            double x = Math.max(0, Math.min(flown.length - 1, f - THROWN));
            int i = (int) Math.min(flown.length - 2, x);
            return flown[i] + (flown[i + 1] - flown[i]) * (x - i);
        }

        private Vec3 point(double half) {
            if (half >= 0.5) return lerp(d, e, 2 * half - 1);
            double t = 2 * half, v = 1 - t;
            return a.scale(v * v * v).add(b.scale(3 * v * v * t)).add(c.scale(3 * v * t * t)).add(d.scale(t * t * t));
        }

        private double t(double u) {
            double far = Math.max(0, Math.min(1, u)) * run[N];
            int i = 1;
            while (i < N && run[i] < far) i++;
            return (i - 1 + (run[i] > run[i - 1] ? (far - run[i - 1]) / (run[i] - run[i - 1]) : 0)) / N;
        }

        Vec3 at(double u) {
            return point(t(u));
        }

        Vec3 way(double u) {
            double v = Math.max(0.004, Math.min(0.996, u));
            return at(v + 0.004).subtract(at(v - 0.004)).normalize();
        }
    }

    final Vec3 feet, player;
    final double height, width;
    final Show show;
    /** The player's front (towards the Pokémon) and the game's +x. */
    final Vec3 front, across;
    /** How far the throw shots are pulled in towards the player to avoid blocks. 1 is the game's own distance. */
    final double near;
    final double turn;
    private final Stage stage;
    private final Path path;
    /** Where the ball opens, close in front of the Pokémon on the line from the thrower to its middle. */
    private final Vec3 goal;
    /** How far the Pokémon may reach from its middle, which is just short of goal. */
    private final double reach;
    /** The camera the ball's positions over the Pokémon are relative to. */
    private final Cam above;
    /** The last key of the ride (RIDE), matching the shot over the Pokémon. */
    private final double[] end;
    private final CatchTracks tracks;
    private final DoubleFunction<Vec3> hand;
    private final double handR;
    private final boolean inHand;

    /**
     * feet, height and width describe the Pokémon as drawn, and player is the player's feet. look is which way the player
     * faces, for when they stand on the Pokémon. hand gives the ball's place in their hand at a frame, or is null when they
     * can't be posed, and handR is its radius there.
     */
    TeraCatchPlan(CatchTracks tracks, Sight sight, Show show, Vec3 feet, double height, double width, Vec3 player, Vec3 look, @Nullable DoubleFunction<Vec3> hand,
                  double handR) {
        this.tracks = tracks;
        this.show = show;
        this.feet = feet;
        this.height = Math.max(0.2, height);
        this.width = Math.max(0.2, width);
        this.player = player;
        this.inHand = hand != null;
        this.handR = handR;
        Vec3 to = feet.subtract(player).multiply(1, 0, 1);
        if (to.lengthSqr() < 0.04) to = look.multiply(1, 0, 1);
        front = to.lengthSqr() < 1e-8 ? new Vec3(0, 0, 1) : to.normalize();
        across = new Vec3(0, 1, 0).cross(front).normalize();
        Vec3 chest = player.add(front.scale(0.55)).add(0, 1.25, 0);
        this.hand = hand != null ? hand : f -> chest;
        double pulled = 1;
        Vec3 eye = player.add(0, 1.3, 0);
        for (double k : new double[]{1, 0.85, 0.7, 0.55}) {
            pulled = k;
            boolean all = true;
            for (int f = START; f < RELEASE && all; f += 25) all = sight.clear(throwCam(f, k).at, eye);
            if (all) break;
        }
        near = pulled;
        // the throw's line, higher if a block is in its way
        int most = -1;
        Path flown = null;
        for (double higher : new double[]{0, 0.2, 0.4}) {
            Path p = path(higher);
            int good = 0, all = 0;
            for (int f = THROWN + 8; f < ARRIVE; f += 12, all++) if (sight.clear(fly(p, f + 12), fly(p, f))) good++;
            if (good > most) {
                most = good;
                flown = p;
            }
            if (good == all) break;
        }
        path = flown;
        goal = path.e;
        reach = path.reach;
        // the den's shots: the first angle with a clear view all the way through, or else the clearest
        most = -1;
        Stage best = null;
        double turned = 0;
        double[] ends = null;
        for (double t : TURNS) {
            Stage s = set(sight, turned(front.scale(-1), t));
            double[] e = end(s, t);
            int good = 0, all = 0;
            for (int f = FALLS + 4; f < ARRIVE; f += 6, all++) {   // nothing can be in the way inside the space
                Vec3 cam = riding(path, e, f).at;
                if (sight.clear(cam, fly(path, f)) && !inside(cam)) good++;
            }
            for (int f = ARRIVE; f < HOVER; f += 25, all++) if (sight.clear(over(s, f).at, goal) && !inside(over(s, f).at) && shows(over(s, f).at)) good++;
            for (int f = 860; f < DROP; f += 24, all++) if (sight.clear(round(s, f).at, s.hang)) good++;
            for (int f = FLOOR; f < ROCK; f += 30, all += 2) if (sight.clear(ground(s, f).at, dropped(s, f))) good += 2;
            if (good > most) {
                most = good;
                best = s;
                turned = t;
                ends = e;
            }
            if (good == all) break;
        }
        stage = best;
        turn = turned;
        end = ends;
        above = over(stage, 760);
    }

    /** The last key of the ride: the shot over the Pokémon at ARRIVE, mirrored when turn is negative. */
    private double[] end(Stage s, double turn) {
        Cam c = over(s, ARRIVE);
        Vec3 seen = goal.subtract(c.at);
        double far = seen.dot(c.way), tv = Math.tan(Math.toRadians(c.lens) / 2), right = turn < 0 ? -1 : 1, yaw = nearest(turnOf(front, flat(c.way)) * right);
        return new double[]{ARRIVE, yaw < -90 ? yaw + 360 : yaw, Math.toDegrees(Math.asin(c.way.y)), right * seen.dot(c.right()) / (far * tv * 16 / 9), seen.dot(c.up()) / (far * tv), far * tv / BALL, right};
    }

    /** Whether a camera at p is in or almost in the Pokémon, whose model may be half as big again as its hitbox. */
    private boolean inside(Vec3 p) {
        Vec3 d = p.subtract(feet);
        return Math.abs(d.x) < width * 0.75 + 0.6 && Math.abs(d.z) < width * 0.75 + 0.6 && d.y < height + 0.6;
    }

    Vec3 middle() {
        return feet.add(0, height * 0.5, 0);
    }

    /** The direction from the Pokémon to the den's camera. */
    Vec3 fwd() {
        return stage.fwd;
    }

    Vec3 side() {
        return stage.side;
    }

    /** The ground the ball lands on. */
    Vec3 ground() {
        return stage.rest;
    }

    /** Where the ball is on its flight at frame f. */
    Vec3 way(double f) {
        return fly(path, f);
    }

    /**
     * How far the space's contents have streamed past the ball at each frame from THROWN, in blocks on top of the ball's
     * own movement.
     */
    private static final double[] DRIFT = new double[ARRIVE - THROWN + 1];

    static {
        for (int i = 1; i < DRIFT.length; i++) {
            double f = THROWN + i - 0.5, fast = 1 - in(f, THROWN, 430);
            DRIFT[i] = DRIFT[i - 1] + (2.6 + 10 * fast * fast + 9 * smooth(in(f, 662, 686))) / FPS;
        }
    }

    static double drift(double f) {
        double x = Math.max(0, Math.min(DRIFT.length - 1, f - THROWN));
        int i = (int) Math.min(DRIFT.length - 2, x);
        return DRIFT[i] + (DRIFT[i + 1] - DRIFT[i]) * (x - i);
    }

    /** Where the ball's position at frame was has streamed to by frame f. */
    Vec3 left(double was, double f) {
        return way(f).subtract(front.scale(drift(f) - drift(was)));
    }

    /**
     * The dark background's extent in strip j at f: from and to in degrees from straight ahead (0) to behind (180), or null
     * for none.
     */
    static double @Nullable [] dark(int j, double f) {
        if (f <= OPENS || f >= GONE_AGAIN) return null;
        if (closed(f)) return new double[]{0, 180};
        double at = Math.floorMod(j, STRIPS) / 6.0, u = smooth(at - Math.floor(at));   // neighbouring strips move almost together
        double late = TeraCatchFx.rnd((int) at, 231) * (1 - u) + TeraCatchFx.rnd((int) (at + 1) % (STRIPS / 6), 231) * u, edge;
        if (f < CLOSED_IN) {
            edge = 180 * (f - OPENS - 2.4 * late) / (CLOSED_IN - OPENS - 2.4) + 24 * (TeraCatchFx.rnd(j, 232) - 0.5);
            return edge <= 0 ? null : new double[]{0, Math.min(180, edge)};
        }
        double gone = Math.max(0, (f - FALLS - 3 * late) / (GONE_AGAIN - FALLS - 3));
        edge = 180 * Math.pow(gone, 1.15) + (gone > 0 ? 16 * TeraCatchFx.rnd(j, 232) : 0);
        return edge >= 180 ? null : new double[]{edge, 180};
    }

    /** Whether any of the dark background shows at f. */
    static boolean space(double f) {
        return f > OPENS && f < GONE_AGAIN;
    }

    /** Whether the dark background covers everything at f. */
    static boolean closed(double f) {
        return f >= CLOSED_IN && f < FALLS;
    }

    /** Whether the dark background is what the camera sees along d at f. */
    boolean dark(Vec3 d, double f) {
        if (closed(f)) return true;
        double[] at = strip(d), reach = dark((int) at[0], f);
        return reach != null && at[1] > reach[0] && at[1] < reach[1];
    }

    /** The strip d is in, and its angle from straight ahead in degrees. */
    double[] strip(Vec3 d) {
        double round = Math.atan2(d.y, d.dot(across)) / (2 * Math.PI);
        return new double[]{Math.floorMod((int) Math.floor(round * STRIPS), STRIPS), Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d.normalize().dot(front)))))};
    }

    /** The horizontal direction of the glide. */
    Vec3 comes() {
        return front;
    }

    /**
     * The galaxy's disc: its two axes (right and forward as the ball flies) and its normal, tilted a little towards the
     * camera.
     */
    Vec3[] disc() {
        Vec3 ahead = comes(), right = ahead.cross(new Vec3(0, 1, 0)), n = new Vec3(0, 1, 0).add(ahead.scale(-0.05)).add(right.scale(-0.14)).normalize();
        Vec3 a = right.subtract(n.scale(right.dot(n))).normalize();
        return new Vec3[]{a, n.cross(a).normalize(), n};
    }

    Vec3 heading(double u) {
        return path.way(Math.max(0, Math.min(1, u)));
    }

    /** The share of the flight covered at frame f (0 to 1). */
    double flown(double f) {
        return path.flown(f);
    }

    /**
     * The ball's path: out of the hand, up to the throw's line, then straight at the Pokémon's middle and to just in front
     * of it. higher raises it further.
     */
    private Path path(double higher) {
        Vec3 from = passing(THROWN), mid = middle();
        double back = Math.max(1.6, mid.subtract(from).dot(front)), rise = 0.14 + higher, start, stop;
        double half = width * (0.5 + 0.2 * in(width, 3, 8));   // a giant's model reaches out of its hitbox
        while (true) {
            double flat = 1 / Math.sqrt(1 + rise * rise);
            stop = Math.min(Math.min(half / flat, height / 2 / (flat * rise)) + 0.85 + 0.12 * width, (back - 0.7) / flat);
            start = Math.max(stop + 0.3, (back - 0.30 * (back - stop * flat) * (1 - in(rise, 0.4, 0.7))) / flat);   // up to over the hand
            if (start - stop >= GLIDE) break;
            rise += 0.03;
            if (rise <= STEEP) continue;
            if (half <= width / 2) break;
            half = width / 2;   // no room in front of the Pokémon, so aim over its edge
            rise = 0.14 + higher;
        }
        Vec3 down = front.add(0, -rise, 0).normalize(), on = mid.subtract(down.scale(start)), line = on.subtract(from);
        double len = line.length();
        Vec3 off = from.subtract(passing(THROWN - 1));
        return new Path(from, from.add(off.normalize().scale(0.3 * len)), on.subtract(down.scale(0.36 * len)), on, mid.subtract(down.scale(stop)), Math.max(half, stop / Math.sqrt(1 + rise * rise) - 0.5), off.length());
    }

    /** Sets up the den's shots seen from fw, far enough away for the whole Pokémon. */
    private Stage set(Sight sight, Vec3 fw) {
        Vec3 s = new Vec3(0, 1, 0).cross(fw), by = feet.add(fw.scale(REST_OUT));
        double y = sight.ground(by), k = Math.max(0.8, Math.min(1.1, Math.max(height, width)));
        Vec3 rest = new Vec3(by.x, Double.isNaN(y) ? feet.y : y, by.z), hang = rest.add(0, 1.95, 0);
        Stage t = new Stage(fw, s, k, middle(), hang, rest);
        while (k < FAR && !(whole(t, ARRIVE, sight.aspect()) && whole(t, 760, sight.aspect()) && whole(t, IN, sight.aspect()))) {
            k = Math.min(FAR, k * 1.07);
            t = new Stage(fw, s, k, middle(), hang, rest);
        }
        for (int i = 1; i <= 18 && !(sees(over(t, ARRIVE), sight.aspect(), goal, 0.78) && shows(over(t, ARRIVE).at)); i++) t = new Stage(fw, s, k, lerp(middle(), goal, i / 10.0), hang, rest);
        return t;
    }

    private static boolean sees(Cam c, double aspect, Vec3 p, double edge) {
        Vec3 d = p.subtract(c.at);
        double a = d.dot(c.way) * Math.tan(Math.toRadians(c.lens) / 2) * edge;
        return a > 0.02 && Math.abs(d.dot(c.right())) < a * aspect && Math.abs(d.dot(c.up())) < a;
    }

    /** Whether the Pokémon doesn't block the view from cam to where the ball opens. */
    private boolean shows(Vec3 cam) {
        for (int i = 0; i < 40; i++) {
            Vec3 d = lerp(goal, cam, i / 40.0).subtract(feet);
            if (Math.abs(d.x) < reach && Math.abs(d.z) < reach && d.y > 0 && d.y < height) return false;
        }
        return true;
    }

    /** Whether the shot over the Pokémon fits all of it and the ball at f. */
    private boolean whole(Stage t, double f, double aspect) {
        Cam c = over(t, f);
        for (int i = 0; i < 8; i++)
            if (!sees(c, aspect, feet.add(t.side.scale((i & 1) == 0 ? -width / 2 : width / 2)).add(0, (i & 2) == 0 ? 0 : height, 0).add(t.fwd.scale((i & 4) == 0 ? -width / 2 : width / 2)), 0.94)) return false;
        return sees(c, aspect, goal, 0.86);
    }

    // ------------------------------------------------------------------ the cameras
    Cam camera(double f) {
        if (f < THROWN) return throwCam(f, near);
        if (f < ARRIVE) return riding(path, end, f);
        if (f < HOVER) return over(stage, f);
        if (f < FLOOR) {
            Cam a = over(stage, f), b = round(stage, f);
            double u = smooth(in(f, HOVER, 846));
            return u >= 1 ? b : new Cam(lerp(a.at, b.at, u), lerp(a.way, b.way, u).normalize(), LENS);
        }
        if (show.caught || f < show.click()) return ground(stage, f);
        Cam low = ground(stage, show.click());   // pulls back to the whole Pokémon if it broke free
        double u = smooth(in(f, show.click(), show.click() + 26));
        return new Cam(lerp(low.at, above.at, u), lerp(low.way, above.way, u).normalize(), LENS);
    }

    /** The recorded throw camera, pulled in by near. */
    private Cam throwCam(double f, double near) {
        int shot = 2;
        while (shot > 0 && f < CUTS[shot]) shot--;
        CatchTracks.Track t = tracks.cameras.get("throw" + (shot + 1));
        if (t == null) return new Cam(player.add(front.scale(2)).add(0, 1.4, 0), front.scale(-1), 46);
        double[] r = t.at(f - CUTS[shot]), k = BODY_K[shot];
        double beside = shot == 2 ? BESIDE * (1 - smooth(in(f, 283, 292))) : 0;
        Vec3 at = player.add(across.scale((r[0] * k[0] - beside) * near)).add(0, r[1] * k[1], 0).add(front.scale(r[2] * k[2] * near));
        Vec3 way = across.scale(r[3]).add(0, r[4], 0).add(front.scale(r[5])).normalize();
        return new Cam(at, way, r[6]);
    }

    /**
     * The flight camera's keys: frame, yaw from the throw's direction and pitch in degrees, the ball's place across and up
     * the picture (1 is the edge), and half the picture's height in ball radiuses. The turns up to 364 are the game's
     * recorded ones, without its cut at 325, so it stays one shot. After the crystal the camera comes round in front of the
     * ball and turns after it into the shot over the Pokémon (end).
     */
    private static final double[][] RIDE = {{294, 141, 5, 0, 0, 0}, {308, 116, 13, 0.16, 0.06, 2.78}, {325, 98, 12, 0.02, -0.04, 2.70}, {344, 80, 3, 0.04, -0.06, 2.94},
            {364, 68, -7, 0.05, -0.06, 3.33}, {378, 60, -12, 0.02, -0.05, 4.35}, {392, 54, -15, -0.06, -0.02, 5.9}, {404, 50, -17, -0.14, 0, 7.6}, {418, 47, -18, -0.23, 0.01, 10.2},
            {432, 45, -18, -0.30, 0.02, 13.0}, {446, 44, -18, -0.33, 0.02, 14.2}, {540, 48, -16, -0.28, 0.02, 11.4}, {600, 56, -12, -0.18, 0.02, 9.2}, {643, 68, -8, -0.07, 0.02, 6.6},
            {664, 75, -6, -0.02, 0.01, 4.9}, {677, 69, -6, 0.04, 0.01, 3.1}, {688, 54, -11, 0.21, 0.01, 2.25}, {704, 42, -24, -0.08, 0.06, 6.6}, {ARRIVE, 0, 0, 0, 0, 0}};

    /** How many frames the throw camera's movement carries on for. */
    private static final int KEEPS = 14;

    /** The throw's shot at f in the same form as RIDE, without the frame. */
    private double[] throwKey(double f) {
        Cam c = throwCam(f, near);
        double[] p = pass(f);
        return new double[]{Math.toDegrees(Math.atan2(c.way.dot(across), c.way.dot(front))), Math.toDegrees(Math.asin(c.way.y)), p[1], p[2], SMALL / BALL / p[3]};
    }

    /** The camera that follows the ball to the Pokémon, ending on the shot given by end. */
    private Cam riding(Path p, double[] end, double f) {
        double[][] keys = RIDE.clone();
        double[] first = throwKey(THROWN);   // starts from the throw's own shot
        keys[0] = new double[]{THROWN, first[0], first[1], first[2], first[3], first[4]};
        keys[keys.length - 1] = end;
        double[] k = keyed(keys, f);
        double since = f - THROWN, left = 1 - since / KEEPS;
        if (left > 0) {   // carries on the throw camera's movement
            double[] before = throwKey(THROWN - 0.5), now = throwKey(THROWN), next = keyed(keys, THROWN + 0.5);
            for (int i = 0; i < 5; i++) k[i] += (now[i] - before[i] - (next[i] - keys[0][i + 1])) * 2 * since * left * left;
        }
        Vec3 at = fly(p, f);
        double mirrored = 1 + (end[6] - 1) * smooth(in(f, 320, 450)), yaw = k[0] * mirrored;
        k[2] *= mirrored;
        // looks further down when a big Pokémon is far below the ball
        Vec3 down = middle().subtract(fly(p, f));
        double under = Math.toDegrees(Math.atan2(down.y, down.multiply(1, 0, 1).length())) + 8;
        double pitch = Math.toRadians(k[1] + Math.min(0, under - k[1]) * smooth(in(f, 672, 700)) * (1 - smooth(in(f, 696, ARRIVE))));
        Vec3 way = turned(front, yaw).scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0);
        double lens = THROW_LENS + (LENS - THROW_LENS) * smooth(in(f, 404, 446)), tv = Math.tan(Math.toRadians(lens) / 2), far = BALL * k[4] / tv;
        Cam c = new Cam(Vec3.ZERO, way, lens);
        at = at.subtract(way.scale(far)).subtract(c.right().scale(k[2] * far * tv * 16 / 9)).subtract(c.up().scale(k[3] * far * tv));
        double amp = f < LIGHT ? 0 : 0.012 * (1 - in(f, LIGHT + 10, QUICKENS - 8));
        return new Cam(at.add(shake(f, amp)), way, lens);
    }

    /** Wraps an angle to -180 to 180. */
    private static double nearest(double degrees) {
        return degrees - 360 * Math.round(degrees / 360);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 w = v.multiply(1, 0, 1);
        return w.lengthSqr() < 1e-10 ? new Vec3(0, 0, 1) : w.normalize();
    }

    /** The horizontal turn from a to b in degrees, as turned() takes it. */
    private static double turnOf(Vec3 a, Vec3 b) {
        return Math.toDegrees(Math.atan2(a.z * b.x - a.x * b.z, a.x * b.x + a.z * b.z));
    }

    private static Vec3 from(Vec3 anchor, Stage s, double x, double y, double z, double k) {
        return anchor.add(s.side.scale(x * k)).add(0, y * k, 0).add(s.fwd.scale(z * k));
    }

    /** The shot from above the Pokémon (the game's CAM_POS and CAM_TRG, relative to its middle). */
    private Cam over(Stage s, double f) {
        double u = in(f, 704, HOVER);
        return look(from(s.aim, s, 0.31 - 0.067 * u, 3.0 - 0.1 * u, 2.7 - 0.1 * u, s.k), from(s.aim, s, 0.016, 1.1 + 0.15 * u, 1.4 - 0.4 * u, s.k), LENS);
    }

    /** The shots round the hanging ball: in close, then far back as the crystal bursts. */
    private Cam round(Stage s, double f) {
        double x, y, z;
        if (f < ZOOM) {
            x = 0.2 + 0.03 * in(f, 843, ZOOM);
            y = -0.08;
            z = 0.594;
        } else if (f < 911) {
            double e = smooth(in(f, ZOOM, 911));
            x = 0.23 - 0.18 * e;
            y = -0.08 + 0.042 * e;
            z = 0.594 - 0.375 * e;
        } else {
            double e = 1 - Math.pow(1 - in(f, 911, WIDE), 3), g = in(f, WIDE, 1032);
            x = 0.05 + 0.4 * e + 0.02 * g;
            y = -0.038 - 0.15 * e - 0.01 * g;
            z = 0.219 + 1.25 * e + 0.054 * g;
        }
        double amp = f >= 911 && f < 927 ? 0.03 : f >= 927 && f < 974 ? 0.02 * (1 - (f - 927) / 47) : 0;
        Cam c = look(from(s.hang, s, x, y, z, K), from(s.hang, s, -0.004, 0.009, 0.002, K), LENS);
        return amp > 0 ? new Cam(c.at.add(shake(f, amp)), c.way, c.lens) : c;
    }

    /** How much of the game's camera drop to the ground is kept. */
    private static final double FALL = 0.4;

    /** The low shot of the ball on the ground, closing in at the click. */
    private Cam ground(Stage s, double f) {
        double d = in(f, 1069, 1088), u = in(f, 1099, ROCK), e = smooth(in(f, show.click(), show.click() + 16));
        d *= d;
        double out = show.ancient ? 1.35 : 1, high = show.ancient ? 0.06 : 0;   // an ancient ball hops up to a block
        double x = 0.231 + 0.069 * (1 - d) - 0.031 * u - 0.05 * e, y = 0.075 + 1.185 * FALL * (1 - d) - 0.005 * u - 0.03 * e, z = (0.681 + 0.4 * (1 - d) - 0.08 * u) * 1.22 - 0.17 * e;
        double ay = 0.03 + 1.485 * FALL * (1 - d) + 0.011 * e + high;
        Vec3 rest = s.rest.add(0, BALL, 0);
        Cam c = look(from(rest, s, x * out, y, z * out, K), from(rest, s, -0.018 + 0.004 * e, ay, -0.035, K), LENS);
        double amp = f >= LAND && f < LAND + 9 ? 0.022 * (1 - (f - LAND) / 9) : 0;
        return amp > 0 ? new Cam(c.at.add(shake(f, amp)), c.way, c.lens) : c;
    }

    // ------------------------------------------------------------------ the ball
    /** Where the ball is in the player's hand at frame f. */
    Vec3 hand(double f) {
        return hand.apply(f);
    }

    Ball ball(double f) {
        if (f < RELEASE) return new Ball(hand(f), handR, front, !inHand);
        if (f < THROWN) {
            Vec3 at = passing(f);
            double grow = in(f, RELEASE, 300);
            if (f < 288) at = lerp(hand(RELEASE - 0.01), at, smooth(in(f, RELEASE, 288)));
            return new Ball(at, handR + (SMALL - handR) * grow, turned(front, -(f - RELEASE) * 11), true);
        }
        if (f < ARRIVE) return new Ball(fly(path, f), BALL, turned(front, spin(f)), true);
        if (f < HOVER + 20) {
            Vec3 at = taking(f), to = flat(middle().subtract(at));   // the button faces the Pokémon until it is in
            double u = smooth(in(f, IN + 2, HOVER + 20));
            return new Ball(at, BALL, turned(stage.fwd, turnOf(stage.fwd, to) * (1 - u) + 12 * u), true);
        }
        Vec3 button = turned(stage.fwd, 12);
        if (f < DROP) {
            double trembles = f < BURST ? 0.0075 * in(f, ZOOM - 24, BURST - 6) : 0;
            return new Ball(stage.hang.add(0, 0.03 * Math.sin((f - HOVER - 20) * 0.09) * (1 - in(f, DROP - 20, DROP)), 0).add(shake(f, trembles)), BALL, button, true);
        }
        return new Ball(dropped(stage, f), BALL, button, true);
    }

    /**
     * How far the ball has spun from the player's front, in degrees. It slows down to show its button to the camera as a
     * crystal, then to the Pokémon.
     */
    private double spin(double f) {
        if (f < LIGHT + 10) return -110 - 5.5 * (Math.min(f, GALAXY) - THROWN) - 3 * Math.max(0, f - GALAXY);
        double from = shown(684), to = from + nearest(turnOf(front, flat(middle().subtract(goal))) - from), shown = shown(f);
        return shown + (to - shown) * smooth(in(f, 684, ARRIVE));
    }

    /** The turn that points the button roughly at the camera. */
    private double shown(double f) {
        return turnOf(front, flat(riding(path, end, f).way)) + 204 - 48 * in(f, LIGHT + 10, QUICKENS);
    }

    private static Vec3 fly(Path p, double f) {
        return p.at(p.flown(f));
    }

    /** The ball's position as it takes the Pokémon in, then moves to where it hangs. */
    private Vec3 taking(double f) {
        return lerp(goal, stage.hang, smooth(in(f, HOVER, HOVER + 20)));
    }

    private static Vec3 dropped(Stage s, double f) {
        double low = s.rest.y + BALL, u = in(f, DROP, FLOOR), v = in(f, 1068, LAND);
        double y = f < FLOOR ? s.hang.y - (s.hang.y - low) * 0.6 * u * u : low + 1.76 * FALL * K * (1 - v * v);
        return new Vec3(s.rest.x, y, s.rest.z);
    }

    /**
     * The ball passing the camera after the throw: frame, place across and up the picture (1 is the edge), and its share of
     * the picture's height. Matched by eye to the game, where the path is part of the player's animation.
     */
    private static final double[][] PASS = {{284, 0.10, 0, 0.17}, {287, 0.48, 0, 0.20}, {291, 0.52, 0.02, 0.24}, {296, 0.48, 0.10, 0.28}};

    private static double[] pass(double f) {
        int i = 0;
        while (i < PASS.length - 2 && f >= PASS[i + 1][0]) i++;
        double u = smooth(in(f, PASS[i][0], PASS[i + 1][0]));
        double[] p = new double[4];
        for (int k = 1; k < 4; k++) p[k] = PASS[i][k] + (PASS[i + 1][k] - PASS[i][k]) * u;
        return p;
    }

    private Vec3 passing(double f) {
        double[] p = pass(f);
        Cam c = throwCam(f, near);
        double tv = Math.tan(Math.toRadians(c.lens) / 2), far = SMALL / (p[3] * tv);
        return c.at.add(c.way.scale(far)).add(c.right().scale(p[1] * far * tv * 16 / 9)).add(c.up().scale(p[2] * far * tv));
    }

    /** The scale Cobblemon draws the Pokémon at as its beam takes it in or a broken ball lets it out (1 is full size). */
    double size(double f) {
        if (!show.caught && f >= show.click()) return in(f, show.click(), show.click() + SUCKED);
        return 1 - in(f, SUCK, GONE);
    }

    /** How far Cobblemon's beam reaches out of the ball (0 to 1). */
    static double reach(double f) {
        return f < GONE ? in(f, BEAM, SUCK) : 1 - in(f, GONE, BACK);
    }

    /** The far end of the beam. */
    Vec3 drawn(double f) {
        return lerp(feet.add(0, height * 0.5 * (1 - in(f, SUCK, GONE)), 0), ball(f).at, in(f, GONE, BACK));
    }

    /**
     * Whether to draw the Pokémon or its beam at f. False when the camera would be inside it, which happens with the
     * biggest ones up close.
     */
    boolean out(double f) {
        if (f >= THROWN && f < ARRIVE) {
            Cam c = camera(f);
            if (closed(f) || inside(c.at) || space(f) && dark(middle().subtract(c.at), f)) return false;
        }
        return f >= THROWN && f < IN || !show.caught && f >= show.click();
    }

    // ------------------------------------------------------------------ helpers
    /** How far f is from a to b (0 to 1). */
    static double in(double f, double a, double b) {
        return Math.max(0, Math.min(1, (f - a) / (b - a)));
    }

    static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** Interpolates rows of {frame, values...} at frame f, on a smooth curve that never overshoots them. */
    private static double[] keyed(double[][] keys, double f) {
        int i = 0, n = keys.length;
        while (i < n - 2 && f >= keys[i + 1][0]) i++;
        double[] a = keys[Math.max(0, i - 1)], b = keys[i], c = keys[i + 1], d = keys[Math.min(n - 1, i + 2)], out = new double[b.length - 1];
        double h = c[0] - b[0], u = in(f, b[0], c[0]), v = 1 - u;
        for (int k = 1; k < b.length; k++) {
            double m0 = slope(a, b, c, k) * h, m1 = slope(b, c, d, k) * h;
            out[k - 1] = b[k] * v * v * (1 + 2 * u) + c[k] * u * u * (1 + 2 * v) + m0 * u * v * v - m1 * u * u * v;
        }
        return out;
    }

    private static double slope(double[] a, double[] b, double[] c, int k) {
        if (a == b || b == c) return 0;
        double p = (b[k] - a[k]) / (b[0] - a[0]), q = (c[k] - b[k]) / (c[0] - b[0]);
        return p * q <= 0 ? 0 : 2 * p * q / (p + q);
    }

    static Vec3 lerp(Vec3 a, Vec3 b, double u) {
        return a.add(b.subtract(a).scale(u));
    }

    /** Rotates a flat direction by degrees, from +z towards +x as the game turns its ball. */
    static Vec3 turned(Vec3 v, double degrees) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
    }

    private static Cam look(Vec3 cam, Vec3 at, double lens) {
        Vec3 d = at.subtract(cam);
        return new Cam(cam, d.lengthSqr() < 1e-10 ? new Vec3(0, 0, 1) : d.normalize(), lens);
    }

    /** A camera shake offset of up to amp, changing every two frames. */
    private static Vec3 shake(double f, double amp) {
        return switch ((int) (f / 2) & 3) {
            case 0 -> new Vec3(amp, 0, 0);
            case 1 -> new Vec3(0, -amp, 0);
            case 2 -> new Vec3(-amp, 0, amp * 0.5);
            default -> new Vec3(0, amp, -amp * 0.5);
        };
    }
}
