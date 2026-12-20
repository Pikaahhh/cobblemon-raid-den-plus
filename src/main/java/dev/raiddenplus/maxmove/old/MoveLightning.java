package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Lightning, timed from Sword's eg759_shock.bseq (frame numbers at 60 a second). The user crackles with electricity from 0
 * (sound at 6) and roars at 30, a storm cloud gathers over the target at 70, wind comes down at 150 and a bolt strikes at 160. The
 * great strike lands at 195, the shock sound plays at 248 and lightning runs out over the field in a ring at 285 (Electric Terrain).
 * <p>Sword blacks out the sky for this move; here the screen is never darkened and the cloud and lightning are drawn in the world.
 * <p>The user has only a few small bolts on it, with round glowing sparks (GLOW) floating up round it. The storm cloud is pale grey
 * with a dark ring, an eye, under its glowing heart. Before the strike a thin straight light comes down from the heart to the
 * target, a yellow halo hangs over the target and a dome of yellow light swells round its feet, while the wind comes down as a crown
 * of white streaks fanning out over the ground round its foot. The great strike throws long rays of yellow and orange light out, and
 * its rock is dark slabs.
 */
final class MoveLightning extends MaxMoveFx.Move {
    static final double SHOUT = 30 / 60.0, CLOUD_AT = 70 / 60.0, WIND_AT = 150 / 60.0, BOLT_AT = 160 / 60.0, STRIKE = 195 / 60.0, LAST = 285 / 60.0;
    private static final int YELLOW = 0xFFE83C, PALE = 0xFFFAC8, WHITE = 0xFFFFFF, GREY = 0xA8A6B0, DARK = 0x7C7A86, ORANGE = 0xFFB030;
    private static final int[] SPARKS = {YELLOW, PALE, WHITE};

    MoveLightning() {
        super("maxlightning", "Max Lightning", 759, 6.1);
    }

