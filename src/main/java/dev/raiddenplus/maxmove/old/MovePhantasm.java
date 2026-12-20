package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Phantasm, timed from Sword's eg762_shock.bseq (frame numbers at 60 a second). Ghostly fire covers the user from 0 while
 * haunted objects (a chair, boots, a cup, a teapot) rise round it (sound at 6). They fly off trailing fire at 43, circle the target
 * and burst at 169, dark towers burst up at 193 and are drawn in at 209. The shock sound plays at 242, the dark clears at 279 and
 * magenta splashes out over the field at 282.
 * <p>The crackles on the user are pink and white, its wisps see-through. The haunted objects are grey-white with a magenta glow, a little bigger round the
 * user. After their burst a dark dome falls over the target, a magenta rim at its foot, until the towers burst out of it; the towers
 * are bright magenta with a pale core round dark violet edges.
 */
final class MovePhantasm extends MaxMoveFx.Move {
    static final double FIRE = 0, FOLLOW = 43 / 60.0, BOMB = 169 / 60.0, TOWERS = 193 / 60.0, DRAWN = 209 / 60.0, END = 279 / 60.0, LAST = 282 / 60.0;
    private static final int MAGENTA = 0xFF3CE6, PURPLE = 0x8C3CFF, LILAC = 0xF0B4FF, PINKISH = 0xFFC8F0, DARK = 0x1E0A2E, WHITE = 0xFFFFFF, GREY = 0xDCD0E6,
            VIOLET = 0x2C0E5C;
    /** The ghostly fire's wisps, faint enough to see through. */
    private static final double WISP_ALPHA = 0.4;
    private static final int[] THINGS = {CHAIR, BOOT, CUP, POT, BOOT, CHAIR, POT, CUP};

    MovePhantasm() {
        super("maxphantasm", "Max Phantasm", 762, 6.0);
    }

