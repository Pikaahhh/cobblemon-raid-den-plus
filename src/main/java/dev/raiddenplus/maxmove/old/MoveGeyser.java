package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Geyser, timed from Sword's eg765_shock.bseq (frame numbers at 60 a second). A water orb fills at the user's mouth from 0
 * (sound at 4) with rings and bubbles drawn in from 11, the muzzle bursts at 78, the beam goes out at 105 and its head reaches the
 * target at 151. It hits at 202, booms at 242, water runs out over the field at 337, and then it rains.
 * <p>The water moves in its textures (MaxMoveFx.ANIMS): it runs along the beam to its head (BEAM), each column thrown up at the
 * target runs up on its own beat (WAVE), splashes break up round the target at the hit and the boom (SPLAT), bubbles wobble and
 * burst at the top of their rise (BUBBLE, POP) and the water over the field moves (POOL).
 * <p>The orb has a white swirl turning in it (SWIRL), and the bubbles drawn into it come from wide round the user, blue, cyan and
 * pale. The muzzle burst is a white star of light with its rings shot out along the beam, each further out and smaller. The beam is
 * a broad torrent, wide pale foam round a cyan core, and its head is a spiral of water with a white rim. At the hit great slabs of
 * dark slate rock are pushed up out of the water round the target, and at the boom they break into a spray of small rocks thrown out
 * with the white water.
 */
final class MoveGeyser extends MaxMoveFx.Move {
    static final double RINGS = 11 / 60.0, MUZZLE = 78 / 60.0, BEAM_AT = 105 / 60.0, HEAD = 151 / 60.0, HIT = 202 / 60.0, BOOM = 242 / 60.0, LAST = 337 / 60.0;
    private static final int CYAN = 0x5AD8FF, BLUE = 0x2C8CFF, PALE = 0xD8F6FF, WHITE = 0xFFFFFF, DEEP = 0x1E5AD0;
    private static final int[] WATER = {CYAN, PALE, BLUE, WHITE};

    MoveGeyser() {
        super("maxgeyser", "Max Geyser", 765, 7.1);
    }