    @Override
    public double launch() {
        return SHOUT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the user lit up", 0), new Beat("its roar", SHOUT), new Beat("the storm cloud over the target", CLOUD_AT), new Beat("the wind down", WIND_AT),
                new Beat("the bolt down", BOLT_AT), new Beat("hit: the great strike", STRIKE), new Beat("shock: lightning over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("lightning", 6 / 60.0, Cue.ALWAYS), new Cue("lightning_shock", 248 / 60.0, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, CLOUD_AT, MaxMoveCam.USER, MaxMoveCam.pose(10, 1.5, 0.15, 0.5, 58), MaxMoveCam.pose(6, 1.3, 0.2, 0.55, 56)),
                MaxMoveCam.shot(CLOUD_AT, STRIKE, MaxMoveCam.TARGET, MaxMoveCam.pose(28, 2.4, 0.2, 2.4, 62), MaxMoveCam.pose(22, 2.6, 0.25, 2.0, 62)),
                MaxMoveCam.shot(STRIKE, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(14, 3.0, 0.5, 1.5, 60), MaxMoveCam.pose(8, 3.5, 0.6, 1.8, 62)),
                MaxMoveCam.shot(LAST, 6.1, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.5, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.9, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        // the user lit up: crackling bolts over it, sparks, a light at its heart
        double lit = window(t, 0, CLOUD_AT + 0.3, 0.2, 0.3);
        if (lit > 0) {
            glow(p, s.atStart(0.05, 0.3), ku * 0.3, YELLOW, 0.6 * lit);
            crackle(s, p, u, t, 5, ku * 0.09, lit, 201);
            rising(s, p, u.feet(), u.w() * 0.7, u.h(), 24, 0.6, t, 0, CLOUD_AT, GLOW, 0.035 * ku, SPARKS, 202);
        }
        // the roar: a ring out from in front of its middle (Scene.atStart; fitted to the frame)
        double roar = window(t, SHOUT, SHOUT + 0.5, 0.05, 0.4);
        if (roar > 0) {
            double k = outCubic((t - SHOUT) / 0.5);
            double[] head = s.atStart(0.05, 0.3);
            p.sprite(RING, head, p.fit(head, ku * (0.3 + 0.7 * k)), argb(YELLOW, 0.8 * roar * p.nearFade(head)), true);
            p.flat(SHOCK, new double[]{u.x(), u.y() + 0.05, u.z()}, ku * (0.4 + 0.9 * k), 0, argb(YELLOW, 0.6 * roar), true);
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] sky = {b.x(), b.y() + kt * 3.4, b.z()}, feet = {b.x(), b.y() + 0.05, b.z()};
        // the storm cloud: dark puffs closing in and turning, a light at its heart, bolts inside it
        double cloud = window(t, CLOUD_AT, STRIKE + 0.9, 0.4, 0.5);
        if (cloud > 0) {
            double close = smooth((t - CLOUD_AT) / 1.0);
            for (int i = 0; i < 18; i++) {
                double az = 2 * Math.PI * i / 18 + t * 0.6, d = kt * (0.4 + 0.9 * hash(s.seed + 211, i)) * (1.6 - 0.6 * close);
                double[] at = {sky[0] + Math.cos(az) * d, sky[1] + kt * 0.2 * (hash(s.seed + 212, i) - 0.5), sky[2] + Math.sin(az) * d};
                p.phase = hash(s.seed + 214, i);
                p.spin(CLOUD, at, kt * (0.45 + 0.25 * hash(s.seed + 213, i)), az, argb(i % 3 == 0 ? GREY : DARK, 0.92 * cloud), false);
            }
            // a dark ring under the heart, an eye in the cloud, until the bolt
            double eye = window(t, CLOUD_AT + 0.3, BOLT_AT, 0.3, 0.2);
            if (eye > 0) p.flat(RING, new double[]{sky[0], sky[1] - kt * 0.25, sky[2]}, kt * 0.75 * close, t * 0.6, argb(0x2A2418, 0.8 * eye), false);
            double heart = 0.6 + 0.4 * ((int) Math.floor(t * 10) % 2);
            p.light(sky, kt * 0.7 * close, YELLOW, cloud * heart * 0.9);
            int step = (int) Math.floor(t / 0.08);
            for (int i = 0; i < 4; i++) {
                double az = 2 * Math.PI * hash(s.seed + 214, step * 7L + i), d = kt * 0.8;
                double[] a = {sky[0] + Math.cos(az) * d, sky[1], sky[2] + Math.sin(az) * d};
                p.ribbon(BOLT, a, lerp(a, sky, 0.7), kt * 0.06, argb(YELLOW, 0.9 * cloud), true);
            }
        }
        // the wind coming down: a crown of white streaks round its foot, fanning out over the ground
        double wind = window(t, WIND_AT, BOLT_AT + 0.4, 0.05, 0.3);
        for (int i = 0; i < 10 && wind > 0; i++) {
            double az = 2 * Math.PI * (i + 0.3 * hash(s.seed + 215, i)) / 10, k = outCubic((t - WIND_AT) / 0.5), d = kt * (0.5 + 1.0 * k);
            double[] base = {b.x() + Math.cos(az) * d, b.y() + 0.05, b.z() + Math.sin(az) * d};
            double[] tip = {base[0] + Math.cos(az) * kt * 0.35, b.y() + kt * (0.8 - 0.5 * k), base[2] + Math.sin(az) * kt * 0.35};
            p.ribbon(STREAK, base, tip, kt * 0.08, argb(WHITE, 0.7 * wind), true);
        }
        // before the strike: a thin straight light down from the heart, a yellow halo over the target, a glowing dome
        double down = window(t, BOLT_AT - 0.1, STRIKE, 0.05, 0.05);
        if (down > 0) {
            p.ribbon(STREAK, sky, feet, kt * 0.05, argb(WHITE, 0.8 * down), true);
            p.flat(RING, new double[]{b.x(), b.y() + kt * 1.1, b.z()}, kt * 0.45, t * 3, argb(YELLOW, 0.85 * down), true);
        }
        // the dome: a stepped light at its feet with the ground cutting off its lower half, a light rather than a solid shape
        double dome = window(t, BOLT_AT, STRIKE + 0.1, 0.02, 0.1);
        if (dome > 0) p.light(feet, kt * 0.85 * outCubic((t - BOLT_AT) / 0.25), YELLOW, 0.9 * dome);
        // the bolt down onto it, then the great strike: a column of lightning, a cracked ground, rock thrown up
        double bolt = window(t, BOLT_AT, LAST + 0.3, 0.02, 0.4);
        if (bolt > 0) {
            double strike = t >= STRIKE ? 1 : 0;
            int step = (int) Math.floor(t / 0.06);
            int n = strike > 0 ? 5 : 2;
            for (int i = 0; i < n; i++) {
                double jx = (hash(s.seed + 221, step * 5L + i) - 0.5) * kt * 0.5, jz = (hash(s.seed + 222, step * 5L + i) - 0.5) * kt * 0.5;
                double[] top = {sky[0] + jx, sky[1], sky[2] + jz};
                double[] mid = {b.x() - jz * 0.8, b.y() + kt * 1.6, b.z() + jx * 0.8};
                double w = kt * (i == 0 ? 0.16 : 0.08) * (1 + strike);
                p.phase = 0.5 * i;
                p.ribbon(BOLT, top, mid, w, argb(i == 0 ? WHITE : YELLOW, bolt), true);
                p.ribbon(BOLT, mid, feet, w, argb(i == 0 ? WHITE : YELLOW, bolt), true);
            }
            if (strike > 0) p.pillar(STREAK, feet, kt * 0.5, kt * 3.6, argb(YELLOW, 0.7 * bolt), true);
        }
        if (t >= BOLT_AT && t < BOLT_AT + 0.4) p.lightOn(b, 0.3, kt * 0.9, PALE, 1 - (t - BOLT_AT) / 0.4);
        if (t >= STRIKE) {
            double since = t - STRIKE;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.35;
            if (flash > 0) p.lightOn(b, 0.4, kt * 1.3, WHITE, flash);
            double crack = window(t, STRIKE, LAST + 0.6, 0.1, 0.5);
            p.flat(CRACK, feet, kt * (0.6 + 1.2 * outCubic(since / 0.4)), 1.1, argb(YELLOW, 0.75 * crack), true);
            // long rays of yellow and orange light thrown out
            double rays = window(t, STRIKE, STRIKE + 0.5, 0.02, 0.3);
            for (int i = 0; i < 10 && rays > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 225, i)) / 10, el = Math.toRadians(10 + 55 * hash(s.seed + 226, i));
                double len = kt * (2.0 + 1.5 * hash(s.seed + 227, i)), out = outCubic(since / 0.2);
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, from = b.at(0.2);
                p.ribbon(STREAK, add(from, mul(dir, kt * 0.3 + len * 0.4 * out)), add(from, mul(dir, kt * 0.3 + len * out)), kt * 0.06, argb(i % 2 == 0 ? YELLOW : ORANGE, 0.85 * rays), true);
            }
            // its rock: dark slabs
            MoveGeyser.rocks(s, p, b, since, kt, 14, 0.09, 1.0, 0xFF3E3C44, 141);
            burst(s, p, b.at(0.2), kt * 3, kt * 5, 26, since, 1.2, SHARD, kt * 0.1, new int[]{YELLOW, PALE}, true, 231);
            crackle(s, p, b, t, 10, kt * 0.08, crack, 232);
        }
        // the shock: lightning running out over the field
        shock(s, p, t - LAST, YELLOW, PALE, 3.8);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.6 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.8) / 0.5);
            int step = (int) Math.floor(t / 0.07);
            for (int i = 0; i < 14 && gone > 0; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed + 241, step * 14L + i)) / 14;
                double[] a = {b.x() + Math.cos(az) * reach * 0.3, b.y() + 0.08, b.z() + Math.sin(az) * reach * 0.3};
                double[] c = {b.x() + Math.cos(az + 0.15) * reach, b.y() + 0.08, b.z() + Math.sin(az + 0.15) * reach};
                p.phase = hash(s.seed + 136, i);
                p.ribbon(BOLT, a, c, kt * 0.07, argb(i % 2 == 0 ? YELLOW : PALE, 0.9 * quarter(gone)), true);
            }
        }
    }

    /** Short bolts crackling over a Pokémon's body, a few frames each. */
    static void crackle(Scene s, Painter p, Body b, double t, int n, double w, double a, long salt) {
        if (a <= 0) return;
        int step = (int) Math.floor(t / 0.07);
        double k = Math.max(1, b.h());
        for (int i = 0; i < n; i++) {
            long id = step * 31L + i;
            double az = 2 * Math.PI * hash(s.seed + salt, id), up = 0.1 + 0.85 * hash(s.seed + salt + 1, id), r = b.w() * 0.5 + 0.06 * k;
            double[] from = {b.x() + Math.cos(az) * r, b.y() + b.h() * up, b.z() + Math.sin(az) * r};
            double[] to = add(from, new double[]{(hash(s.seed + salt + 2, id) - 0.5) * 0.45 * k, (hash(s.seed + salt + 3, id) - 0.3) * 0.35 * k, (hash(s.seed + salt + 4, id) - 0.5) * 0.45 * k});
            p.phase = hash(s.seed + 151, i);
            p.ribbon(BOLT, from, to, w, argb(i % 3 == 0 ? WHITE : YELLOW, a), true);
        }
    }
}
