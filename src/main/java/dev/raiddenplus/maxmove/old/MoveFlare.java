package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Flare, timed from Sword's eg757_shock.bseq (frame numbers at 60 a second). The kicking foot charges from 0 (sound at 8), the
 * fire is shot out at 49, a great fireball comes down over the target at 90 and hits at 158, leaving a column of fire. The shock
 * sound plays at 270 and fire runs out over the field at 289. Then shafts of sunlight come down round the field for the move's harsh
 * sunlight.
 * <p>A white star of light flashes at the foot just before the kick. The fire kicked out is a great yellow blast driven out towards
 * the target more than up, with a yellow and pale trail. The great fireball's rim is rings of fire turning round its edge and the
 * hit throws long rays of light out. The column is yellow, brightest at its foot and going orange at the top with orange-brown
 * patches, over a low wide splash of yellow fire, and the bits thrown out are dark.
 */
final class MoveFlare extends MaxMoveFx.Move {
    static final double SHOT = 49 / 60.0, DROP = 90 / 60.0, HIT = 158 / 60.0, SHOCK_AT = 270 / 60.0, LAST = 289 / 60.0;
    private static final int FIRE = 0xFF7A1E, GOLD = 0xFFC83A, PALE = 0xFFF0A0, DEEP = 0xD8361A, EMBER = 0xFF5A10;
    private static final int[] EMBERS = {0xFFB040, 0xFF7A1E, 0xFFE070};

    MoveFlare() {
        super("maxflare", "Max Flare", 757, 6.3);
    }

