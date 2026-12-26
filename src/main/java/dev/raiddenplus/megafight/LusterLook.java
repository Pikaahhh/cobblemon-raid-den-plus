package dev.raiddenplus.megafight;

/** How Luster Purge's ball and rings of light look. */
final class LusterLook {
    interface Out {
        void quad(double x, double y, double z, double ax, double ay, double az, double bx, double by, double bz, int argb);
    }

    static final double PX = 1 / 8.0;
    private static final int[] PRISM = {0xFF6A8C, 0xFFB45A, 0xFFF08C, 0x8CF0A0, 0x6CC8FF, 0xB48CFF};
    private static final int[] PALE = {0xFFC0D0, 0xFFDCB8, 0xFFFAD0, 0xD0FFDC, 0xC8ECFF, 0xE0D0FF};
    private static final int WHITE = 0xFFFFFF;

    private LusterLook() {
    }

    private static double hash(long i, long j) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (j * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    static void ball(Out out, double[] at, double r, double[] right, double[] up, double t) {
        double px = r > 1 ? PX : PX / 2;
        int n = (int) Math.round(r / px);
        if (n < 1) return;
        for (int j = -n; j < n; j++) {
            double y = (j + 0.5) / n;
            int from = 0;
            int was = -1;
            for (int i = -n; i <= n; i++) {
                double x = (i + 0.5) / n;
                double q = x * x + y * y;
                int c = i == n || q > 1 ? -1 : shade(x, y, Math.sqrt(1 - q), t);
                if (c == was) continue;
                if (was >= 0) {
                    flat(out, at, right, up, (from + i) * 0.5 * px, (j + 0.5) * px, (i - from) * 0.5 * px, px / 2, 0xFF000000 | was);
                }
                was = c;
                from = i;
            }
        }
    }

    private static int shade(double x, double y, double z, double t) {
        double lit = -0.45 * x + 0.55 * y + 0.7 * z;
        int hue = Math.floorMod((int) Math.floor((Math.atan2(y, x) / (2 * Math.PI) + 0.35 * z) * 12 + t * 3), 6);
        if (z < 0.42) return PRISM[hue];
        if (z < 0.66) return lit > 0.75 ? WHITE : PALE[hue];
        return lit > 0.5 ? WHITE : 0xF4E8FF;
    }

    private static void flat(Out out, double[] at, double[] right, double[] up, double x, double y, double w, double h, int argb) {
        out.quad(at[0] + right[0] * x + up[0] * y, at[1] + right[1] * x + up[1] * y, at[2] + right[2] * x + up[2] * y, right[0] * w,
                right[1] * w, right[2] * w, up[0] * h, up[1] * h, up[2] * h, argb);
    }

    static void gather(Out out, double[] at, double r, double[] right, double[] up, double t, double k) {
        int n = (int) (30 + 60 * k);
        for (int i = 0; i < n; i++) {
            double on = t / (0.9 + 0.5 * hash(i, 1)) + hash(i, 2);
            double part = on - Math.floor(on);
            long m = i * 131L + (long) Math.floor(on);
            double round = 2 * Math.PI * hash(m, 3);
            double high = hash(m, 4) * 2 - 1;
            double q = Math.sqrt(1 - high * high);
            double far = r + (4 + 3 * hash(m, 5));
            for (int tail = 0; tail < 3; tail++) {
                double p = part - tail * 0.04;
                if (p <= 0) break;
                double d = far + (r * 0.8 - far) * p * p;
                double a = round + p * 1.2;
                double[] to = {at[0] + Math.cos(a) * q * d, at[1] + high * d, at[2] + Math.sin(a) * q * d};
                double half = PX * (tail == 0 ? 0.75 : 0.5);
                flat(out, to, right, up, 0, 0, half, half,
                        (p < 0.15 ? 0x80 : tail == 0 ? 0xFF : 0xC0 - 0x40 * (tail - 1)) << 24 | (i % 3 == 0 ? WHITE : PRISM[i % 6]));
            }
        }
    }

    record Place(double x, double y, double z, double cx, double cz, double r) {
        boolean in(double dx, double dz) {
            double ax = x + dx - cx;
            double az = z + dz - cz;
            return ax * ax + az * az <= r * r;
        }
    }

    private interface Paint {
        int at(double far, double way);
    }

    private static void floor(Out out, Place p, double lift, double inner, double outer, Paint paint) {
        int n = (int) Math.ceil(outer / PX);
        for (int j = -n; j < n; j++) {
            double z = (j + 0.5) * PX;
            double most = outer * outer - z * z;
            double least = inner * inner - z * z;
            if (most <= 0) continue;
            int hi = (int) Math.ceil(Math.sqrt(most) / PX);
            int lo = least <= 0 ? 0 : (int) Math.floor(Math.sqrt(least) / PX);
            for (int side = 0; side < 2; side++) {
                int from = side == 0 ? lo : -hi;
                int to = side == 0 ? hi : -lo;
                int start = from;
                int was = 0;
                for (int i = from; i <= to; i++) {
                    double x = (i + 0.5) * PX;
                    double far = Math.sqrt(x * x + z * z);
                    int c = i == to || far < inner || far > outer || !p.in(x, z) ? 0 : paint.at(far, Math.toDegrees(Math.atan2(z, x)));
                    if (c == was) continue;
                    if (was != 0) {
                        out.quad(p.x + (start + i) * 0.5 * PX, p.y + lift, p.z + z, (i - start) * 0.5 * PX, 0, 0, 0, 0, PX / 2, was);
                    }
                    was = c;
                    start = i;
                }
            }
        }
    }

    private static double edge(double way, double gap) {
        double off = way - gap + LusterAct.EACH / 2;
        off -= Math.floor(off / LusterAct.EACH) * LusterAct.EACH;
        return Math.abs(off - LusterAct.EACH / 2) - LusterAct.GAP / 2;
    }

    static void ring(Out out, Place p, double radius, double gap, double t) {
        double half = LusterAct.THICK / 2;
        double r = Math.round(radius / PX) * PX;
        double inner = Math.max(0, r - half);
        floor(out, p, 0.06, inner, r + half, (far, way) -> {
            double off = edge(way, gap);
            if (off <= 0) return 0;
            double in = r + half - far;
            if (in < 0.3 || off * Math.PI / 180 * far < 0.25) return 0xFFFFFFFF;
            int hue = Math.floorMod((int) Math.floor(way / 7.5 + t * 4), 6);
            return in < 0.65 ? 0xFF000000 | PALE[hue] : in < 1.1 ? 0xF0000000 | PRISM[hue] : 0x90000000 | PRISM[hue];
        });
    }

    static void sparks(Out out, Place p, double radius, double gap, double[] right, double[] up, double t) {
        int n = (int) Math.min(420, 2 * Math.PI * radius / 0.22);
        for (int i = 0; i < n; i++) {
            double way = 360.0 * hash(i, 7) - 180;
            if (edge(way, gap) <= 0) continue;
            double a = Math.toRadians(way);
            double far = radius + LusterAct.THICK * (hash(i, 8) - 0.35);
            double x = Math.cos(a) * far;
            double z = Math.sin(a) * far;
            if (!p.in(x, z)) continue;
            double on = t / (0.35 + 0.3 * hash(i, 9)) + hash(i, 10);
            double k = on - Math.floor(on);
            double s = PX * (k < 0.6 ? 0.75 : 0.5);
            flat(out, new double[]{p.x + x, p.y + 0.1 + k * (0.5 + 0.9 * hash(i, 11)), p.z + z}, right, up, 0, 0, s, s,
                    (k < 0.5 ? 0xFF : 0xA0) << 24 | (i % 2 == 0 ? WHITE : PRISM[i % 6]));
        }
    }

    static void sign(Out out, Place p, double gap, double k, double t) {
        double reach = LusterAct.STARTS + 9 * k;
        floor(out, p, 0.05, 0, reach, (far, way) -> {
            if (edge(way, gap) <= 0) return 0;
            double line = far - t * 5;
            line -= Math.floor(line / 1.5) * 1.5;
            return line < 0.25 ? 0xC0E0D0FF : line < 0.5 ? 0x80B48CFF : 0x30B48CFF;
        });
    }
}
