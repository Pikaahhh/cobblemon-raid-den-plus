package dev.raiddenplus.compat;

import java.util.ArrayList;
import java.util.List;

public final class RaidCamFrame {
    private static final double SCREEN_FILL = 0.9;
    private static final double MAX_LENS = 72;
    private static final double MAX_UP_DEGREES = 20;
    private static final double MAX_PULL_BACK = 5;
    private static final double MAX_PULL_BACK_BLOCKS = 110;
    private static final double PULL_BACK_STEP = 1.06;

    public record Vec(double x, double y, double z) {
        public static final Vec ZERO = new Vec(0, 0, 0);
        public static final Vec UP = new Vec(0, 1, 0);

        public Vec add(Vec other) { return new Vec(x + other.x, y + other.y, z + other.z); }
        public Vec add(double ax, double ay, double az) { return new Vec(x + ax, y + ay, z + az); }
        public Vec subtract(Vec other) { return new Vec(x - other.x, y - other.y, z - other.z); }
        public Vec scale(double factor) { return new Vec(x * factor, y * factor, z * factor); }
        public double dot(Vec other) { return x * other.x + y * other.y + z * other.z; }

        public Vec cross(Vec other) {
            return new Vec(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x);
        }

        public double length() { return Math.sqrt(x * x + y * y + z * z); }
        public double lengthSqr() { return x * x + y * y + z * z; }
        public Vec withY(double newY) { return new Vec(x, newY, z); }

        public Vec lerp(Vec other, double progress) {
            return new Vec(x + (other.x - x) * progress, y + (other.y - y) * progress, z + (other.z - z) * progress);
        }

        public Vec normalize() {
            double length = length();
            if (length < 1e-9) return ZERO;
            return scale(1 / length);
        }

        public Vec flat() {
            Vec horizontal = new Vec(x, 0, z);
            if (horizontal.lengthSqr() < 1e-9) return new Vec(0, 0, -1);
            return horizontal.normalize();
        }

        public Vec right() { return new Vec(-z, 0, x); }
    }

    public record Body(Vec feet, double height, double width) {
        public Vec getPointAt(double heightShare) { return feet.add(0, height * heightShare, 0); }
    }

    public record Style(Vec eye, Vec look, Vec pushTo, double pushShare, double lens, List<Body> subjects, Vec pivot) {
        Vec getEnd(Vec from) { return from.lerp(pushTo, pushShare); }
        Fit toFit() { return new Fit(eye, getEnd(eye), look, lens, subjects); }
    }

    public record Fit(Vec from, Vec to, Vec look, double lens, List<Body> subjects) {
        boolean showsAll(double aspect) {
            return fits(from, look, lens, subjects, aspect) && fits(to, look, lens, subjects, aspect);
        }
    }

    private static List<Vec> getEdgePoints(Body body, Vec eye) {
        List<Vec> points = new ArrayList<>(List.of(body.feet, body.getPointAt(1)));
        Vec side = body.feet.subtract(eye).flat().right().scale(body.width * 0.5);
        for (double heightShare : new double[]{0, 0.5, 1}) {
            points.add(body.getPointAt(heightShare).add(side));
            points.add(body.getPointAt(heightShare).subtract(side));
        }
        return points;
    }

    private static Vec[] getCameraAxes(Vec eye, Vec look) {
        Vec forward = look.subtract(eye).normalize();
        Vec right = forward.cross(Vec.UP);
        if (right.lengthSqr() < 1e-9) return null;
        right = right.normalize();
        return new Vec[]{forward, right, right.cross(forward)};
    }

    private static double getLensNeeded(Vec eye, Vec look, List<Body> subjects, double aspect) {
        Vec[] axes = getCameraAxes(eye, look);
        if (axes == null) return Double.POSITIVE_INFINITY;
        double widest = 0;
        for (Body body : subjects) {
            for (Vec point : getEdgePoints(body, eye)) {
                Vec toPoint = point.subtract(eye);
                double depth = toPoint.dot(axes[0]);
                if (depth < 0.3) return Double.POSITIVE_INFINITY;
                widest = Math.max(widest, Math.max(Math.abs(toPoint.dot(axes[2]) / depth),
                        Math.abs(toPoint.dot(axes[1]) / depth) / aspect));
            }
        }
        return Math.toDegrees(2 * Math.atan(widest / SCREEN_FILL));
    }

    public static boolean fits(Vec eye, Vec look, double lens, List<Body> subjects, double aspect) {
        return getLensNeeded(eye, look, subjects, aspect) <= lens + 1e-6;
    }