    @Override
    public double launch() {
        return SHOT;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("charge at the foot", 0), new Beat("fire shot out", SHOT), new Beat("the fireball over the target", DROP),
                new Beat("hit: the fire column", HIT), new Beat("shock", SHOCK_AT), new Beat("fire over the field", LAST), new Beat("sunlight", 5.2)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("flare", 8 / 60.0, Cue.ALWAYS), new Cue("flare_shock", SHOCK_AT, Cue.HIT)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, SHOT, MaxMoveCam.USER, MaxMoveCam.pose(-38, 0.95, 0.1, 0.42, 58), MaxMoveCam.pose(-28, 0.82, 0.14, 0.48, 56)),
                MaxMoveCam.shot(SHOT, DROP, MaxMoveCam.USER, MaxMoveCam.pose(-62, 1.15, 0.25, 0.6, 60), MaxMoveCam.pose(-74, 1.35, 0.3, 0.75, 62)),
                MaxMoveCam.shot(DROP, HIT, MaxMoveCam.TARGET, MaxMoveCam.pose(30, 4.4, 2.4, 2.3, 58), MaxMoveCam.pose(26, 4.0, 2.0, 0.9, 56)),
                MaxMoveCam.shot(HIT, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(8, 3.4, 0.45, 1.3, 58), MaxMoveCam.pose(4, 3.9, 0.55, 1.6, 60)),
                MaxMoveCam.shot(LAST, 6.3, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 4.3, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.7, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        // the charge: embers going up round it, its light swelling, out in front of its middle (Sword's comes off Cinderace's kicking
        // foot, but a Dynamax giant's foot is down at its feet)
        double[] foot = s.atStart(0.12);
        rising(s, p, add(foot, new double[]{0, -0.3 * ku, 0}), 0.3 * ku, 0.7 * ku, 26, 0.6, t, 0, SHOT + 0.1, SPARK, 0.035 * ku, EMBERS, 11);
        double charge = window(t, 0.15, SHOT + 0.15, 0.4, 0.12);
        if (charge > 0) glow(p, foot, ku * (0.06 + 0.1 * smooth((t - 0.15) / 0.6)), GOLD, charge * 0.85);
        // a white star of light at the foot just before the kick
        double star = window(t, SHOT - 0.3, SHOT + 0.1, 0.05, 0.1);
        if (star > 0) p.spin(FLASH, foot, p.fit(foot, ku * 0.3), t * 2, argb(PALE, star * p.nearFade(foot)), true);
        // the shot: a great yellow blast kicked out towards the target and up, yellow fire behind it (gone by the cut to the target,
        // where it would show in the shot)
        if (t >= SHOT && t < DROP) {
            for (int i = 7; i >= 0; i--) {
                double u = (t - SHOT - i * 0.045) / (DROP - SHOT);
                if (u < 0) continue;
                double[] at = curve(foot, s.atFront(0.9, 0.8, 0), s.atFront(1.8, 1.6, 0.1), Math.min(1, u));
                double r = ku * (0.22 + 0.25 * smooth(u)) * (1 - i * 0.09);
                if (i == 0) fireball(s, p, at, r, t, 1);
                else p.sprite(FIREPUFF, at, r * 0.9, argb(i < 3 ? PALE : GOLD, 0.85 - i * 0.08), i < 3);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] mid = b.at(0), top = {b.x(), b.y() + kt * 0.55, b.z()};
        // the great fireball coming down onto the target, turning, its rim of fire puffs, embers falling off it
        if (t >= DROP && t < HIT + 0.08) {
            double u = (t - DROP) / (HIT - DROP), fall = inCubic(u) * 0.75 + u * 0.25;
            double[] at = lerp(new double[]{b.x() - s.fwd[0] * kt * 0.6, b.y() + kt * 3.4, b.z() - s.fwd[2] * kt * 0.6}, top, fall);
            double r = kt * (0.45 + 0.5 * smooth(u));
            fireball(s, p, at, r, t, 1);
            rising(s, p, at, r * 0.8, -kt * 1.4, 18, 0.5, t, DROP, HIT, SPARK, 0.05 * kt, EMBERS, 21);
        }
        if (t < HIT) return;
        double since = t - HIT;
        // the light at the hit: blocky, the target's size, gone in a third of a second
        double flash = since < 0.08 ? since / 0.08 : 1 - (since - 0.08) / 0.32;
        if (flash > 0) {
            double[] lit = p.onFront(b, kt * 0.55 / b.h());
            double kept = p.kept(top, lit);
            p.light(lit, kt * (0.8 + 0.5 * smooth(since / 0.2)) * kept, PALE, flash);
            p.sprite(FLASH, lit, kt * 1.2 * kept, argb(0xFFFFFF, quarter(flash)), true);
        }
        // long rays of light thrown out from the hit
        double rays = window(t, HIT, HIT + 0.45, 0.02, 0.3);
        for (int i = 0; i < 10 && rays > 0; i++) {
            double az = 2 * Math.PI * (i + hash(s.seed + 91, i)) / 10, el = Math.toRadians(8 + 50 * hash(s.seed + 92, i));
            double len = kt * (2.0 + 1.5 * hash(s.seed + 93, i)), out = outCubic(since / 0.2);
            double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)}, from = b.at(0.3);
            p.ribbon(STREAK, add(from, mul(dir, kt * 0.3 + len * 0.4 * out)), add(from, mul(dir, kt * 0.3 + len * out)), kt * 0.06, argb(i % 3 == 0 ? 0xFFFFFF : PALE, 0.85 * rays), true);
        }
        // the column: fire blobs welling up from the ground, rolling, dark red at the foot to yellow at the top
        double fade = 1 - smooth((since - 1.7) / 0.5);
        if (fade > 0 && since < 2.25) {
            for (int i = 0; i < 26; i++) {
                double born = i * 0.035, age = since - born;
                if (age < 0) continue;
                double life = 0.9 + 0.3 * hash(s.seed + 31, i), a = (age % life) / life;
                double az = 2 * Math.PI * hash(s.seed + 32, i) + age * 0.8, rr = kt * 0.32 * hash(s.seed + 33, i);
                double h = kt * (0.1 + 2.9 * outCubic(a));
                double[] at = {b.x() + Math.cos(az) * rr, b.y() + h, b.z() + Math.sin(az) * rr};
                double size = kt * (0.42 + 0.3 * hash(s.seed + 34, i)) * (1 - 0.45 * a);
                // the column: yellow, brightest at its foot, going orange up top, orange-brown patches in it
                int col = i % 5 == 0 ? EMBER : a < 0.5 ? GOLD : a < 0.8 ? 0xFFA030 : FIRE;
                p.phase = hash(s.seed + 35, i);
                p.spin(FIREPUFF, at, size, Math.floor(age * 5) * 0.5, argb(col, 0.95 * fade), false);
                p.sprite(GLOW, at, size * 1.4, argb(GOLD, 0.22 * fade), true);
            }
            // a low wide splash of yellow fire round its foot, flickering in steps
            for (int i = 0; i < 10; i++) {
                double az = 2 * Math.PI * i / 10 + 0.3 * hash(s.seed + 41, i), rr = kt * (0.6 + 0.5 * hash(s.seed + 42, i));
                double flick = 0.75 + 0.25 * ((int) Math.floor(since * 12 + i) % 3) / 2.0;
                double[] base = {b.x() + Math.cos(az) * rr, b.y(), b.z() + Math.sin(az) * rr};
                p.phase = hash(s.seed + 44, i);
                p.pillar(FLAME, base, kt * 0.32, kt * (0.35 + 0.3 * hash(s.seed + 43, i)) * flick * smooth(since / 0.25), argb(i % 2 == 0 ? GOLD : PALE, 0.9 * fade), true);
            }
            // its ring over the ground and the pieces thrown out
            double ring = since / 0.7;
            if (ring < 1) p.flat(SHOCK, new double[]{b.x(), b.y() + 0.06, b.z()}, kt * (0.5 + 1.9 * outCubic(ring)), 0, argb(GOLD, 0.8 * (1 - ring)), true);
            burst(s, p, new double[]{b.x(), b.y() + kt * 0.3, b.z()}, kt * 3.2, kt * 4, 22, since, 1.1, SHARD, kt * 0.09, new int[]{0x3A1E10, 0x6A2E12, DEEP}, false, 51);
            rising(s, p, mid, kt * 0.9, kt * 3.4, 30, 0.8, t, HIT, HIT + 1.6, SPARK, 0.05 * kt, EMBERS, 61);
        }
        // the shock, and the fire running out over the field after it, patches of blobs left burning a moment
        shock(s, p, t - LAST, FIRE, GOLD, 3.4);
        if (s.hit && t >= LAST) {
            double u = t - LAST, reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0))), gone = 1 - smooth((u - 0.9) / 0.6);
            for (int i = 0; i < 22 && gone > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 71, i), d = reach * (0.25 + 0.75 * hash(s.seed + 72, i));
                double[] at = {b.x() + Math.cos(az) * d, b.y() + 0.04 + 0.01 * i, b.z() + Math.sin(az) * d};
                double size = kt * (0.35 + 0.3 * hash(s.seed + 73, i)) * smooth(u / 0.3);
                p.phase = hash(s.seed + 74, i);
                p.flat(BLOBS, at, size, az, argb(i % 3 == 0 ? GOLD : FIRE, 0.85 * quarter(gone)), true);
            }
            // the sun: shafts of warm light coming down round the field
            double sun = window(t, 5.1, 6.3, 0.4, 0.5);
            for (int i = 0; i < 6 && sun > 0; i++) {
                double az = 2 * Math.PI * (i + 0.5 * hash(s.seed + 81, i)) / 6, d = kt * (1.6 + 1.8 * hash(s.seed + 82, i));
                double[] base = {b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d};
                p.pillar(RAYS, base, kt * 0.45, kt * 7, argb(0xFFE6A0, 0.3 * sun), true);
            }
        }
    }

    /** The fireball: its blob-patterned body (blended), a bright core and a stepped glow (added), rings of fire turning round its
     *  edge. */
    static void fireball(Scene s, Painter p, double[] at, double r, double t, double a) {
        p.sprite(GLOW, at, r * 1.45, argb(GOLD, 0.4 * a), true);
        p.spin(FIREBALL, at, r, Math.floor(t * 8) * Math.PI / 8, argb(0xFFFFFF, a), false);
        p.sprite(GLOW, at, r * 0.7, argb(PALE, 0.6 * a), true);
        p.spin(RING, at, r * 1.04, t * 2.4, argb(FIRE, 0.9 * a), true);
        p.spin(RING, at, r * 1.16, -t * 1.8, argb(DEEP, 0.6 * a), true);
    }
}
