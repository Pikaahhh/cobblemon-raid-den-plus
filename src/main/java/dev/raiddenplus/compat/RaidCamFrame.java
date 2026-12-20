package dev.raiddenplus.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Camera maths that keeps whole Pokémon in the picture, whatever their size. Used by RaidCamShots and maxmove.MaxMoveCam.
 * It has no Minecraft types, so it can be run outside the game.
 * <p>A shot whose subjects don't fit is pulled back along its line, or its lens is widened up to {@link #LENS_MOST}. Both
 * the start and the pushed-in end of a shot are checked.
 */
public final class RaidCamFrame {
    /** The share of the half picture subjects must stay inside. */
    public static final double FILL = 0.9;
    /** The widest lens a fitted shot may use (vertical degrees). */
    public static final double LENS_MOST = 72;
    /** The steepest a fitted shot may look up, in degrees. Past this it is pulled back instead. */
    public static final double MOST_UP = 20;
    /** The furthest a shot is pulled back: times its distance from its pivot, and in blocks. */
    public static final double BACK_MOST = 5, BACK_MOST_BLOCKS = 110;
    static final double BACK_STEP = 1.06;

    private RaidCamFrame() {
    }

    /** A point or direction, in blocks. */
    public record V(double x, double y, double z) {
        public static final V ZERO = new V(0, 0, 0), UP = new V(0, 1, 0);

        public V add(V o) {
            return new V(x + o.x, y + o.y, z + o.z);
        }

        public V add(double ax, double ay, double az) {
            return new V(x + ax, y + ay, z + az);
        }

        public V sub(V o) {
            return new V(x - o.x, y - o.y, z - o.z);
        }

        public V scale(double k) {
            return new V(x * k, y * k, z * k);
        }

        public double dot(V o) {
            return x * o.x + y * o.y + z * o.z;
        }

        public V cross(V o) {
            return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
        }

        public double length() {
            return Math.sqrt(x * x + y * y + z * z);
        }

        public double lengthSqr() {
            return x * x + y * y + z * z;
        }

        public V normalize() {
            double l = length();
            return l < 1e-9 ? ZERO : scale(1 / l);
        }

        public V lerp(V o, double u) {
            return new V(x + (o.x - x) * u, y + (o.y - y) * u, z + (o.z - z) * u);
        }

        public double distanceTo(V o) {
            return sub(o).length();
        }

        /** The horizontal unit vector, or -z when there is no horizontal part. */
        public V flat() {
            V h = new V(x, 0, z);
            return h.lengthSqr() < 1e-9 ? new V(0, 0, -1) : h.normalize();
        }

