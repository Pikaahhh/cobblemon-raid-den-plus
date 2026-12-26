package dev.raiddenplus.megafight;

import java.util.List;

/** The timing and cameras of the end of a Mega den's fight. */
public final class DefeatScene {
    public static final double FPS = 30;
    public static final int BAR = 20;
    public static final int TUNE = 30;
    public static final int DIMS = 30;
    public static final int DIM = 64;
    public static final int CHARGE = 70;
    public static final int LIT = 99;
    public static final int BURST = 104;
    public static final int CHANGE = 109;
    public static final int TURNS = 150;
    public static final int CLEAR = 170;
    public static final int ASKED = 178;
    public static final int SWELL = 33;
    public static final int BEAT = 12;
    public static final int BLACK = 30;
    public static final int LIFTED = 10;
    public static final int FLASH = 81;
    public static final int STONE = 97;
    public static final int TRAINER = 129;
    public static final int PALM = 186;
    public static final int FIST = 201;
    public static final int HELD = 225;
    public static final int EASED = 250;
    public static final int BACK = 28;
    public static final int DIP = 7;
    private static final double LENS = 60;
    private static final double LENS_POINT = 50;
    private static final double LENS_TRAINER = 40;
    private static final double LENS_ASKED = 40;
    private static final double MOST_FAR = 22;
    public static final double DROP = 2.4;
    public static final double HEAD = 1.62;

    private DefeatScene() {
    }

    public static int ticks(double frame) {
        return (int) Math.ceil(frame / FPS * 20);
    }

    public static double ease(double f, double from, double to) {
        return EntranceScene.ease(f, from, to);
    }

    private static double mix(double a, double b, double k) {
        return a + (b - a) * k;
    }

    public record Body(double ahead, double back, double left, double right, double up) {
        public Body to(Body now, double frames) {
            double k = 1 - Math.exp(-Math.max(0, frames) / 6);
            return new Body(mix(ahead, now.ahead, k), mix(back, now.back, k), mix(left, now.left, k), mix(right, now.right, k),
                    mix(up, now.up, k));
        }

        double wide() {
            return left + right;
        }

        double deep() {
            return ahead + back;
        }

        double size() {
            return Math.max(up, Math.max(wide(), 0.7 * deep()) / 1.9);
        }
    }

    public record Spot(double x, double y, double z, double fx, double fz) {
        double[] at(double ahead, double right, double up) {
            return new double[]{x + fx * ahead - fz * right, y + up, z + fz * ahead + fx * right};
        }
    }

    static DefeatFx.Boss lit(Spot s, Body m, Body n) {
        double[] at = s.at(0, (m.right - m.left) / 2, 0);
        return new DefeatFx.Boss(at[0], at[1], at[2], s.fx, s.fz, m.ahead, m.back, m.wide() / 2, m.up, n.up, n.wide() / 2);
    }

    public static double[] facing(double tx, double tz) {
        double n = Math.hypot(tx, tz);
        return n < 0.05 ? new double[]{0, 1} : new double[]{tx / n, tz / n};
    }

    public static double stand(double half, double high, double ahead) {
        return Math.max(half + Math.max(7, 0.95 * high), Math.max(ahead + 6, 1.7 * high));
    }

    public static boolean megaShows(double f) {
        return f < CHANGE;
    }

    public static double light(double f) {
        return f < CHANGE ? ease(f, LIT, BURST) : 1 - ease(f, CHANGE + 2, CHANGE + 7);
    }

    public static double edge(double f) {
        return f < CHANGE ? 0.9 * ease(f, 50, CHANGE - 2) : 0.6 * (1 - ease(f, CHANGE + 8, CHANGE + 32));
    }

    public static double haze(double f) {
        return f < CHANGE ? 0.9 - 0.78 * ease(f, DIMS, DIM) + 1.0 * ease(f, CHARGE, BURST)
                : (0.95 - 0.35 * ease(f, CHANGE + 10, TURNS)) * left(f);
    }

    public static double left(double f) {
        return 1 - ease(f, TURNS, CLEAR - 1);
    }

    public static double dark(double f) {
        return ease(f, DIMS, DIM) * (1 - ease(f, TURNS, CLEAR));
    }

    public static double black(double f) {
        return ease(f, BEAT, BLACK - 1);
    }

    public static double lifting(double g) {
        return 1 - ease(g, 0, LIFTED);
    }