    @Override
    public double launch() {
        return FOLLOW;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("ghostly fire, haunted things come up", FIRE), new Beat("the things fly off", FOLLOW), new Beat("hit: their burst", BOMB),
                new Beat("dark towers burst up", TOWERS), new Beat("drawn in", DRAWN), new Beat("the dark gone", END), new Beat("shock: magenta over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("phantasm", 6 / 60.0, Cue.ALWAYS), new Cue("phantasm_shock", 242 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 0.55, MaxMoveCam.USER, MaxMoveCam.pose(0, 0.95, 0.72, 0.75, 56), MaxMoveCam.pose(0, 0.88, 0.72, 0.75, 56)),
                MaxMoveCam.shot(0.55, 1.35, MaxMoveCam.USER, MaxMoveCam.pose(-14, 1.6, 0.35, 0.55, 62), MaxMoveCam.pose(-8, 1.75, 0.35, 0.55, 62)),
                MaxMoveCam.shot(1.35, BOMB, MaxMoveCam.TARGET, MaxMoveCam.pose(20, 3.8, 0.45, 0.7, 62), MaxMoveCam.pose(16, 3.4, 0.4, 0.7, 62)),
                MaxMoveCam.shot(BOMB, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 2.9, 0.2, 1.3, 64), MaxMoveCam.pose(8, 3.2, 0.25, 1.5, 64)),
                MaxMoveCam.shot(LAST, 6.0, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // ghostly fire all over the user, dark crackles on it
        double fire = window(t, FIRE, 1.6, 0.15, 0.4);
        if (fire > 0) {
            glow(p, s.atStart(0.05, 0.3), Math.min(ku, Math.max(u.h(), u.w())) * 0.3, MAGENTA, 0.18 * fire);
            // the wisps are see-through, as ghostly fire
            rising(s, p, u.feet(), u.w() * 0.55, u.h() * 1.05, 26, 0.7, t, FIRE, 1.6, WISP, 0.07 * ku, new int[]{MAGENTA, PURPLE, LILAC}, 1201, WISP_ALPHA);
            crackle(s, p, u, t, 3, ku * 0.03, 0.8 * fire, 1202, WHITE, MAGENTA);
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the haunted things: up round the user, then flying off trailing fire to circle the target, then their burst
        for (int i = 0; i < THINGS.length; i++) {
            double born = 0.1 + 0.05 * i, leave = FOLLOW + 0.08 * i, arrive = 1.75 + 0.1 * i;
            if (t < born || t >= BOMB) continue;
            double az = 2 * Math.PI * i / THINGS.length + t * 1.6, rise = smooth((t - born) / 0.4);
            double[] home = {u.x() + Math.cos(az) * (u.w() * 0.6 + ku * 0.35), u.y() + u.h() * (0.3 + 0.5 * hash(s.seed + 1211, i)) * rise, u.z() + Math.sin(az) * (u.w() * 0.6 + ku * 0.35)};
            double rr = b0.w() * 0.6 + kt0 * 0.8;
            double[] there = {b0.x() + Math.cos(az) * rr, b0.y() + kt0 * (0.3 + 0.7 * hash(s.seed + 1212, i)), b0.z() + Math.sin(az) * rr};
            double[] at;
            double size;
            if (t < leave) {
                at = home;
                size = ku * 0.16;
            } else if (t < arrive) {
                double k = smooth((t - leave) / (arrive - leave));
                double[] c = add(lerp(home, there, 0.5), new double[]{0, s.dist * 0.25, 0});
                at = curve(home, c, there, k);
                size = lerp(ku * 0.16, kt0 * 0.3, k);
                double[] back = curve(home, c, there, Math.max(0, k - 0.06));
                p.ribbon(STREAK, back, at, size * 0.5, argb(MAGENTA, 0.5), true);
            } else {
                double pull = smooth((t - arrive) / (BOMB - arrive));
                at = lerp(there, b0.at(0.5), pull * 0.7);
                size = kt0 * 0.3;
            }
            // faded out as one comes past the lens, since the camera is close on the user's face as they come up round it
            double near = quarter(p.nearFade(at));
            p.spin(THINGS[i], at, size, Math.sin(t * 3 + i) * 0.5, argb(GREY, 0.95 * near), false);
            p.sprite(GLOW, at, size * 1.5, argb(MAGENTA, 0.35 * near), true);
            p.sprite(WISP, add(at, new double[]{0, size * 0.6, 0}), size * 0.6, argb(MAGENTA, WISP_ALPHA * near), true);
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] feet = {b.x(), b.y() + 0.05, b.z()};
        // the burst: a white-magenta flash and rays
        if (t >= BOMB) {
            double since = t - BOMB;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) {
                p.lightOn(b, 0.45, kt * 1.3, PINKISH, flash);
                double[] lit = p.onFront(b, 0.45);
                p.spin(FLASH, lit, kt * 1.3 * p.kept(b.at(0.45), lit), 0.3, argb(WHITE, quarter(flash)), true);
            }
            burst(s, p, b.at(0.45), kt * 3.2, 0, 20, since, 0.8, STREAK, kt * 0.1, new int[]{MAGENTA, LILAC}, true, 1221);
        }
        // a dark dome falling over it after the burst, a magenta rim at its foot, until the towers burst out of it
        double dome = window(t, BOMB + 0.15, TOWERS + 0.15, 0.15, 0.1);
        if (dome > 0) {
            double r = kt * 2.0 * outCubic((t - BOMB - 0.15) / 0.3);
            p.flat(DISC, feet, r * 1.2, 0, argb(DARK, 0.75 * dome), false);
            p.dome(SOLID, new double[]{b.x(), b.y() + 0.02, b.z()}, r, r * 0.8, 10, 3, 0, argb(VIOLET, 0.55 * dome), false);
            p.flat(RING, feet, r * 1.03, t, argb(MAGENTA, 0.85 * dome), true);
        }
        // dark towers bursting up round it, black splashes, dust; drawn in at the end
        if (t >= TOWERS && t < END + 0.1) {
            double since = t - TOWERS, grow = outCubic(since / 0.3), gone = 1 - smooth((t - END + 0.25) / 0.35);
            double pull = t >= DRAWN ? 1 - 0.25 * smooth((t - DRAWN) / 1.0) : 1;
            p.flat(DISC, feet, kt * 2.4 * grow, 0, argb(DARK, 0.75 * gone), false);
            for (int i = 0; i < 7; i++) {
                double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 1231, i)) / 7, d = kt * (0.7 + 0.8 * hash(s.seed + 1232, i)) * pull;
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                double h = kt * (2.0 + 1.6 * hash(s.seed + 1233, i)) * outCubic((since - 0.05 * i) / 0.3);
                if (h <= 0) continue;
                double w = kt * (0.25 + 0.15 * hash(s.seed + 1234, i));
                // bright magenta with a pale core round dark violet edges
                p.pillar(SOLID, base, w, h, argb(VIOLET, 0.85 * gone), false);
                p.pillar(STREAK, base, w * 1.2, h, argb(i % 3 == 2 ? PURPLE : MAGENTA, 0.95 * gone), true);
                p.pillar(STREAK, base, w * 0.45, h * 0.9, argb(PINKISH, 0.7 * gone), true);
            }
            burst(s, p, b.at(0.3), kt * 3, kt * 3, 26, since, 1.2, BLOBS, kt * 0.14, new int[]{DARK, 0x3A1050}, false, 1235);
            p.lightOn(b, 0.4, kt * 0.8, MAGENTA, 0.35 * gone);
        }
        // the shock: magenta splashed over the dark ground, running out over the field
        shock(s, p, t - LAST, MAGENTA, PURPLE, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.7) / 0.5);
            p.flat(DISC, feet, reach * 0.9, 0, argb(DARK, 0.5 * quarter(gone)), false);
            for (int i = 0; i < 26 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 1241, i), d = reach * (0.3 + 0.7 * hash(s.seed + 1242, i));
                p.phase = hash(s.seed + 1236, i);
                p.flat(BLOBS, new double[]{b.x() + Math.cos(az) * d, b.y() + 0.07, b.z() + Math.sin(az) * d}, kt * 0.35, az, argb(i % 3 == 0 ? DARK : MAGENTA, 0.85 * quarter(gone)), i % 3 != 0);
            }
        }
    }

    /** MoveLightning's crackles on a body in a move's own two colours (pink and white here; the shared ones are yellow and white). */
    static void crackle(Scene s, Painter p, Body b, double t, int n, double w, double a, long salt, int c0, int c1) {
        if (a <= 0) return;
        int step = (int) Math.floor(t / 0.07);
        double k = Math.max(1, b.h());
        for (int i = 0; i < n; i++) {
            long id = step * 31L + i;
            double az = 2 * Math.PI * hash(s.seed + salt, id), up = 0.1 + 0.85 * hash(s.seed + salt + 1, id), r = b.w() * 0.5 + 0.06 * k;
            double[] from = {b.x() + Math.cos(az) * r, b.y() + b.h() * up, b.z() + Math.sin(az) * r};
            double[] to = add(from, new double[]{(hash(s.seed + salt + 2, id) - 0.5) * 0.45 * k, (hash(s.seed + salt + 3, id) - 0.3) * 0.35 * k, (hash(s.seed + salt + 4, id) - 0.5) * 0.45 * k});
            p.phase = hash(s.seed + 151, i);
            p.ribbon(BOLT, from, to, w, argb(i % 3 == 0 ? c0 : c1, a), true);
        }
        p.phase = 0;
    }
}