    public static double[] toScreen(Vec eye, Vec look, double lens, double aspect, Vec point) {
        Vec[] axes = getCameraAxes(eye, look);
        Vec toPoint = point.subtract(eye);
        double depth = axes == null ? -1 : toPoint.dot(axes[0]);
        if (depth < 1e-3) return new double[]{Double.NaN, Double.NaN};
        double tanHalfLens = Math.tan(Math.toRadians(lens) / 2);
        return new double[]{0.5 + toPoint.dot(axes[1]) / depth / (tanHalfLens * aspect) * 0.5,
                0.5 - toPoint.dot(axes[2]) / depth / tanHalfLens * 0.5};
    }

    private static Vec getCentredLook(Vec eye, List<Body> subjects) {
        Vec middle = Vec.ZERO;
        for (Body body : subjects) middle = middle.add(body.getPointAt(0.5));
        middle = middle.scale(1.0 / subjects.size());
        Vec forward = middle.subtract(eye).normalize();
        if (forward.lengthSqr() < 1e-9) return eye.add(0, 0, 10);
        double yaw = Math.atan2(forward.x, forward.z), pitch = Math.asin(Math.clamp(forward.y, -1, 1));
        for (int i = 0; i < 6; i++) {
            Vec[] axes = getCameraAxes(eye, eye.add(toDirection(yaw, pitch)));
            if (axes == null) break;
            double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            double nearest = Double.POSITIVE_INFINITY;
            for (Body body : subjects) {
                for (Vec point : getEdgePoints(body, eye)) {
                    Vec toPoint = point.subtract(eye);
                    double depth = toPoint.dot(axes[0]);
                    nearest = Math.min(nearest, depth);
                    left = Math.min(left, toPoint.dot(axes[1]) / depth);
                    right = Math.max(right, toPoint.dot(axes[1]) / depth);
                    low = Math.min(low, toPoint.dot(axes[2]) / depth);
                    high = Math.max(high, toPoint.dot(axes[2]) / depth);
                }
            }
            if (nearest < 0.05) break;
            double yawChange = Math.atan((left + right) / 2), pitchChange = Math.atan((low + high) / 2);
            yaw -= yawChange;
            pitch = Math.clamp(pitch + pitchChange, -1.45, 1.45);
            if (Math.abs(yawChange) < 1e-4 && Math.abs(pitchChange) < 1e-4) break;
        }
        return eye.add(toDirection(yaw, pitch).scale(Math.max(1, middle.subtract(eye).length())));
    }

    private static Vec toDirection(double yaw, double pitch) {
        return new Vec(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private static List<Fit> pullBack(Style style, double aspect) {
        List<Fit> fits = new ArrayList<>(2);
        Vec pivot = style.pivot.withY(style.eye.y);
        Vec offset = style.eye.subtract(pivot);
        double distance = offset.length();
        if (distance < 1e-6) return fits;
        double maxScale = Math.min(MAX_PULL_BACK, Math.max(1, MAX_PULL_BACK_BLOCKS / distance));
        Fit widened = null;
        for (double scale = 1; scale <= maxScale + 1e-9 && fits.isEmpty(); scale *= PULL_BACK_STEP) {
            Vec eye = pivot.add(offset.scale(scale));
            Vec look = getCentredLook(eye, style.subjects);
            Vec direction = look.subtract(eye);
            if (Math.toDegrees(Math.atan2(direction.y, Math.hypot(direction.x, direction.z))) > MAX_UP_DEGREES) continue;
            double lensNeeded = Math.max(getLensNeeded(eye, look, style.subjects, aspect),
                    getLensNeeded(style.getEnd(eye), look, style.subjects, aspect));
            if (lensNeeded <= style.lens) fits.add(new Fit(eye, style.getEnd(eye), look, style.lens, style.subjects));
            if (lensNeeded <= MAX_LENS && widened == null) {
                widened = new Fit(eye, style.getEnd(eye), look, Math.max(style.lens, Math.ceil(lensNeeded)), style.subjects);
            }
        }
        if (widened != null && widened.lens > style.lens + 0.5) fits.add(widened);
        return fits;
    }

    public static List<Fit> createFits(List<Style> styles, double aspect) {
        List<Fit> fits = new ArrayList<>();
        for (Style style : styles) if (style.toFit().showsAll(aspect)) fits.add(style.toFit());
        for (Style style : styles) if (!style.toFit().showsAll(aspect)) fits.addAll(pullBack(style, aspect));
        return fits;
    }

    public static Fit recentre(Fit fit, double aspect) {
        if (fit.showsAll(aspect)) return fit;
        Vec look = getCentredLook(fit.from, fit.subjects);
        double lensNeeded = Math.max(getLensNeeded(fit.from, look, fit.subjects, aspect),
                getLensNeeded(fit.to, look, fit.subjects, aspect));
        return new Fit(fit.from, fit.to, look, Math.min(MAX_LENS, Math.max(fit.lens, Math.ceil(lensNeeded))), fit.subjects);
    }
}