        public V withY(double ny) {
            return new V(x, ny, z);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "(%.1f %.1f %.1f)", x, y, z);
        }
    }

    /** A Pokémon or trainer as drawn: its feet, height and width in blocks. */
    public record Body(V feet, double h, double w) {
        public V at(double share) {
            return feet.add(0, h * share, 0);
        }

        public double x() {
            return feet.x();
        }

        public double y() {
            return feet.y();
        }

        public double z() {
            return feet.z();
        }

        public double size() {
            return Math.max(h, w);
        }
    }

    /** The points of a body that must be in the picture: feet, middle and top, at its centre and both sides. */
    public static List<V> points(Body b, V eye) {
        List<V> out = new ArrayList<>(8);
        V side = b.feet().sub(eye).flat();
        side = new V(-side.z(), 0, side.x()).scale(b.w() * 0.5);
        out.add(b.feet());
        out.add(b.at(1));
        for (double share : new double[] {0, 0.5, 1}) {
            V p = b.at(share);
            out.add(p.add(side));
            out.add(p.sub(side));
        }
        return out;
    }

    /** The camera's forward, right and up, or null when it looks straight up or down. */
    static V[] axes(V eye, V look) {
        V f = look.sub(eye).normalize();
        V r = f.cross(V.UP);
        if (r.lengthSqr() < 1e-9) return null;
        r = r.normalize();
        return new V[] {f, r, r.cross(f)};
    }

    /** The vertical lens in degrees that fits these bodies inside FILL, or infinity when one is behind the eye. */
    public static double need(V eye, V look, List<Body> of, double aspect) {
        V[] ax = axes(eye, look);
        if (ax == null) return Double.POSITIVE_INFINITY;
        double most = 0;
        for (Body b : of) {
            for (V p : points(b, eye)) {
                V to = p.sub(eye);
                double z = to.dot(ax[0]);
                if (z < 0.3) return Double.POSITIVE_INFINITY;
                most = Math.max(most, Math.max(Math.abs(to.dot(ax[2]) / z), Math.abs(to.dot(ax[1]) / z) / aspect));
            }
        }
        return Math.toDegrees(2 * Math.atan(most / FILL));
    }

    /** Whether these bodies fit inside FILL with this lens. */
    public static boolean fits(V eye, V look, double lens, List<Body> of, double aspect) {
        return need(eye, look, of, aspect) <= lens + 1e-6;
    }

    /** Where a point is on screen, from the top left (0 to 1 each), or NaN when it is behind the eye. */
    public static double[] onScreen(V eye, V look, double lens, double aspect, V p) {
        V[] ax = axes(eye, look);
        V to = p.sub(eye);
        double z = ax == null ? -1 : to.dot(ax[0]);
        if (z < 1e-3) return new double[] {Double.NaN, Double.NaN};
        double tv = Math.tan(Math.toRadians(lens) / 2), th = tv * aspect;
        return new double[] {0.5 + to.dot(ax[1]) / z / th * 0.5, 0.5 - to.dot(ax[2]) / z / tv * 0.5};
    }

    /** The point to look at that centres these bodies in the picture. */
    public static V centred(V eye, List<Body> of) {
        V mid = V.ZERO;
        int n = 0;
        for (Body b : of) {
            mid = mid.add(b.at(0.5));
            n++;
        }
        if (n == 0) return eye.add(0, 0, 10);
        mid = mid.scale(1.0 / n);
        double far = Math.max(1, mid.distanceTo(eye));
        V f = mid.sub(eye).normalize();
        if (f.lengthSqr() < 1e-9) return eye.add(0, 0, 10);
        double yaw = Math.atan2(f.x(), f.z()), pitch = Math.asin(Math.max(-1, Math.min(1, f.y())));
        for (int i = 0; i < 6; i++) {
            V fw = way(yaw, pitch);
            V[] ax = axes(eye, eye.add(fw));
            if (ax == null) break;
            double lx = Double.POSITIVE_INFINITY, hx = Double.NEGATIVE_INFINITY, ly = Double.POSITIVE_INFINITY, hy = Double.NEGATIVE_INFINITY;
            boolean behind = false;
            for (Body b : of) {
                for (V p : points(b, eye)) {
                    V to = p.sub(eye);
                    double z = to.dot(ax[0]);
                    if (z < 0.05) {
                        behind = true;
                        continue;
                    }
                    double x = to.dot(ax[1]) / z, y = to.dot(ax[2]) / z;
                    lx = Math.min(lx, x);
                    hx = Math.max(hx, x);
                    ly = Math.min(ly, y);
                    hy = Math.max(hy, y);
                }
            }
            if (behind || lx > hx) break;
            double dx = Math.atan((lx + hx) / 2), dy = Math.atan((ly + hy) / 2);
            // right is +x on screen, which lowers this yaw
            yaw -= dx;
            pitch += dy;
            pitch = Math.max(-1.45, Math.min(1.45, pitch));
            if (Math.abs(dx) < 1e-4 && Math.abs(dy) < 1e-4) break;
        }
        return eye.add(way(yaw, pitch).scale(far));
    }

    private static V way(double yaw, double pitch) {
        return new V(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    public static double upAngle(V eye, V look) {
        V d = look.sub(eye);
        return Math.toDegrees(Math.atan2(d.y(), Math.hypot(d.x(), d.z())));
    }

    /**
     * A shot before fitting: the eye, what it looks at, the point it pushes in towards and how far, its lens, its subjects
     * and the pivot it is pulled back from.
     */
    public record Style(V eye, V look, V pushTo, double push, double lens, List<Body> of, V pivot, String name) {
        V end(V from) {
            return from.lerp(pushTo, push);
        }
    }

    /** A shot ready to check against the world. fitted is true when it was moved or widened. */
    public record Fit(V from, V to, V look, double lens, List<Body> of, String name, boolean fitted) {
    }

    /** Whether the shot fits without changes, at its start and end. */
    public static boolean fitsAsIs(Style s, double aspect) {
        V to = s.end(s.eye);
        return fits(s.eye, s.look, s.lens, s.of, aspect) && fits(to, s.look, s.lens, s.of, aspect);
    }

    /** The lens needed from this eye when looking at the middle of the subjects, with that look put in lookOut. */
    private static double needCentred(Style s, V eye, double aspect, V[] lookOut) {
        V look = centred(eye, s.of);
        lookOut[0] = look;
        if (upAngle(eye, look) > MOST_UP) return Double.POSITIVE_INFINITY;
        return Math.max(need(eye, look, s.of, aspect), need(s.end(eye), look, s.of, aspect));
    }

    /**
     * The ways to fit a shot: first pulled back with its own lens, then from closer in with a wider one. Empty when neither
     * works within the limits.
     */
    public static List<Fit> fitted(Style s, double aspect) {
        List<Fit> out = new ArrayList<>(2);
        V pivot = s.pivot.withY(s.eye.y());
        V back = s.eye.sub(pivot);
        double len = back.length();
        if (len < 1e-6) return out;
        double most = Math.min(BACK_MOST, Math.max(1, BACK_MOST_BLOCKS / len));
        V[] look = new V[1];
        boolean moved = true;
        for (double k = 1; k <= most + 1e-9; k *= BACK_STEP) {
            V eye = pivot.add(back.scale(k));
            if (needCentred(s, eye, aspect, look) <= s.lens) {
                out.add(new Fit(eye, s.end(eye), look[0], s.lens, s.of, s.name + (k < 1.001 ? ", looking at their middle" : String.format(Locale.ROOT, ", pulled back x%.2f", k)), true));
                moved = k >= 1.001;
                break;
            }
        }
        // a wider lens, only worth trying if the first had to move
        if (moved) {
            for (double k = 1; k <= most + 1e-9; k *= BACK_STEP) {
                V eye = pivot.add(back.scale(k));
                double need = needCentred(s, eye, aspect, look);
                if (need <= LENS_MOST) {
                    double lens = Math.max(s.lens, Math.ceil(need));
                    if (lens > s.lens + 0.5)
                        out.add(new Fit(eye, s.end(eye), look[0], lens, s.of, s.name + String.format(Locale.ROOT, ", lens widened to %.0f%s", lens,
                                k < 1.001 ? "" : String.format(Locale.ROOT, ", pulled back x%.2f", k)), true));
                    break;
                }
            }
        }
        return out;
    }

    /** Every shot that fits as it is, in order, then the fitted versions of the rest. */
    public static List<Fit> expand(List<Style> styles, double aspect) {
        List<Fit> out = new ArrayList<>();
        for (Style s : styles) if (fitsAsIs(s, aspect)) out.add(new Fit(s.eye, s.end(s.eye), s.look, s.lens, s.of, s.name, false));
        for (Style s : styles) if (!fitsAsIs(s, aspect)) out.addAll(fitted(s, aspect));
        return out;
    }

    /** Re-aims a shot whose eye was moved, widening its lens as needed. */
    public static Fit refit(Fit f, V from, V to, double aspect) {
        V look = centred(from, f.of());
        double need = Math.max(need(from, look, f.of(), aspect), need(to, look, f.of(), aspect));
        double lens = Math.min(LENS_MOST, Math.max(f.lens(), Double.isFinite(need) ? Math.ceil(need) : LENS_MOST));
        if (fits(from, f.look(), f.lens(), f.of(), aspect) && fits(to, f.look(), f.lens(), f.of(), aspect)) return new Fit(from, to, f.look(), f.lens(), f.of(), f.name(), f.fitted());
        return new Fit(from, to, look, lens, f.of(), f.name(), true);
    }
}
