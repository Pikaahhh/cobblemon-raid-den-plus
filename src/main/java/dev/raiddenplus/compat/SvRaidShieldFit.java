package dev.raiddenplus.compat;

import java.util.Arrays;

/** Fits the Tera shield's sphere round the points of a boss as drawn. */
public final class SvRaidShieldFit {
    public static final double ROOM = 1.22;
    public static final double DROP = 0.06;
    public static final double LEAST_ROOM = 1.03;
    public static final double MOST = 7.0;
    private static final double UNDER = 0.5;
    private static final int ANGLES = 37;

    private final double[] reach = new double[ANGLES];
    private final double[] core = new double[ANGLES];
    private boolean any;
    public double bodyTop = Double.NaN;
    public double crownTop = Double.NaN;
    public double wide;
    public int frames;

    public SvRaidShieldFit() {
        Arrays.fill(reach, Double.NEGATIVE_INFINITY);
        Arrays.fill(core, Double.NEGATIVE_INFINITY);
    }

    private static double angle(int i) {
        return Math.PI * (i / (double) (ANGLES - 1) - 0.5);
    }

    private static final double[] COS = new double[ANGLES];
    private static final double[] SIN = new double[ANGLES];

    static {
        for (int i = 0; i < ANGLES; i++) {
            COS[i] = Math.cos(angle(i));
            SIN[i] = Math.sin(angle(i));
        }
    }

    public boolean empty() {
        return !any;
    }

    public void add(double x, double y, double z, boolean crown, double trunk) {
        double out = Math.sqrt(x * x + z * z);
        if (!Double.isFinite(out) || !Double.isFinite(y)) return;
        any = true;
        y = Math.max(y, -UNDER);
        boolean inner = crown || out <= trunk;
        wide = Math.max(wide, out);
        if (crown) {
            crownTop = Double.isNaN(crownTop) ? y : Math.max(crownTop, y);
        } else {
            bodyTop = Double.isNaN(bodyTop) ? y : Math.max(bodyTop, y);
        }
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

    private static double needs(double[] reach, double middle) {
        double r = 0;
        for (int i = 0; i < ANGLES; i++) {
            r = Math.max(r, reach[i] - middle * SIN[i]);
        }
        return r * 1.001;
    }

    private double[] tightest() {
        double[] of = Double.isInfinite(core[0]) ? reach : core;
        double lo = -of[0];
        double hi = of[ANGLES - 1];
        for (int k = 0; k < 60; k++) {
            double a = lo + (hi - lo) / 3;
            double b = hi - (hi - lo) / 3;
            if (needs(of, a) <= needs(of, b)) {
                hi = b;
            } else {
                lo = a;
            }
        }
        double middle = (lo + hi) / 2;
        return new double[]{middle, needs(of, middle)};
    }

    public double least(double middle) {
        return Math.max(needs(Double.isInfinite(core[0]) ? reach : core, middle), Math.min(MOST, needs(reach, middle))) * LEAST_ROOM;
    }

    public record Keep(double off, double low, double high) {
        double from(double middle) {
            return Math.hypot(off, middle < low ? low - middle : middle > high ? middle - high : 0);
        }
    }

    public double[] sphere(Iterable<Keep> keep) {
        double[] tight = tightest();
        double middle = tight[0] - tight[1] * DROP;
        double near = Double.POSITIVE_INFINITY;
        double all = needs(reach, middle);
        for (Keep k : keep) {
            near = Math.min(near, k.from(middle));
        }
        double radius = Math.max(tight[1] * ROOM, all * LEAST_ROOM);
        double trunk = tight[1] * (1 + DROP) * LEAST_ROOM;
        return new double[]{middle, Math.max(trunk, Math.min(radius, Math.min(MOST, near))), all, near};
    }
}
