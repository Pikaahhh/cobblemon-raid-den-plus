package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Rockfall, timed from Sword's eg770_shock.bseq (frame numbers at 60 a second). The sound starts at 2 and dust rises at the
 * rock's foot at 38. A tall stone pillar heaves up out of the ground in front of the user from about 1.0 s and rises away by 2.7 s
 * (these two times are judged from gameplay, not the sequence file). Its shadow spreads over the target at 169, it crashes down
 * upright from 229 to 271, half buried, throwing up rubble and dust, the shock sound plays at 310 and dark dust runs out over the
 * field at 319 (the sandstorm).
 * <p>The pillar is a stack of olive-mustard blocks narrowing to a blunt top; at the target it comes down and stands leaning
 * (TARGET_LEAN). The bits breaking off it, the rubble round its foot and the rock thrown at the crash are dark brown, and the crash
 * flashes pale yellow at its foot with cream and tan dust. MaxMoveCam keeps the camera out of the user.
 */
final class MoveRockfall extends MaxMoveFx.Move {
    static final double CHARGE = 0, BREAK = 1.0, HEAVE = 1.25, RISE = 2.2, SHADOW = 169 / 60.0, CRASH = 229 / 60.0, LAST = 319 / 60.0;
    private static final int DUST = 0xA88C5C, DARKDUST = 0x5A4A36, ORANGE = 0xFFA040, PALE = 0xFFE0A8, CREAM = 0xD8C490, DARKROCK = 0xFF5E4C38,
            RUBBLE = 0xFF806A4C, PILLAR = 0xFFCCBC64, PILLAR_DARK = 0xFFB0A052;
    /** How far the pillar leans at the target (of its height over its length): it comes down and stands tilted. */
    static final double TARGET_LEAN = 0.14;
    /** The pillar at the user and at the target: its half width and height (times ku or kt). */
    static final double USER_W = 0.26, USER_H = 1.35, TARGET_W = 0.78, TARGET_H = 3.0;

    MoveRockfall() {
        super("maxrockfall", "Max Rockfall", 770, 6.8);
    }