    public record Part(String name, int from, int to) {
    }

    static final double CLOSE = 3;
    static final String GATHERS = "buildup";
    public static final List<Part> PARTS = List.of(new Part(GATHERS, CHARGE, 101));

    public static double partSize(Body b) {
        return Math.max(1, 0.6 * Math.max(b.up, Math.max(b.wide(), b.deep())));
    }

    public static double[] partAt(String name, Spot s, Body b) {
        return s.at((b.ahead - b.back) / 2, (b.right - b.left) / 2, name.equals(GATHERS) ? 0.5 * b.up - 1 : 0);
    }

    public static double[] camera(double f, Spot s, Body mega, Body plain, double[] stand, double aspect) {
        double[] v = f < CHANGE ? falls(f, s, mega, aspect) : lies(f, s, plain, aspect);
        if (f > TURNS) v = between(v, asked(s, plain, stand), ease(f, TURNS, ASKED - 1));
        double far = v[6];
        double shake = 0;
        if (f < 10) {
            shake = 0.03 * (1 - 0.5 * f / 10);
        } else if (f < 36) {
            shake = 0.009 * (1 - (f - 10) / 26);
        } else if (f >= 60 && f < 80) {
            shake = 0.006 * Math.sin(Math.PI * (f - 60) / 20);
        } else if (f >= BURST && f < CHANGE + 12) {
            shake = 0.012 * (1 - (f - BURST) / (CHANGE + 12 - BURST));
        }
        return EntranceScene.shaken(new double[]{v[0], v[1], v[2], v[3], v[4], v[5]}, f, shake * far);
    }

    private static double[] falls(double f, Spot s, Body b, double aspect) {
        double k = ease(f, 1, 80);
        double a = Math.toRadians(10);
        double t = Math.tan(Math.toRadians(LENS / 2));
        double wide = b.wide() * Math.cos(a) + b.deep() * Math.sin(a);
        double deep = b.deep() / 2 * Math.cos(a) + b.wide() / 2 * Math.sin(a);
        double fits = Math.max(b.up / (2 * t * mix(0.72, 0.6, k)), wide / (2 * t * aspect * mix(0.62, 0.55, k)));
        double want = Math.max(1.6, (0.4 + 0.45 * ease(f, BURST - 4, CHANGE)) * deep + fits);
        double far = Math.min(want, MOST_FAR);
        double[] at = s.at((b.ahead - b.back) / 2, (b.right - b.left) / 2, 0.5 * b.up);
        double dx = s.fx * Math.cos(a) - s.fz * Math.sin(a);
        double dz = s.fz * Math.cos(a) + s.fx * Math.sin(a);
        double high = mix(at[1] + far * Math.sin(Math.toRadians(5)), s.y + 0.45 + 0.25 * b.up, k);
        return look(at[0] + dx * far, high, at[2] + dz * far, at[0], at[1], at[2], wider(LENS, want / far), far);
    }

    private static double[] lies(double f, Spot s, Body b, double aspect) {
        double k = ease(f, CHANGE + 1, TURNS + 2);
        double on = (f - CHANGE) / 61;
        double a = Math.toRadians(20 * k + 1.5 * on);
        double t = Math.tan(Math.toRadians(LENS / 2));
        double size = b.size();
        double want = 0.25 * b.deep() + size / (2 * t * (mix(0.25, 0.33, k) + 0.01 * on));
        double far = Math.min(want, MOST_FAR);
        double[] at = s.at((b.ahead - b.back) / 2, (b.right - b.left) / 2, 0.5 * b.up);
        double dx = s.fx * Math.cos(a) - s.fz * Math.sin(a);
        double dz = s.fz * Math.cos(a) + s.fx * Math.sin(a);
        double high = at[1] + far * Math.tan(Math.toRadians(mix(15, 10, k)));
        return look(at[0] + dx * far, high, at[2] + dz * far, at[0], at[1] + 0.32 * t * far, at[2], wider(LENS, want / far), far);
    }

    public static double[] asked(Spot s, Body b, double[] stand) {
        double[] eye = s.at(stand[0] + 3.5, 2.3, stand[1] + 1.5);
        double[] to = s.at((b.ahead - b.back) / 2, (b.right - b.left) / 2, 0);
        double[] top = s.at(0.7 * b.ahead, 0, 1.02 * b.up);
        double up = Math.toDegrees(Math.atan2(top[1] - eye[1], Math.max(1, Math.hypot(top[0] - eye[0], top[2] - eye[2]))));
        double[] v = look(eye[0], eye[1], eye[2], to[0], eye[1], to[2], LENS_ASKED, 0);
        v[3] += 6;
        v[4] = Math.min(3.6, 17 - up);
        return v;
    }