    @Override
    public double launch() {
        return MUZZLE;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("the water orb at the mouth", 0), new Beat("rings, bubbles drawn in", RINGS), new Beat("the muzzle burst", MUZZLE),
                new Beat("the beam out", BEAM_AT), new Beat("its head at the target", HEAD), new Beat("hit: water and rock", HIT), new Beat("the boom", BOOM),
                new Beat("shock: water over the field", LAST), new Beat("rain", 6.2)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("geyser", 4 / 60.0, Cue.ALWAYS), new Cue("geyser_shock", LAST, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, MUZZLE, MaxMoveCam.USER, MaxMoveCam.pose(4, 1.45, 0.5, 0.6, 56), MaxMoveCam.pose(4, 1.2, 0.55, 0.62, 54)),
                MaxMoveCam.shot(MUZZLE, HEAD, MaxMoveCam.USER, MaxMoveCam.pose(78, 1.2, 0.5, 0.55, 60), MaxMoveCam.pose(88, 1.35, 0.5, 0.55, 62)),
                MaxMoveCam.shot(HEAD, HIT, MaxMoveCam.TARGET, MaxMoveCam.pose(32, 3.0, 0.9, 0.8, 58), MaxMoveCam.pose(26, 2.8, 0.8, 0.7, 58)),
                MaxMoveCam.shot(HIT, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(16, 2.8, 0.5, 1.0, 60), MaxMoveCam.pose(10, 3.4, 0.6, 1.4, 62)),
                MaxMoveCam.shot(LAST, 7.1, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 4.0, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.4, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        double[] mouth = s.atStart(0.12, 0.3);
        Body b0 = s.target();
        double[] aim = b0.at(0.45);
        // the orb filling at the mouth, rings turning round it, bubbles drawn into it
        double orb = window(t, 0, BEAM_AT + 0.4, 0.2, 0.3);
        if (orb > 0) {
            double r = ku * (0.08 + 0.1 * smooth(t / MUZZLE));
            p.sprite(BUBBLE, mouth, r, argb(CYAN, orb), false);
            p.sprite(DISC, mouth, r * 0.8, argb(BLUE, 0.6 * orb), true);
            // a white swirl of water turning inside the orb
            p.spin(SWIRL, mouth, r * 0.85, -t * 4, argb(PALE, 0.7 * orb * p.nearFade(mouth)), true);
            glow(p, mouth, r * 1.4, PALE, orb * 0.5);
            for (int i = 0; i < 2 && t >= RINGS; i++) {
                double ring = ((t - RINGS) * 1.4 + i * 0.5) % 1;
                p.spin(RING, mouth, p.fit(mouth, r * (1.2 + 1.8 * ring)), t, argb(PALE, 0.8 * (1 - ring) * orb * p.nearFade(mouth)), true);
            }
            // bubbles drawn in from wide round the user, blue and cyan with pale ones among them
            for (int i = 0; i < 30 && t < MUZZLE; i++) {
                double life = 0.7, born = (MUZZLE - life) * hash(s.seed + 101, i), u = (t - born) / life;
                if (u < 0 || u >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 102, i), el = (hash(s.seed + 103, i) - 0.5) * 2.4, far = ku * (0.3 + 0.45 * hash(s.seed + 104, i)) * (1 - smooth(u));
                double[] at = add(mouth, new double[]{Math.cos(az) * Math.cos(el) * far, Math.sin(el) * far, Math.sin(az) * Math.cos(el) * far});
                p.phase = hash(s.seed + 106, i);
                p.sprite(BUBBLE, at, ku * 0.025 * (1 + 1.4 * hash(s.seed + 105, i)), argb(i % 3 == 0 ? PALE : i % 3 == 1 ? CYAN : BLUE, 0.9), false);
            }
        }
        // the muzzle burst
        double burst = window(t, MUZZLE, MUZZLE + 0.45, 0.05, 0.35);
        if (burst > 0) {
            glow(p, mouth, ku * 0.45, PALE, burst);
            // a white star of light at the mouth
            p.sprite(FLASH, mouth, p.fit(mouth, ku * 0.4), argb(WHITE, burst * p.nearFade(mouth)), true);
            // its rings shot out along the beam: the first the biggest, round the orb, each further out smaller
            for (int i = 0; i < 3; i++) {
                double rr = ku * (0.3 - 0.07 * i);
                p.plane(RING, add(mouth, mul(s.fwd, ku * (0.1 + 0.3 * i) * (0.5 + (t - MUZZLE) * 3))), mul(s.side, rr), new double[]{0, rr, 0}, argb(CYAN, 0.8 * burst), true);
            }
        }
        // the beam: a twisting rope of water from the mouth to its head, rings turning along it, gone after the hit
        if (t >= BEAM_AT && t < HIT + 0.5) {
            double reach = smooth((t - BEAM_AT) / (HIT - BEAM_AT));
            double[] head = lerp(mouth, aim, reach);
            double fade = 1 - smooth((t - HIT) / 0.5);
            double w = ku * 0.16;
            // the torrent: a broad pale foam round the water
            p.phase = 0.6;
            p.ribbon(BEAM, mouth, head, w * 2.0, argb(PALE, 0.4 * fade), true);
            for (int k = 0; k < 3; k++) {
                double ph = t * 9 + k * 2.1;
                double[] off = add(mul(s.side, Math.cos(ph) * w * 0.35), new double[]{0, Math.sin(ph) * w * 0.35, 0});
                p.phase = k * 0.37;
                p.ribbon(BEAM, add(mouth, off), add(head, off), w * (k == 0 ? 1 : 0.6), argb(k == 0 ? CYAN : PALE, (k == 0 ? 0.65 : 0.35) * fade), true);
            }
            double len = len(sub(head, mouth));
            int rings = (int) Math.max(2, len / (w * 3));
            for (int i = 0; i < rings; i++) {
                double u = ((i + t * 3) % rings) / rings;
                double[] at = lerp(mouth, head, u);
                double rr = w * (1.3 + 0.4 * Math.sin(u * 20 + t * 6));
                p.plane(RING, at, mul(s.side, rr), new double[]{0, rr, 0}, argb(PALE, 0.55 * fade), true);
            }
            // its head: a spinning ball of water, a spiral turning in it, a white rim
            if (t < HIT) {
                double hr = w * 1.2 + s.kt(b0) * 0.25 * reach;
                p.spin(BUBBLE, head, hr, t * 5, argb(CYAN, 0.9), false);
                p.spin(SWIRL, head, hr * 1.1, -t * 6, argb(CYAN, 0.8), true);
                p.light(head, hr * 1.4, PALE, 0.6);
                p.plane(SHOCK, head, mul(s.side, hr * 1.4), new double[]{0, hr * 1.4, 0}, argb(PALE, 0.6), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] mid = b.at(0.45), feet = {b.x(), b.y() + 0.05, b.z()};
        if (t >= HIT) {
            double since = t - HIT;
            double flash = since < 0.06 ? since / 0.06 : 1 - (since - 0.06) / 0.3;
            if (flash > 0) p.lightOn(b, 0.45, kt * 1.1, PALE, flash);
            // water thrown up round it, splashes standing up, drops and rock flying
            double fade = 1 - smooth((since - 1.8) / 0.45);
            if (fade > 0) {
                for (int i = 0; i < 12; i++) {
                    double az = 2 * Math.PI * (i + 0.4 * hash(s.seed + 111, i)) / 12, d = kt * (0.4 + 0.5 * hash(s.seed + 112, i));
                    double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                    double grow = outCubic(since / 0.5) * (since > BOOM - HIT ? 1 + 0.4 * outCubic((since - (BOOM - HIT)) / 0.5) : 1);
                    p.phase = hash(s.seed + 114, i);
                    p.pillar(WAVE, base, kt * 0.5, kt * (0.9 + 0.8 * hash(s.seed + 113, i)) * grow, argb(i % 2 == 0 ? CYAN : BLUE, 0.7 * fade), true);
                }
                splashes(s, p, b, since, kt, 161);
                splashes(s, p, b, t - BOOM, kt * 1.2, 162);
                burst(s, p, mid, kt * 3.4, kt * 5, 30, since, 1.6, DROP, kt * 0.1, WATER, true, 121);
                burst(s, p, mid, kt * 4, kt * 5, 30, t - BOOM, 1.4, DROP, kt * 0.12, WATER, true, 122);
                // great slabs of rock pushed up out of the water at the hit, broken into a spray of small rocks at the boom
                rocks(s, p, b, since < BOOM - HIT ? since : -1, kt, 6, 0.2, 0.35, SLATE, 141);
                rocks(s, p, b, t - BOOM, kt, 22, 0.06, 1.1, SLATE, 145);
            }
            double boom = window(t, BOOM, BOOM + 0.5, 0.05, 0.4);
            if (boom > 0) {
                p.lightOn(b, 0.45, kt * 1.4, WHITE, boom);
                p.flat(SHOCK, feet, kt * (0.6 + 2.2 * outCubic((t - BOOM) / 0.5)), 0, argb(CYAN, 0.8 * boom), true);
            }
        }
        // the shock: water running out over the field in rings, bubbles going up from it, then the rain
        shock(s, p, t - LAST, CYAN, PALE, 3.8);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.6 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.9) / 0.5);
            if (gone > 0) {
                p.flat(POOL, feet, reach * 0.95, 0, argb(DEEP, 0.35 * quarter(gone)), true);
                for (int i = 0; i < 2; i++) p.flat(RING, feet, reach * (0.5 + 0.25 * i), u * (i + 1), argb(CYAN, 0.45 * quarter(gone)), true);
                rising(s, p, feet, reach, kt * 1.2, 24, 0.8, t, LAST, LAST + 1.2, BUBBLE, kt * 0.06, new int[]{PALE, CYAN}, 131);
            }
            rain(s, p, b, t, 6.0, 7.1, kt);
        }
    }

