package dev.raiddenplus.compat;

import java.util.Arrays;

/**
 * Fits the Tera shield's sphere round the points of a boss as drawn (its posed model and Tera crown, fed by SvRaidShieldSize).
 * Plain maths with no game state. The sphere's centre sits on the boss's upright axis, so the boss can turn without the sphere
 * moving, and a point only counts by its distance from the axis and its height over the feet. Each frame's points are kept as
 * the furthest reach in {@link #ANGLES} directions from straight down to straight up, which merges cleanly over frames.
 * <p>
 * Proportions follow Scarlet and Violet's Charizard raid: the sphere's top a fifth of its radius over the crown, its sides just
 * past the wings and its bottom well under the plinth. So the trunk (within the hitbox's width of the axis) and the crown get
 * {@link #ROOM} times their tightest sphere, lowered by {@link #DROP}, while wings, arms and tails only have to fit inside. The
 * radius is capped at {@link #MOST} and by the nearest raider's Pokémon ({@link Keep}), so the tips of the widest wings and tails
 * may poke through; the trunk and crown never do.
 */
public final class SvRaidShieldFit {
    /** The sphere's radius over the tightest one's, and how far its middle is let down (in tightest radii). */
    public static final double ROOM = 1.22, DROP = 0.06;
    /** The least room round anything drawn. */
    public static final double LEAST_ROOM = 1.03, MOST = 7.0;
    /** Parts under the plinth's top by more than this are in the rock, out of sight. */
    private static final double UNDER = 0.5;
    private static final int ANGLES = 37;

    /** The furthest reach of everything, and of the trunk and crown. */
    private final double[] reach = new double[ANGLES], core = new double[ANGLES];
    private boolean any;
    /** The top of the boss's body and of its crown over the feet (NaN: not seen), and the furthest either reaches from the axis. */
    public double bodyTop = Double.NaN, crownTop = Double.NaN, wide;
    public int frames;

    public SvRaidShieldFit() {
        Arrays.fill(reach, Double.NEGATIVE_INFINITY);
        Arrays.fill(core, Double.NEGATIVE_INFINITY);
    }

    private static double angle(int i) {
        return Math.PI * (i / (double) (ANGLES - 1) - 0.5);
    }

    private static final double[] COS = new double[ANGLES], SIN = new double[ANGLES];

    static {
        for (int i = 0; i < ANGLES; i++) {
            COS[i] = Math.cos(angle(i));
            SIN[i] = Math.sin(angle(i));
        }
    }

    public boolean empty() {
        return !any;
    }

    /** A point drawn, from the boss's feet (blocks, y up); trunk: how far from the axis the boss's trunk goes. */
    public void add(double x, double y, double z, boolean crown, double trunk) {
        double out = Math.sqrt(x * x + z * z);
        if (!Double.isFinite(out) || !Double.isFinite(y)) return;
        any = true;
        y = Math.max(y, -UNDER);
        boolean inner = crown || out <= trunk;
        wide = Math.max(wide, out);
        if (crown) crownTop = Double.isNaN(crownTop) ? y : Math.max(crownTop, y);
        else bodyTop = Double.isNaN(bodyTop) ? y : Math.max(bodyTop, y);
        for (int i = 0; i < ANGLES; i++) {
            double far = out * COS[i] + y * SIN[i];
            reach[i] = Math.max(reach[i], far);
            if (inner) core[i] = Math.max(core[i], far);
        }
    }

    public void add(SvRaidShieldFit other) {
        if (other == null || !other.any) return;
        any = true;
        wide = Math.max(wide, other.wide);
        frames += other.frames;
        if (!Double.isNaN(other.bodyTop)) bodyTop = Double.isNaN(bodyTop) ? other.bodyTop : Math.max(bodyTop, other.bodyTop);
        if (!Double.isNaN(other.crownTop)) crownTop = Double.isNaN(crownTop) ? other.crownTop : Math.max(crownTop, other.crownTop);
        for (int i = 0; i < ANGLES; i++) {
            reach[i] = Math.max(reach[i], other.reach[i]);
            core[i] = Math.max(core[i], other.core[i]);
        }
    }

    /** The radius a sphere with its middle this high needs to hold what reaches this far. */
    private static double needs(double[] reach, double middle) {
        double r = 0;
        for (int i = 0; i < ANGLES; i++) r = Math.max(r, reach[i] - middle * SIN[i]);
        // the directions are 5 degrees apart, so a point between two is seen a little short
        return r * 1.001;
    }

    /** The trunk's and crown's tightest sphere: its middle's height over the feet and its radius. */
    private double[] tightest() {
        double[] of = Double.isInfinite(core[0]) ? reach : core;
        double lo = -of[0], hi = of[ANGLES - 1];
        for (int k = 0; k < 60; k++) {
            double a = lo + (hi - lo) / 3, b = hi - (hi - lo) / 3;
            if (needs(of, a) <= needs(of, b)) hi = b;
            else lo = a;
        }
        double middle = (lo + hi) / 2;
        return new double[]{middle, needs(of, middle)};
    }

    /** The least radius that holds everything with its middle this high, up to MOST (never less than the trunk and crown need). */
    public double least(double middle) {
        return Math.max(needs(Double.isInfinite(core[0]) ? reach : core, middle), Math.min(MOST, needs(reach, middle))) * LEAST_ROOM;
    }

    /** What the sphere may not swallow: how far off (flat) its near side is and between what heights over the boss's feet. */
    public record Keep(double off, double low, double high) {
        double from(double middle) {
            return Math.hypot(off, middle < low ? low - middle : middle > high ? middle - high : 0);
        }
    }

    /** The shield's sphere: its middle's height over the feet, its radius, what it needs to hold everything, and how near the nearest
     *  Keep is (infinite: none). */
    public double[] sphere(Iterable<Keep> keep) {
        double[] tight = tightest();
        double middle = tight[0] - tight[1] * DROP, near = Double.POSITIVE_INFINITY, all = needs(reach, middle);
        for (Keep k : keep) near = Math.min(near, k.from(middle));
        double radius = Math.max(tight[1] * ROOM, all * LEAST_ROOM), trunk = tight[1] * (1 + DROP) * LEAST_ROOM;
        return new double[]{middle, Math.max(trunk, Math.min(radius, Math.min(MOST, near))), all, near};
    }
}