    private static double[] between(double[] a, double[] b, double k) {
        return new double[]{mix(a[0], b[0], k), mix(a[1], b[1], k), mix(a[2], b[2], k), a[3] + Math.IEEEremainder(b[3] - a[3], 360) * k,
                mix(a[4], b[4], k), mix(a[5], b[5], k), a[6]};
    }

    public record Stage(double[] feet, double fx, double fz, double[] point, double[] eye, double side, double close, double drop,
            double fall) {
        double[] at(double ahead, double right, double up) {
            return new double[]{feet[0] + fx * ahead - fz * right, feet[1] + up, feet[2] + fz * ahead + fx * right};
        }

        public double start() {
            return point != null ? 0 : close > 0 ? TRAINER - LIFTED : HELD;
        }

        public double over() {
            return close > 0 ? HELD : point != null ? TRAINER : HELD + LIFTED;
        }

        public double shown(double g) {
            return close <= 0 && point != null ? Math.min(g, TRAINER - 1) : g;
        }
    }

    public static double[] outside(double g, Stage s) {
        g = s.shown(g);
        if (s.close <= 0 && s.point == null) return null;
        double[] v = g < TRAINER && s.point != null ? point(g, s) : trainer(g, s);
        double shake = g >= FLASH && g < FLASH + 10 && s.point != null ? 0.02 * (1 - (g - FLASH) / 10) : 0;
        return EntranceScene.shaken(new double[]{v[0], v[1], v[2], v[3], v[4], v[5]}, g, shake);
    }

    private static double[] point(double g, Stage s) {
        double in = 0.07 * ease(g, 0, TRAINER);
        return look(mix(s.eye[0], s.point[0], in), mix(s.eye[1], s.point[1], in), mix(s.eye[2], s.point[2], in), s.point[0], s.point[1],
                s.point[2], LENS_POINT, 0);
    }

    private static double[] trainer(double g, Stage s) {
        double k = Math.min(1, (g - TRAINER) / 50);
        double up = s.drop * (1 - k) * (1 - k) * (1 + 2 * k);
        double in = 0.05 * ease(g, TRAINER, HELD);
        double a = Math.toRadians(s.side);
        double far = s.close * (1 - in);
        double[] at = s.at(0.24, s.side < 0 ? 0.22 : -0.22, 1.4);
        double[] eye = s.at(Math.cos(a) * far, Math.sin(a) * far, 1.36);
        return look(eye[0], eye[1] + up, eye[2], at[0], at[1] + up, at[2], LENS_TRAINER, 0);
    }

    public static double[] home(double k, Stage s, double[] own, int way) {
        double[] v = trainer(HELD, s);
        double ax = v[0] - s.feet[0];
        double az = v[2] - s.feet[2];
        double from = s.side;
        double round = way > 0 ? 180 - from : -180 - from;
        double a = Math.toRadians(from + round * Math.min(1, ease(k, 0, 0.86)));
        double on = ease(k, 0.42, 1);
        double far = mix(Math.hypot(ax, az), 1.75, ease(k, 0, 0.6));
        double[] eye = s.at(Math.cos(a) * far, Math.sin(a) * far, 0);
        double turn = Math.IEEEremainder(own[3] - v[3], 360);
        if (turn * way < 0) turn += way * 360;
        return new double[]{mix(eye[0], own[0], on), mix(v[1], own[1], ease(k, 0, 0.8)), mix(eye[2], own[2], on),
                v[3] + turn * ease(k, 0, 0.9), mix(v[4], own[4], k), mix(v[5], own[5], ease(k, 0.3, 1))};
    }

    private static double wider(double lens, double more) {
        return Math.min(88, 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(lens / 2)) * more)));
    }

    private static double[] look(double x, double y, double z, double ax, double ay, double az, double lens, double far) {
        return new double[]{x, y, z, Math.toDegrees(Math.atan2(-(ax - x), az - z)),
                -Math.toDegrees(Math.atan2(ay - y, Math.max(1e-6, Math.hypot(ax - x, az - z)))), lens, far};
    }
}