    /** Splashes breaking up round a target and on its body (SPLAT, played once over SPLASH_LIFE), since seconds after the hit, each a
     *  beat after the last. */
    static void splashes(Scene s, Painter p, Body b, double since, double kt, long salt) {
        if (since < 0 || since > SPLASH_LIFE + 0.3) return;
        for (int i = 0; i < 6; i++) {
            double u = (since - 0.05 * i) / SPLASH_LIFE;
            if (u < 0 || u >= 1) continue;
            double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + salt, i)) / 6, d = kt * (0.35 + 0.45 * hash(s.seed + salt + 1, i));
            double[] at = {b.x() + Math.cos(az) * d, b.y() + kt * (0.25 + 0.5 * hash(s.seed + salt + 2, i)), b.z() + Math.sin(az) * d};
            p.sprite(p.once(SPLAT, u), at, kt * (0.45 + 0.25 * hash(s.seed + salt + 3, i)), argb(i % 2 == 0 ? PALE : CYAN, 0.85), true);
        }
    }

    static final double SPLASH_LIFE = 0.7;

    /** The rock: dark slate, blue-grey through the water. */
    static final int SLATE = 0xFF5A6474;

    /** Rock thrown up out of the ground, as blocks, turning and falling: n of them, since seconds ago, size (times kt, half: up to
     *  twice that), thrown speed (times the usual), tint argb. */
    static void rocks(Scene s, Painter p, Body b, double since, double kt, int n, double size, double speed, int argb, long salt) {
        if (since < 0 || since > 1.7) return;
        for (int i = 0; i < n; i++) {
            double az = 2 * Math.PI * hash(s.seed + salt, i), v = kt * (2.2 + 1.6 * hash(s.seed + salt + 1, i)) * speed, up = kt * (3.5 + 2.5 * hash(s.seed + salt + 2, i)) * speed;
            double g = kt * 9 * speed * speed, y = up * since - 0.5 * g * since * since;
            if (y < -0.2 && since > 0.3) continue;
            double[] c = {b.x() + Math.cos(az) * v * since * 0.6, b.y() + Math.max(0, y) + kt * 0.1, b.z() + Math.sin(az) * v * since * 0.6};
            double h = kt * size * (1 + hash(s.seed + salt + 3, i));
            p.block(ROCK, c, h, h * 0.8, h, since * 4 + i, since * 3, argb);
        }
    }

    /** The rain the move brings: streaks falling round the field (from..to s). */
    static void rain(Scene s, Painter p, Body b, double t, double from, double to, double kt) {
        double a = window(t, from, to, 0.3, 0.4);
        if (a <= 0) return;
        for (int i = 0; i < 40; i++) {
            double az = 2 * Math.PI * hash(s.seed + 151, i), d = kt * 4 * Math.sqrt(hash(s.seed + 152, i));
            double fall = ((t * 2.2 + hash(s.seed + 153, i)) % 1);
            double[] top = {b.x() + Math.cos(az) * d, b.y() + kt * (4.5 - 4.5 * fall), b.z() + Math.sin(az) * d};
            p.ribbon(STREAK, top, add(top, new double[]{0, -kt * 0.5, 0}), kt * 0.03, argb(0xB8E4FF, 0.5 * a), true);
        }
    }
}