    @Override
    public double launch() {
        return BREAK;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the user roars under arcs of light", CHARGE), new Beat("rock breaks off", BREAK), new Beat("the great rock heaves up", HEAVE), new Beat("it rises away", RISE), new Beat("its shadow over the target", SHADOW),
                new Beat("hit: the crash", CRASH), new Beat("shock: the blast and the sandstorm", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("rockfall", 2 / 60.0, Cue.ALWAYS), new Cue("rockfall_shock", 310 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, BREAK, MaxMoveCam.USER, MaxMoveCam.pose(0, 1.5, 0.3, 0.6, 58), MaxMoveCam.pose(0, 1.4, 0.3, 0.62, 58)),
                MaxMoveCam.shot(BREAK, 2.6, MaxMoveCam.USER, MaxMoveCam.pose(-32, 1.9, 0.12, 0.55, 64, 0.12), MaxMoveCam.pose(-36, 2.0, 0.12, 1.35, 64, 0.12)),
                MaxMoveCam.shot(2.6, SHADOW + 0.3, MaxMoveCam.TARGET, MaxMoveCam.pose(20, 1.0, 4.6, 0, 62), MaxMoveCam.pose(20, 0.9, 4.2, 0, 62)),
                MaxMoveCam.shot(SHADOW + 0.3, CRASH, MaxMoveCam.TARGET, MaxMoveCam.pose(30, 2.6, 0.2, 2.6, 66), MaxMoveCam.pose(28, 2.6, 0.2, 1.2, 66)),
                MaxMoveCam.shot(CRASH, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(16, 3.6, 0.6, 1.0, 62), MaxMoveCam.pose(12, 3.9, 0.65, 1.1, 62)),
                MaxMoveCam.shot(LAST, 6.8, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.5, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.9, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        double[] spot = s.atFront(0, 0.35, 0);
        spot[1] = u.y();
        // arcs of light round the user as it roars
        double arcs = window(t, CHARGE, BREAK + 0.2, 0.15, 0.3);
        for (int i = 0; i < 2 && arcs > 0; i++) {
            double r = Math.max(u.h(), u.w()) * (0.8 + 0.12 * i);
            p.plane(RING, u.at(0.45), mul(s.side, r), new double[]{0, r, 0}, argb(i % 2 == 0 ? 0xFFFFFF : 0xFFB0D8, 0.2 * arcs), true);
        }
        // the great pillar heaving up out of the ground in front of the user, taller than it, bits breaking off, dust at its foot, then
        // rising away
        double yaw = Math.atan2(s.fwd[2], s.fwd[0]) + 0.3;
        if (t >= BREAK && t < RISE + 0.5) {
            double up = outCubic((t - BREAK) / (HEAVE - BREAK + 0.5)), away = inCubic(Math.max(0, (t - RISE + 0.2) / 0.7));
            double w = ku * USER_W, h = ku * USER_H;
            double[] base = {spot[0], spot[1] - h * 1.05 * (1 - up) + ku * 5 * away, spot[2]};
            pillar(p, base, w, h, yaw, 0.08);
            if (away < 0.5) burst(s, p, new double[]{spot[0], spot[1] + w * 0.3, spot[2]}, ku * 1.4, -ku * 0.2, 22, t - HEAVE, 1.4, PUFF, ku * 0.16, new int[]{DUST, DARKDUST}, false, 1001);
            for (int i = 0; i < 8 && t - BREAK < 1.2; i++) {
                double sk = t - BREAK - 0.08 * i;
                if (sk < 0) continue;
                double az = 2 * Math.PI * hash(s.seed + 1002, i), bh = w * 0.25;
                double[] c = {spot[0] + Math.cos(az) * w * (1.2 + sk), spot[1] + Math.max(0, w * 3 * sk - ku * 3 * sk * sk) + bh, spot[2] + Math.sin(az) * w * (1.2 + sk)};
                p.block(ROCK, c, bh, bh, bh, sk * 4, sk * 3, DARKROCK);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t, yaw);
    }

    /** The pillar: LAYERS blocks stacked from its foot at base, each narrower than the one under it (to a blunt top), leaning lean of
     *  its height over its length, halfW across at the foot, height tall, turned yaw; the layers' shades alternate a little. */
    private static void pillar(Painter p, double[] base, double halfW, double height, double yaw, double lean) {
        double[] across = {Math.cos(yaw), 0, Math.sin(yaw)};
        double lh = height / LAYERS.length;
        for (int i = 0; i < LAYERS.length; i++) {
            double k = LAYERS[i], y = lh * (i + 0.5), off = lean * y;
            double[] c = {base[0] + across[0] * off, base[1] + y, base[2] + across[2] * off};
            p.block(ROCK, c, halfW * k, lh * 0.5 + 0.01, halfW * k * 0.85, yaw + 0.06 * (i % 3 - 1), 0, i % 2 == 0 ? PILLAR : PILLAR_DARK);
        }
    }

    /** The pillar's layers' widths, foot to top. */
    private static final double[] LAYERS = {1.0, 0.95, 0.88, 0.8, 0.68, 0.5};

    private void target(Scene s, Painter p, Body b, double t, double yaw) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        double w = kt * TARGET_W, h = kt * TARGET_H;
        // its shadow spreading over the target, then the pillar coming down on it, upright
        double shade = window(t, SHADOW - 0.2, CRASH + 0.1, 0.3, 0.05);
        if (shade > 0) p.flat(DISC, feet, w * 2.6 * smooth((t - SHADOW + 0.2) / 1.0), 0, argb(0x14100C, 0.7 * shade), false);
        if (t >= SHADOW && t < CRASH) {
            double u = (t - SHADOW) / (CRASH - SHADOW), fall = inCubic(u) * 0.8 + u * 0.2;
            pillar(p, new double[]{b.x(), b.y() - h * 0.2 + kt * 7 * (1 - fall), b.z()}, w, h, yaw, TARGET_LEAN);
        }
        // the crash: the pillar standing half buried, a ring of rubble thrown up round its foot, gold bursts there, dust and rock
        // spraying out; it sinks away with the shock
        if (t >= CRASH) {
            double since = t - CRASH, sink = smooth((t - LAST) / 0.45);
            if (sink < 1) pillar(p, new double[]{b.x(), b.y() - h * (0.2 + 0.9 * sink), b.z()}, w, h, yaw, TARGET_LEAN);
            // a pale yellow flash at its foot as it lands, lighting the dust
            double hitFlash = since < 0.05 ? since / 0.05 : 1 - (since - 0.05) / 0.3;
            if (hitFlash > 0) p.lightOn(b, 0.15, kt * 1.5, PALE, hitFlash);
            for (int i = 0; i < 12 && sink < 1; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 1031, i)) / 12, d = w * (1.25 + 0.5 * hash(s.seed + 1032, i));
                double pop = Math.max(0, Math.sin(Math.min(1, since / 0.35) * Math.PI)) * kt * 0.3, bh = w * (0.22 + 0.16 * hash(s.seed + 1033, i));
                double[] c = {b.x() + Math.cos(az) * d, b.y() + bh * 0.5 + pop - bh * 1.6 * sink, b.z() + Math.sin(az) * d};
                p.block(ROCK, c, bh, bh, bh, az + i, 0.35 * (hash(s.seed + 1034, i) - 0.5), i % 2 == 0 ? RUBBLE : DARKROCK);
            }
            double gold = window(t, CRASH, CRASH + 0.45, 0.02, 0.3);
            for (int i = 0; i < 3 && gold > 0; i++) {
                double az = 2 * Math.PI * (i + 0.3) / 3 + 0.5;
                double[] at = {b.x() + Math.cos(az) * w * 1.1, b.y() + kt * 0.2, b.z() + Math.sin(az) * w * 1.1};
                p.spin(BURST, at, kt * (0.3 + 0.5 * outCubic(since / 0.15)), i * 0.7, argb(0xFFFFFF, 0.9 * gold), false);
            }
            burst(s, p, new double[]{b.x(), b.y() + kt * 0.2, b.z()}, kt * 3, -kt * 0.3, 26, since, 1.8, PUFF, kt * 0.4, new int[]{CREAM, DUST}, false, 1011);
            for (int i = 0; i < 14 && since < 1.5; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1012, i), v = kt * (1.4 + hash(s.seed + 1013, i)), up = kt * (2 + 2 * hash(s.seed + 1014, i));
                double y = up * since - 0.5 * kt * 8 * since * since;
                if (y < -0.2 && since > 0.3) continue;
                double bh = kt * (0.07 + 0.06 * hash(s.seed + 1015, i));
                p.block(ROCK, new double[]{b.x() + Math.cos(az) * v * since, b.y() + Math.max(0, y) + bh, b.z() + Math.sin(az) * v * since}, bh, bh, bh, since * 4 + i, since * 3, DARKROCK);
            }
            if (since < 0.7) p.flat(SHOCK, feet, kt * (0.6 + 2 * outCubic(since / 0.7)), 0, argb(DUST, 0.7 * (1 - since / 0.7)), true);
        }
        // the shock: an orange blast, then dark dust running out over the field with rock in it (the sandstorm)
        double blast = s.hit ? window(t, LAST, LAST + 0.5, 0.04, 0.4) : 0;
        if (blast > 0) p.lightOn(b, 0.4, kt * 1.6, ORANGE, blast);
        shock(s, p, t - LAST, DUST, PALE, 3.8);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.6 * outCubic(Math.min(1, u / 1.1))), gone = 1 - smooth((u - 0.9) / 0.5);
            for (int i = 0; i < 30 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 1021, i)) / 30;
                double[] at = {b.x() + Math.cos(az) * reach, b.y() + kt * (0.15 + 0.2 * hash(s.seed + 1022, i)), b.z() + Math.sin(az) * reach};
                p.spin(PUFF, at, kt * 0.4, az + u, argb(i % 2 == 0 ? DARKDUST : DUST, 0.85 * quarter(gone)), false);
            }
            for (int i = 0; i < 40; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1023, i) + u * 1.5, d = kt * 3.5 * Math.sqrt(hash(s.seed + 1024, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * 1.5 * hash(s.seed + 1025, i), b.z() + Math.sin(az) * d};
                p.sprite(SAND, at, kt * 0.12, argb(DUST, 0.8 * window(t, LAST + 0.3, 6.8, 0.3, 0.4)), false);
            }
        }
    }
}
