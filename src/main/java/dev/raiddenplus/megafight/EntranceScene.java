package dev.raiddenplus.megafight;

/** The timing and cameras of the scene before a Mega den's fight. */
public final class EntranceScene {
    public static final double FPS = 30;
    static final double EYES = 1.55;
    public static final int TRAINER = 3;
    public static final int EFFECT = 10;
    public static final int CUT = 46;
    public static final int BALL = at(1);
    public static final int CLOSED = at(2.6);
    public static final int DARK = at(4);
    public static final int BOLTS = at(5.2);
    public static final int BURST = at(6);
    public static final int BREAK = at(6.3);
    public static final int GONE = at(6.4);
    public static final int ICON = at(7.6);
    public static final int CRACK_1 = at(3.1);
    public static final int CRACK_2 = at(4.15);
    public static final int CRACK_3 = BOLTS;
    public static final int GROWN = BREAK + 18;
    public static final int TITLE = BREAK + 22;
    public static final int ROAR = BREAK + 28;
    public static final int WHITE = TITLE + 118;
    public static final int COVERED = WHITE + 6;
    public static final int FIGHT = WHITE + 10;
    public static final int CLEARING = FIGHT + 2;
    public static final int END = FIGHT + 12;
    public static final int MUSIC = 0;
    public static final int TICKS = ticks(FIGHT);

    private static final double LENS = 50;
    private static final double LENS_TRAINER = 60;
    private static final double LENS_SHELL = 70;
    private static final double MOST_FAR = 22;
    static final double ROUND_SHELL = 15;
    static final double ROUND_MEGA = 32;

    public record Cast(double x, double y, double z, double fx, double fz, double plainHigh, double plainWide, double high, double wide,
            double plainBox, double box, double tx, double ty, double tz) {
    }

    private EntranceScene() {
    }

    public static int ticks(int frame) {
        return (int) Math.ceil(frame / FPS * 20);
    }

    public static int at(double seconds) {
        return EFFECT + (int) Math.round(seconds * FPS);
    }

    public static double ease(double f, double from, double to) {
        double k = Math.max(0, Math.min(1, (f - from) / (to - from)));
        return k * k * (3 - 2 * k);
    }

    private static double mix(double a, double b, double k) {
        return a + (b - a) * k;
    }

    static double size(double high, double wide) {
        return Math.max(high, wide / 1.4);
    }

    public static double white(double f) {
        if (f < TRAINER) return 1;
        if (f < TRAINER + 11) return 1 - ease(f, TRAINER, TRAINER + 11);
        if (f < WHITE) return 0;
        return f < COVERED ? ease(f, WHITE, COVERED) : 1 - ease(f, CLEARING, END);
    }

    public static boolean plainShows(double f) {
        return f >= CUT - 1 && f < BREAK;
    }

    public static boolean megaShows(double f) {
        return f >= BREAK;
    }

    public static double plainLight(double f) {
        return EntranceLayers.on(EntranceLayers.LIGHT) ? ease(f, CUT + 4, CUT + 22) : 0;
    }

    public static double megaLight(double f) {
        return f < BREAK || !EntranceLayers.on(EntranceLayers.GROW) ? 0 : 1 - ease(f, BREAK + 4, GROWN + 4);
    }

    public static double megaScale(double f, Cast c) {
        if (!EntranceLayers.on(EntranceLayers.GROW)) return 1;
        double k = Math.max(0, Math.min(1, (f - BREAK) / (GROWN - BREAK)));
        double from = Math.max(0.4, Math.min(0.8, c.plainHigh / c.high));
        return from + (1 - from) * (1 - (1 - k) * (1 - k) * (1 - k));
    }

    private static final double[] SWOLLEN = {1, 1.12, 1.26, 1.45};

    public static double size(double f, Cast c) {
        double plain = c.plainBox;
        double mega = c.box;
        if (EntranceLayers.on(EntranceLayers.FIT)) {
            plain = Math.max(plain, Math.max((c.plainHigh - MIDDLE) / 1.2, c.plainWide / 2.5));
            mega = Math.max(mega, (1.15 * c.high + 0.6) / 1.73);
        }
        if (!EntranceLayers.on(EntranceLayers.SWELL)) return f < BREAK ? plain : mega;
        return mix(plain * swollen(f), mega, ease(f, GONE - 2, GONE + 6));
    }

