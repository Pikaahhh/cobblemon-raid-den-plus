package dev.raiddenplus.maxmove;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.MoveSheets.*;

/** Max Ooze's effect, timed like Sword and Shield's. */
final class MoveOoze extends MaxMoveFx.Move {
    static final double BUBBLES = 6 / 60.0;
    static final double GROUND = 31 / 60.0;
    static final double POOL1 = 97 / 60.0;
    static final double PILLAR1 = 112 / 60.0;
    static final double PILLAR2 = 127 / 60.0;
    static final double SPIRE = 167 / 60.0;
    static final double BURST = 186 / 60.0;
    static final double LAST = 289 / 60.0;
    private static final int PURPLE = 0x8C40E0;
    private static final int MAGENTA = 0xF0C4FF;
    private static final int BLUSH = 0xF0C4FF;
    private static final int WHITE = 0xFFFFFF;
    private static final double TEXEL = 1 / 20.0;
    private static final double[][] SPOTS = {{-58, 2.6, POOL1, PILLAR1}, {170, 4.2, 107 / 60.0, PILLAR2},
            {-112, 3.0, 117 / 60.0, PILLAR2 + 0.06}};

    private static final int T = 608 * CELL;
    private static final int CROWNS = T + 224;
    private static final int DROPS = T + 272;
    private static final int BUBBLE_ROW = T + 280;
    private static final int POOLS = T + 304;
    private static final int WIDE = T + 368;
    private static final int SPLATS = T + 464;
    private static final int FIELD = T + 496;
    private static final int[][] SIDE_AT = {{192, 0}, {192, 112}, {0, 224}, {64, 224}};

    MoveOoze() {
        super("maxooze", "Max Ooze", 764, 5.9);
    }

