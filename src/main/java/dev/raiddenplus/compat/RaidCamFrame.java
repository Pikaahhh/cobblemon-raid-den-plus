package dev.raiddenplus.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Camera maths that keeps whole Pokémon in the picture, whatever their size. */
public final class RaidCamFrame {
    public static final double FILL = 0.9;
    public static final double LENS_MOST = 72;
    public static final double MOST_UP = 20;
    public static final double BACK_MOST = 5;
    public static final double BACK_MOST_BLOCKS = 110;
    static final double BACK_STEP = 1.06;

    private RaidCamFrame() {
    }

    public record V(double x, double y, double z) {
        public static final V ZERO = new V(0, 0, 0);
        public static final V UP = new V(0, 1, 0);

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

    public static List<V> points(Body b, V eye) {
        List<V> out = new ArrayList<>(8);
        V side = b.feet().sub(eye).flat();
        side = new V(-side.z(), 0, side.x()).scale(b.w() * 0.5);
        out.add(b.feet());
        out.add(b.at(1));
        for (double share : new double[]{0, 0.5, 1}) {
            V p = b.at(share);
            out.add(p.add(side));
            out.add(p.sub(side));
        }
        return out;
    }

    static V[] axes(V eye, V look) {
        V f = look.sub(eye).normalize();
        V r = f.cross(V.UP);
        if (r.lengthSqr() < 1e-9) return null;
        r = r.normalize();
        return new V[]{f, r, r.cross(f)};
    }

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

    public static boolean fits(V eye, V look, double lens, List<Body> of, double aspect) {
        return need(eye, look, of, aspect) <= lens + 1e-6;
    }

    public static double[] onScreen(V eye, V look, double lens, double aspect, V p) {
        V[] ax = axes(eye, look);
        V to = p.sub(eye);
        double z = ax == null ? -1 : to.dot(ax[0]);
        if (z < 1e-3) return new double[]{Double.NaN, Double.NaN};
        double tv = Math.tan(Math.toRadians(lens) / 2);
        double th = tv * aspect;
        return new double[]{0.5 + to.dot(ax[1]) / z / th * 0.5, 0.5 - to.dot(ax[2]) / z / tv * 0.5};
    }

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
        double yaw = Math.atan2(f.x(), f.z());
        double pitch = Math.asin(Math.max(-1, Math.min(1, f.y())));
        for (int i = 0; i < 6; i++) {
            V fw = way(yaw, pitch);
            V[] ax = axes(eye, eye.add(fw));
            if (ax == null) break;
            double lx = Double.POSITIVE_INFINITY;
            double hx = Double.NEGATIVE_INFINITY;
            double ly = Double.POSITIVE_INFINITY;
            double hy = Double.NEGATIVE_INFINITY;
            boolean behind = false;
            for (Body b : of) {
                for (V p : points(b, eye)) {
                    V to = p.sub(eye);
                    double z = to.dot(ax[0]);
                    if (z < 0.05) {
                        behind = true;
                        continue;
                    }
                    double x = to.dot(ax[1]) / z;
                    double y = to.dot(ax[2]) / z;
                    lx = Math.min(lx, x);
                    hx = Math.max(hx, x);
                    ly = Math.min(ly, y);
                    hy = Math.max(hy, y);
                }
            }
            if (behind || lx > hx) break;
            double dx = Math.atan((lx + hx) / 2);
            double dy = Math.atan((ly + hy) / 2);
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

    public record Style(V eye, V look, V pushTo, double push, double lens, List<Body> of, V pivot, String name) {
        V end(V from) {
            return from.lerp(pushTo, push);
        }
    }

    public record Fit(V from, V to, V look, double lens, List<Body> of, String name, boolean fitted) {
    }

    public static boolean fitsAsIs(Style s, double aspect) {
        V to = s.end(s.eye);
        return fits(s.eye, s.look, s.lens, s.of, aspect) && fits(to, s.look, s.lens, s.of, aspect);
    }

    private static double needCentred(Style s, V eye, double aspect, V[] lookOut) {
        V look = centred(eye, s.of);
        lookOut[0] = look;
        if (upAngle(eye, look) > MOST_UP) return Double.POSITIVE_INFINITY;
        return Math.max(need(eye, look, s.of, aspect), need(s.end(eye), look, s.of, aspect));
    }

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
                out.add(new Fit(eye, s.end(eye), look[0], s.lens, s.of,
                        s.name + (k < 1.001 ? ", looking at their middle" : String.format(Locale.ROOT, ", pulled back x%.2f", k)), true));
                moved = k >= 1.001;
                break;
            }
        }
        if (moved) {
            for (double k = 1; k <= most + 1e-9; k *= BACK_STEP) {
                V eye = pivot.add(back.scale(k));
                double need = needCentred(s, eye, aspect, look);
                if (need <= LENS_MOST) {
                    double lens = Math.max(s.lens, Math.ceil(need));
                    if (lens > s.lens + 0.5) {
                        out.add(new Fit(eye, s.end(eye), look[0], lens, s.of, s.name + String.format(Locale.ROOT,
                                ", lens widened to %.0f%s", lens, k < 1.001 ? "" : String.format(Locale.ROOT, ", pulled back x%.2f", k)),
                                true));
                    }
                    break;
                }
            }
        }
        return out;
    }

    public static List<Fit> expand(List<Style> styles, double aspect) {
        List<Fit> out = new ArrayList<>();
        for (Style s : styles) {
            if (fitsAsIs(s, aspect)) out.add(new Fit(s.eye, s.end(s.eye), s.look, s.lens, s.of, s.name, false));
        }
        for (Style s : styles) {
            if (!fitsAsIs(s, aspect)) out.addAll(fitted(s, aspect));
        }
        return out;
    }

    public static Fit refit(Fit f, V from, V to, double aspect) {
        V look = centred(from, f.of());
        double need = Math.max(need(from, look, f.of(), aspect), need(to, look, f.of(), aspect));
        double lens = Math.min(LENS_MOST, Math.max(f.lens(), Double.isFinite(need) ? Math.ceil(need) : LENS_MOST));
        if (fits(from, f.look(), f.lens(), f.of(), aspect) && fits(to, f.look(), f.lens(), f.of(), aspect))
            return new Fit(from, to, f.look(), f.lens(), f.of(), f.name(), f.fitted());
        return new Fit(from, to, look, lens, f.of(), f.name(), true);
    }
}