    private static double swollen(double f) {
        int[] when = {CRACK_1, CRACK_2, CRACK_3};
        double s = 1;
        for (int i = 0; i < 3; i++) {
            if (f < when[i]) break;
            double t = (f - when[i]) / FPS;
            s = SWOLLEN[i] + (SWOLLEN[i + 1] - SWOLLEN[i]) * (1 - Math.exp(-14 * t) * Math.cos(16 * t));
        }
        return s;
    }

    static double radius(double f, Cast c) {
        return 1.4 * Math.max(1, size(Math.min(f, BURST), c));
    }

    static final double MIDDLE = 1;

    static int strain(double f) {
        return f < CRACK_1 ? -1 : f < CRACK_2 ? 0 : f < CRACK_3 ? 1 : 2;
    }

    static double since(double f) {
        return f - new int[]{CRACK_1, CRACK_1, CRACK_2, CRACK_3}[strain(f) + 1];
    }

    static boolean inTheWay(double f, double far) {
        return f >= CUT && far < 16;
    }

    static double clear(double far) {
        return EntranceLayers.on(EntranceLayers.CLEAR) ? 0.3 * far : 0;
    }

    static double[] seen(double f, Cast c) {
        double vx = c.x - c.tx;
        double vz = c.z - c.tz;
        double ahead = -(vx * c.fx + vz * c.fz);
        double right = vx * c.fz - vz * c.fx;
        double high = f < CLOSED ? 0.6 * c.plainHigh
                : f < BREAK ? 0.4 * (MIDDLE + radius(f, c)) : c.high * mix(0.4, 0.72, ease(f, BREAK, GROWN));
        return new double[]{Math.toDegrees(Math.atan2(right, ahead)),
                -Math.toDegrees(Math.atan2(c.y + high - c.ty - EYES, Math.max(1, ahead)))};
    }

    public static double haze(double f) {
        return 0.7 * ease(f, BREAK, GROWN);
    }

    private static double[] view(double x, double y, double z, double yaw, double pitch, double lens) {
        return new double[]{x, y, z, yaw, pitch, lens};
    }

    private static double[] round(Cast c, double degrees, double far, double up, double pitch, double lens) {
        double a = Math.toRadians(degrees);
        double s = Math.sin(a);
        double k = Math.cos(a);
        double dx = c.fx * k + c.fz * s;
        double dz = c.fz * k - c.fx * s;
        return view(c.x + dx * far, c.y + up, c.z + dz * far, Math.toDegrees(Math.atan2(dx, -dz)), pitch, lens);
    }