    @Override
    public double launch() {
        return GROUND;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("bubbles at the user", BUBBLES), new Beat("poison spreads from its feet", GROUND),
                new Beat("pools open round the target", POOL1), new Beat("spikes burst up", PILLAR1),
                new Beat("hit: the great spire", SPIRE), new Beat("its burst", BURST), new Beat("shock: poison over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("ooze", 28 / 60.0, Cue.ALWAYS), new Cue("ooze_shock", 260 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 0.75, MaxMoveCam.USER, MaxMoveCam.pose(-14, 1.55, 0.3, 0.5, 62),
                        MaxMoveCam.pose(-18, 1.6, 0.4, 0.5, 62)),
                MaxMoveCam.shot(0.75, POOL1, MaxMoveCam.USER, MaxMoveCam.pose(-30, 1.7, 0.6, 0.3, 66),
                        MaxMoveCam.pose(-38, 1.9, 0.8, 0.28, 66)),
                MaxMoveCam.shot(POOL1, SPIRE - 0.1, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 5.4, 0.9, 0.8, 64),
                        MaxMoveCam.pose(22, 5.2, 0.8, 0.9, 64)),
                MaxMoveCam.shot(SPIRE - 0.1, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 5.0, 0.8, 1.2, 66),
                        MaxMoveCam.pose(12, 5.6, 1.1, 1.4, 66)),
                MaxMoveCam.shot(LAST, 5.9, MaxMoveCam.TARGET, MaxMoveCam.pose(4, 5.6, 2.1, 0.6, 62),
                        MaxMoveCam.pose(-3, 6.8, 2.5, 0.5, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        user(s, p, t);
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            target(s, p, b, t);
        }
    }

    private static void user(Scene s, Painter p, double t) {
        double ku = s.ku();
        double left = quarter((SPIRE + 0.1 - t) / 0.3);
        Body u = s.user;
        if (t < BUBBLES || left <= 0) return;
        double[] feet = {u.x(), u.y() + 0.03, u.z()};
        bubbles(s, p, feet, u.half() + ku * 0.35, u.h() * 1.15, ku * 0.5, 16, t, BUBBLES, POOL1, left, 501);
        double since = t - GROUND;
        double r = u.half() + ku * 0.7;
        if (since < 0) return;
        pool(p, feet, r * 1.25 * outCubic(since / 0.7), 0.3, since, t, left);
        splashes(s, p, feet, r * 0.95, ku * 0.45, 11, since, 0.5, left, 505);
        splashes(s, p, feet, r * 1.1, ku * 0.4, 9, since - 0.42, 0.5, left, 509);
        vapour(s, p, feet, r, ku * 0.6, 6, since, left, 513);
        drops(s, p, feet, r, ku * 1.2, ku * 0.5, 16, since, 1.4, 517);
    }

    private static void target(Scene s, Painter p, Body b, double t) {
        if (t < POOL1) return;
        double kt = s.kt(b);
        double fall = t - LAST;
        double left = quarter(1 - fall / 0.5);
        double[] feet = {b.x(), b.y() + 0.04, b.z()};
        for (int k = 0; k < SPOTS.length; k++) {
            double[] m = SPOTS[k];
            double az = Math.toRadians(m[0]);
            double c = Math.cos(az) * kt * m[1];
            double q = Math.sin(az) * kt * m[1];
            double[] at = {b.x() - s.fwd[0] * c + s.side[0] * q, b.y() + 0.03 + 0.005 * k, b.z() - s.fwd[2] * c + s.side[2] * q};
            if (t < m[2] || left <= 0) continue;
            pool(p, at, kt * 1.6 * outCubic((t - m[2]) / 0.35), 1.1 * k, t - m[2], t, left);
            geyser(p, at, kt, false, t - m[3], fall, t, k);
            splashes(s, p, at, kt * 0.75, kt, 6, t - m[3], 0.45, left, 531 + 20 * k);
            drops(s, p, at, kt * 0.5, kt * 1.6, kt, 8, t - m[3], 1.2, 535 + 20 * k);
        }
        double under = t - 117 / 60.0;
        double since = t - SPIRE;
        if (under >= 0 && left > 0) {
            int f = Math.floorMod((int) Math.floor(t * 5), 2);
            flat(p, add(feet, new double[]{0, 0.02, 0}), kt * (1.0 * outCubic(under / 0.4) + 1.4 * outCubic((since + 0.1) / 0.4)), 0.6,
                    96 * f, WIDE, 96, argb(WHITE, left), false);
        }
        double swell = window(t, SPIRE - 0.4, SPIRE + 0.05, 0.25, 0.1);
        if (swell > 0) p.lightOn(b, 0.1, kt * (0.5 + 0.5 * smooth((since + 0.4) / 0.4)), BLUSH, 0.8 * swell);
        double up = (since + 0.15) / 0.36;
        if (up > 0 && up < 1) {
            double[] at = add(feet, mul(norm(flatTo(feet, p.eye)), -0.6 * kt));
            rise(p, at, kt, 128 + 64 * Math.floorMod((int) Math.floor(t * 12), 2), CROWNS, 64, 48,
                    outCubic(up * 2.2) * (1 - smooth((up - 0.6) / 0.4)));
        }
        if (since >= 0) {
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.3, kt * 1.3, BLUSH, flash);
            geyser(p, add(feet, mul(s.fwd, kt * 1.35)), kt, true, since, fall, t, 0);
            splashes(s, p, feet, kt * 1.7, kt, 9, since, 0.5, left, 621);
            drops(s, p, add(feet, mul(s.fwd, kt * 1.1)), kt * 0.8, kt * 2.4, kt, 20, since, 1.8, 629);
        }
        for (int k = 0; k < 4; k++) {
            double go = t - BURST - 0.45 * k;
            if (go < 0) continue;
            splashes(s, p, feet, kt * (1.9 + 0.2 * (k % 2)), kt, k == 0 ? 11 : 6, go, 0.55, left, 641 + 7 * k);
            splats(s, p, b, kt, k == 0 ? 10 : 4, go, 671 + 7 * k);
        }
        bubbles(s, p, feet, kt * 2.1, kt * 2.2, kt, 9, t, SPIRE, LAST - 0.2, left, 625);
        vapour(s, p, feet, kt * 2.4, kt, 7, t - BURST, left, 701);
        if (b == s.target()) shock(s, p, fall, PURPLE, MAGENTA, 3.6);
        if (!s.hit || fall < 0) return;
        double v = fall / 1.07;
        double fade = quarter((1 - v) / 0.25);
        if (v >= 1) return;
        double r = kt * (1.5 + 3.7 * outCubic(v * 1.25));
        flat(p, add(feet, new double[]{0, 0.03, 0}), r, 0.5 - Math.floor(fall * 12) / 12 * 0.5, 0, FIELD, 256, argb(WHITE, fade), false);
        for (int k = 0; k < 3; k++) {
            splashes(s, p, feet, kt * (1.5 + 3.7 * outCubic((v < 0.18 * k ? 0 : 0.18 * k + 0.1) * 1.25)) * 0.95, kt * 1.15, 10 + 2 * k,
                    fall - 0.19 * k, 0.5, fade, 711 + 3 * k);
        }
        drops(s, p, feet, r * 0.8, kt * 1.9, kt, 24, fall, 1.0, 725);
        bubbles(s, p, feet, r * 0.75, kt * 1.2, kt, 12, t, LAST, LAST + 0.8, fade, 731);
    }

    private static double[] flatTo(double[] from, double[] to) {
        return new double[]{to[0] - from[0], 0, to[2] - from[2]};
    }

    private static void pool(Painter p, double[] at, double half, double turn, double since, double t, double a) {
        flat(p, at, half, turn, 64 * (since < 0.14 ? 0 : 1 + Math.floorMod((int) Math.floor(t * 5), 2)), POOLS, 64, argb(WHITE, a), false);
    }

    private static void rise(Painter p, double[] foot, double k, int x, int y, int w, int h, double show) {
        int up = (int) Math.round(h * Math.min(1, show));
        double q = k * TEXEL;
        double a = near(p, add(foot, new double[]{0, Math.min(up * q, Math.max(0, p.eye[1] - foot[1])), 0}), w * q * 0.3);
        for (int at = 0; at < up; at += 16) {
            int n = Math.min(16, up - at);
            pillar(p, add(foot, new double[]{0, (up - at - n) * q, 0}), w * q / 2, n * q, x, y + at, w, n, argb(WHITE, a), false);
        }
    }

    private static void geyser(Painter p, double[] foot, double k, boolean great, double since, double fall, double t, int i) {
        if (since < 0 || fall > 0.4) return;
        double show = outCubic(since / 0.26) * (fall > 0 ? 1 - inCubic(fall / 0.4) : 1);
        int f = Math.floorMod((int) Math.floor(t * 10) + i, 4);
        if (great) {
            rise(p, foot, k, 96 * (f % 2), T + 112 * (f / 2), 96, 112, show);
        } else {
            rise(p, foot, k, SIDE_AT[f][0], T + SIDE_AT[f][1], 64, 80, show);
        }
    }

    private static void splashes(Scene s, Painter p, double[] feet, double r, double k, int n, double since, double life, double a,
            long salt) {
        double[] see = norm(flatTo(feet, p.eye));
        for (int i = 0; i < n; i++) {
            double u = (since - 0.03 * (i % 4)) / life;
            double az = 2 * Math.PI * (i + 0.6 * hash(s.seed + salt, i)) / n;
            double d = r * (1 + 0.18 * outCubic(u));
            double half = k * TEXEL * 16;
            if (u < 0 || u >= 1 || Math.cos(az) * see[0] + Math.sin(az) * see[2] > 0.3) continue;
            double[] at = {feet[0] + Math.cos(az) * d, feet[1] + half * 0.96, feet[2] + Math.sin(az) * d};
            int f = (int) (u * 4);
            if (i % 3 == 0) {
                card(p, at, half, 0, 32 * f, SPLATS, 32, argb(WHITE, a * near(p, at, half)), false);
            } else {
                card(p, at, half, 0, 192 + 32 * (f % 2), WIDE + 32 * (f / 2), 32, argb(WHITE, a * near(p, at, half)), false);
            }
        }
    }

    private static void splats(Scene s, Painter p, Body b, double kt, int n, double since, long salt) {
        double life = 0.85;
        double[] see = norm(flatTo(b.feet(), p.eye));
        for (int i = 0; i < n && since < life; i++) {
            double az = 2 * Math.PI * (i + 0.7 * hash(s.seed + salt, i)) / n;
            double u = since / life;
            double v = kt * (1.6 + 1.6 * hash(s.seed + salt + 1, i));
            double half = kt * TEXEL * 16 * 0.75;
            double y = kt * (2.6 + 2.2 * hash(s.seed + salt + 3, i)) * since - 0.5 * kt * 7 * since * since;
            double[] at = {b.x() + Math.cos(az) * (kt * 1.3 + v * since), b.y() + kt * 0.3 + y,
                    b.z() + Math.sin(az) * (kt * 1.3 + v * since)};
            if (y > -kt * 0.2 && Math.cos(az) * see[0] + Math.sin(az) * see[2] < 0.3) {
                card(p, at, half, 0, 32 * (1 + (int) (u * 3)), SPLATS, 32, argb(WHITE, near(p, at, half)), false);
            }
        }
    }

    private static void drops(Scene s, Painter p, double[] feet, double r, double high, double k, int n, double since, double life,
            long salt) {
        if (since < 0 || since >= life) return;
        for (int i = 0; i < n; i++) {
            double late = since - 0.5 * life * hash(s.seed + salt, i);
            double az = 2 * Math.PI * hash(s.seed + salt + 1, i);
            double d = r * (0.6 + 0.6 * hash(s.seed + salt + 2, i)) + high * 0.25 * late;
            double y = high * (0.9 + 1.5 * hash(s.seed + salt + 3, i)) * late - 0.5 * high * 3 * late * late;
            double half = k * TEXEL * 4;
            if (late < 0 || y < 0) continue;
            double[] at = {feet[0] + Math.cos(az) * d, feet[1] + y, feet[2] + Math.sin(az) * d};
            card(p, at, half, 0, 128 + 8 * (i % 8), DROPS, 8, argb(WHITE, near(p, at, half)), false);
        }
    }

    private static void bubbles(Scene s, Painter p, double[] feet, double r, double h, double k, int n, double t, double from, double to,
            double a, long salt) {
        for (int i = 0; i < n; i++) {
            double life = 1.0 + 0.5 * hash(s.seed + salt, i);
            double cyc = (t - from) / life + hash(s.seed + salt + 1, i) - 1;
            double age = cyc - Math.floor(cyc);
            double born = t - age * life;
            if (cyc < 0 || born > to) continue;
            long id = (long) Math.floor(cyc) * n + i;
            double az = 2 * Math.PI * hash(s.seed + salt + 2, id);
            double d = r * (0.45 + 0.6 * hash(s.seed + salt + 3, id));
            double half = k * TEXEL * 8 * (i % 3 == 0 ? 0.5 : 1) * Math.min(1, 0.4 + age * 2.4);
            double[] at = {feet[0] + Math.cos(az) * d + 0.5 * half * Math.sin(age * 9 + i),
                    feet[1] + h * age * (0.5 + 0.5 * hash(s.seed + salt + 5, id)), feet[2] + Math.sin(az) * d};
            int f = age > 0.84 ? 4 + Math.min(3, (int) ((age - 0.84) / 0.04)) : Math.floorMod((int) Math.floor(t * 8) + i, 4);
            card(p, at, half, 0, 128 + 16 * f, BUBBLE_ROW, 16, argb(WHITE, a * near(p, at, half)), false);
        }
    }

    private static void vapour(Scene s, Painter p, double[] feet, double r, double k, int n, double since, double a, long salt) {
        if (since < 0) return;
        double[] see = norm(flatTo(feet, p.eye));
        for (int i = 0; i < n; i++) {
            double cyc = since / 1.3 - i / (double) n;
            double age = cyc - Math.floor(cyc);
            if (cyc < 0) continue;
            double az = 2 * Math.PI * hash(s.seed + salt, (long) Math.floor(cyc) * n + i);
            double half = k * TEXEL * 16 * (0.5 + 0.4 * outCubic(age));
            if (Math.cos(az) * see[0] + Math.sin(az) * see[2] > 0.4) continue;
            double[] at = {feet[0] + Math.cos(az) * r * (0.8 + 0.3 * age), feet[1] + half * 0.75 + k * 0.4 * age,
                    feet[2] + Math.sin(az) * r * (0.8 + 0.3 * age)};
            card(p, at, half, 0, 192 + 32 * (i % 2), POOLS + 32 * (i / 2 % 2), 32,
                    argb(WHITE, 0.75 * a * quarter((1 - age) / 0.35) * near(p, at, half)), false);
        }
    }
}