    private static double wider(double lens, double more) {
        return Math.min(84, 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(lens / 2)) * more)));
    }

    private static double[] trainer(double f, Cast c) {
        double k = ease(f, 0, CUT + 6);
        double a = -Math.toRadians(mix(50, 40, k));
        double s = Math.sin(a);
        double q = Math.cos(a);
        double fx = -c.fx;
        double fz = -c.fz;
        double dx = fx * q - fz * s;
        double dz = fz * q + fx * s;
        double far = mix(1.95, 2.15, k);
        double aside = mix(0.5, 0.3, k);
        double rx = dz;
        double rz = -dx;
        return view(c.tx + dx * far + rx * aside, c.ty + mix(0.5, 0.75, k), c.tz + dz * far + rz * aside,
                Math.toDegrees(Math.atan2(dx, -dz)), -mix(25, 19, k), LENS_TRAINER);
    }

    private static double[] plain(double f, Cast c) {
        double s = size(c.plainHigh, c.plainWide);
        double far = 2.55 * s * mix(1.05, 1, ease(f, CUT, CLOSED)) + c.plainWide * 0.35;
        return round(c, 0, far, Math.max(0.45, 0.5 * s), -5.5, LENS);
    }

    private static double[] shell(double f, Cast c) {
        double r = mix(radius(CLOSED, c), radius(BURST, c), 0.45 + 0.55 * ease(f, CRACK_1, CRACK_3 + 12));
        double far = Math.min(MOST_FAR, 1.7 * r + 0.6);
        return round(c, ROUND_SHELL, far, Math.max(0.6, 0.12 * far), -10, LENS_SHELL);
    }

    private static double thrown(double f, Cast c, double far) {
        double clear = Math.min(MOST_FAR, 2.1 * radius(BURST, c) + 2.5);
        return Math.max(0, clear - far) * ease(f, BURST - 1, BREAK) * (1 - ease(f, BREAK + 1, GROWN + 8));
    }

    private static double[] mega(double f, Cast c) {
        double s = size(c.high, c.wide);
        double want = (mix(1.25, 1.5, ease(f, GROWN, ICON + 6)) + 0.3 * ease(f, ICON - 10, COVERED)) * s + 0.35 * c.wide;
        double far = Math.min(MOST_FAR, want);
        double up = Math.max(0.6, 0.07 * far);
        return round(c, ROUND_MEGA, far, up, -Math.max(13.5, Math.toDegrees(Math.atan2(0.42 * s - up, far))), wider(LENS, want / far));
    }

    private static double[] blend(double[] a, double[] b, double k, Cast c) {
        double ax = a[0] - c.x;
        double az = a[2] - c.z;
        double bx = b[0] - c.x;
        double bz = b[2] - c.z;
        double from = Math.atan2(az, ax);
        double turn = Math.IEEEremainder(Math.atan2(bz, bx) - from, 2 * Math.PI);
        double at = from + turn * k;
        double far = mix(Math.hypot(ax, az), Math.hypot(bx, bz), k);
        return view(c.x + Math.cos(at) * far, mix(a[1], b[1], k), c.z + Math.sin(at) * far, a[3] + Math.IEEEremainder(b[3] - a[3], 360) * k,
                mix(a[4], b[4], k), mix(a[5], b[5], k));
    }

    public static double[] camera(double f, Cast c) {
        double[] v;
        if (f < CUT) {
            v = trainer(f, c);
        } else {
            v = f < BREAK - 4 ? blend(plain(f, c), shell(f, c), ease(f, CUT + 8, CLOSED + 6), c)
                    : blend(shell(f, c), mega(f, c), ease(f, BREAK - 4, GROWN + 4), c);
            double x = v[0] - c.x;
            double z = v[2] - c.z;
            double far = Math.hypot(x, z);
            double more = 1 + thrown(f, c, far) / far;
            v[0] = c.x + x * more;
            v[2] = c.z + z * more;
        }
        double shake = 0;
        if (EntranceLayers.on(EntranceLayers.SHAKE) && strain(f) >= 0 && f < BURST)
            shake = 0.01 * (1 + 0.5 * strain(f)) * radius(f, c) * (1 - ease(since(f), 2, 12));
        if (f >= BREAK && f < GROWN) {
            shake = 0.012 * size(c.high, c.wide) * (1 - ease(f, BREAK, GROWN));
        } else if (f >= ROAR && f < ROAR + 30) {
            shake = 0.015 * size(c.high, c.wide) * (1 - ease(f, ROAR + 8, ROAR + 30));
        }
        return shaken(v, f, shake);
    }

    static double[] shaken(double[] v, double f, double much) {
        if (much <= 0) return v;
        double t = f / FPS * 20;
        double a = Math.toRadians(v[3]);
        double across = noise(t, 1) * much;
        v[0] += Math.cos(a) * across;
        v[2] += Math.sin(a) * across;
        v[1] += noise(t, 2) * much;
        return v;
    }

    private static double noise(double t, int which) {
        long i = (long) Math.floor(t);
        double k = t - i;
        k = k * k * (3 - 2 * k);
        return mix(hash(i, which), hash(i + 1, which), k) * 2 - 1;
    }

    static double hash(long i, long j) {
        long h = i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) >>> 12) / (double) (1L << 52);
    }
}
