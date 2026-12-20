package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveCam;
import dev.raiddenplus.maxmove.MaxMoveFx;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.glow;
import static dev.raiddenplus.maxmove.old.OldMaxMoves.shock;

/**
 * Max Overgrowth, timed from Sword's eg773_shock.bseq (frame numbers at 60 a second). Green power gathers at the user from 5 (sound
 * at 8, covering the whole move), seeds are shot out from 40 to 120, land round the target from 106 and split open from 137. Grass
 * and four great mushrooms grow up from 142, the blasts go off from 205 to 217, leafy smoke follows at 237 and green whirls out over
 * the field at 312 (Grassy Terrain).
 * <p>The mushrooms are blocky like Minecraft's huge mushrooms: a green stem, a wide spotted emerald cap (the CAP cell) and a smaller
 * block on top, each turned its own way.
 * <p>The charge's green needles are long streaks, and cyan and white sparks spray off the user's front as each seed goes. Each seed
 * lands in a splash of cream-yellow earth, sits in a ring of brown clods, then splits open with a green-white light shooting up out
 * of it. The blast's rings are white, lime and yellow, the leafy smoke is dusty rose and sage with white glints in it, and the
 * shock's whirl is green and lime.
 */
final class MoveOvergrowth extends MaxMoveFx.Move {
    static final double CHARGE = 5 / 60.0, SEEDS = 40 / 60.0, GROW = 160 / 60.0, BLAST = 205 / 60.0, SMOKE = 237 / 60.0, LAST = 312 / 60.0;
    private static final int GREEN = 0x58E048, LIME = 0xC8FF50, DEEP = 0x1E8A2E, YELLOW = 0xFFF27A, WHITE = 0xFFFFFF, CYAN = 0x6AF0D8,
            CREAM = 0xFFF0B0, CLOD = 0xFF8A6A44, ROSE = 0xB86A70, SAGE = 0x7A9A64;
    private static final double[] SHOTS = {40, 50, 56, 60, 65, 89, 98, 110, 120};

    MoveOvergrowth() {
        super("maxovergrowth", "Max Overgrowth", 773, 6.6);
    }

    @Override
    public double launch() {
        return SEEDS;
    }

    @Override
    public Beat[] beats() {
        return new Beat[]{new Beat("green power gathers", CHARGE), new Beat("seeds shot out", SEEDS), new Beat("the mushrooms grow", GROW), new Beat("hit: the blast", BLAST),
                new Beat("leafy smoke", SMOKE), new Beat("shock: green over the field", LAST)};
    }

    @Override
    public Cue[] sounds() {
        return new Cue[]{new Cue("overgrowth_shock", 8 / 60.0, Cue.HIT), new Cue("overgrowth", 6 / 60.0, Cue.MISS)};
    }

    @Override
    public MaxMoveCam.Shot[] shots() {
        return new MaxMoveCam.Shot[]{
                MaxMoveCam.shot(0, 1.4, MaxMoveCam.USER, MaxMoveCam.pose(-10, 1.45, 0.25, 0.5, 58), MaxMoveCam.pose(-6, 1.3, 0.28, 0.55, 58)),
                MaxMoveCam.shot(1.4, GROW, MaxMoveCam.TARGET, MaxMoveCam.pose(25, 3.4, 1.6, 0.2, 62), MaxMoveCam.pose(22, 3.1, 1.4, 0.2, 62)),
                MaxMoveCam.shot(GROW, BLAST, MaxMoveCam.TARGET, MaxMoveCam.pose(18, 2.7, 0.15, 1.1, 64), MaxMoveCam.pose(14, 2.9, 0.15, 1.3, 64)),
                MaxMoveCam.shot(BLAST, LAST, MaxMoveCam.TARGET, MaxMoveCam.pose(12, 3.3, 0.5, 1.2, 62), MaxMoveCam.pose(8, 3.7, 0.55, 1.4, 62)),
                MaxMoveCam.shot(LAST, 6.6, MaxMoveCam.TARGET, MaxMoveCam.pose(-95, 2.4, 3.9, 0, 64), MaxMoveCam.pose(-100, 2.8, 4.3, 0, 64))};
    }

    @Override
    public void draw(Scene s, double t, Painter p) {
        double ku = s.ku();
        Body u = s.user;
        double[] front = s.atStart(0.15);
        // green power gathering at its front: leaves and streaks drawn in, a light
        double charge = window(t, CHARGE, 2.1, 0.2, 0.3);
        if (charge > 0) {
            glow(p, front, ku * 0.18, GREEN, 0.6 * charge);
            for (int i = 0; i < 14; i++) {
                double life = 0.6, born = 1.6 * hash(s.seed + 801, i), a = (t - born) / life;
                if (a < 0 || a >= 1) continue;
                double az = 2 * Math.PI * hash(s.seed + 802, i), el = (hash(s.seed + 803, i) - 0.5) * 2;
                double[] dir = {Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el)};
                double[] at = add(front, mul(dir, ku * 0.7 * (1 - a)));
                p.spin(LEAF, at, ku * 0.05, az + a * 6, argb(i % 2 == 0 ? GREEN : LIME, charge), false);
                p.ribbon(STREAK, at, add(at, mul(dir, ku * 0.35)), ku * 0.015, argb(i % 2 == 0 ? LIME : GREEN, 0.7 * charge), true);
            }
        }
        Body b0 = s.target();
        double kt0 = s.kt(b0);
        // the seeds: green balls arcing out to spots round the target, earth thrown up where each lands, each splitting open
        for (int i = 0; i < SHOTS.length; i++) {
            double shot = SHOTS[i] / 60.0, land = shot + 1.1;
            double az = 2 * Math.PI * (i + 0.3 * hash(s.seed + 811, i)) / SHOTS.length, d = kt0 * (0.9 + 0.9 * hash(s.seed + 812, i));
            double[] spot = {b0.x() + Math.cos(az) * d, b0.y(), b0.z() + Math.sin(az) * d};
            // cyan and white sparks spraying off its front as the seed goes
            burst(s, p, front, ku * 1.1, 0, 6, t - shot, 0.3, SPARK, ku * 0.03, new int[]{CYAN, WHITE}, true, 815 + i);
            if (t >= shot && t < land) {
                double k = (t - shot) / 1.1;
                double[] apex = add(lerp(front, spot, 0.5), new double[]{0, Math.max(ku, kt0) * 1.6, 0});
                double[] at = curve(front, apex, spot, k);
                double r = lerp(ku * 0.07, kt0 * 0.16, k);
                p.sprite(DISC, at, r, argb(DEEP, 1), false);
                p.sprite(DISC, at, r * 0.7, argb(GREEN, 1), false);
                p.sprite(GLOW, at, r * 1.6, argb(LIME, 0.35), true);
            }
            double since = t - land;
            if (since >= 0 && since < 1.0) {
                burst(s, p, new double[]{spot[0], spot[1] + kt0 * 0.1, spot[2]}, kt0 * 2.2, kt0 * 5, 10, since, 0.9, PUFF, kt0 * 0.18, new int[]{CREAM, 0xF0D890}, false, 821 + i);
                if (since < 0.3) p.spin(FLASH, new double[]{spot[0], spot[1] + kt0 * 0.2, spot[2]}, kt0 * 0.4 * (1 - since / 0.3), since * 5, argb(CREAM, 0.9), true);
            }
            // the seed sitting in a ring of clods where it landed, sinking away with the blast; it splits open with a green-white light
            // shooting up out of it
            double stay = 1 - smooth((t - BLAST) / 0.4);
            if (since >= 0 && stay > 0) {
                for (int k = 0; k < 3; k++) {
                    double ca = 2 * Math.PI * (k + 0.5 * hash(s.seed + 813, i * 3L + k)) / 3, bh = kt0 * (0.07 + 0.04 * hash(s.seed + 814, i * 3L + k));
                    double[] c = {spot[0] + Math.cos(ca) * kt0 * 0.22, spot[1] + bh * (2 * stay - 1), spot[2] + Math.sin(ca) * kt0 * 0.22};
                    p.block(ROCK, c, bh, bh, bh, ca + i, 0.3, CLOD);
                }
                if (since < 0.4) p.sprite(DISC, new double[]{spot[0], spot[1] + kt0 * 0.1, spot[2]}, kt0 * 0.13, argb(DEEP, 1), false);
            }
            double open = since - 0.4;
            if (open >= 0 && open < 0.5) {
                double a = quarter(1 - open / 0.5), up = outCubic(open / 0.15);
                p.pillar(STREAK, spot, kt0 * 0.35, kt0 * 2.2 * up, argb(GREEN, 0.6 * a), true);
                p.pillar(STREAK, spot, kt0 * 0.16, kt0 * 2.6 * up, argb(WHITE, 0.8 * a), true);
            }
        }
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) target(s, p, b, t);
    }

    private void target(Scene s, Painter p, Body b, double t) {
        double kt = s.kt(b);
        double[] mid = b.at(0.45), feet = {b.x(), b.y() + 0.05, b.z()};
        double gone = 1 - smooth((t - LAST + 0.2) / 0.4);
        // grass sprouting and four great mushrooms growing up round it
        if (t >= GROW - 0.3 && gone > 0) {
            double g = outCubic((t - GROW + 0.3) / 0.6);
            for (int i = 0; i < 16; i++) {
                double az = 2 * Math.PI * hash(s.seed + 831, i), d = kt * (0.5 + 1.6 * hash(s.seed + 832, i));
                p.pillar(GRASS, new double[]{b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d}, kt * 0.3, kt * 0.45 * g, argb(i % 2 == 0 ? GREEN : LIME, gone), false);
            }
            // beside it and behind it, none between it and the shots from the user's half (those turn out to 45 degrees and more)
            for (int i = 0; i < 4; i++) {
                double az = Math.toRadians((i % 2 == 0 ? 1 : -1) * (i < 2 ? 100 : 152)), d = kt * (1.3 + 0.4 * hash(s.seed + 833, i));
                double h = kt * (1.4 + 0.8 * hash(s.seed + 834, i)) * outCubic((t - GROW - 0.08 * i) / 0.5);
                if (h <= 0) continue;
                double ca = Math.cos(az) * d, sa = Math.sin(az) * d;
                double[] base = {b.x() - s.fwd[0] * ca + s.side[0] * sa, b.y(), b.z() - s.fwd[2] * ca + s.side[2] * sa};
                mushroom(p, base, h, az * 1.7 + i, gone);
            }
        }
        // the blast: a great light, white, blue and red bursts, leaves flying, the leafy smoke after
        if (t >= BLAST) {
            double since = t - BLAST;
            double flash = since < 0.08 ? since / 0.08 : 1 - (since - 0.08) / 0.45;
            if (flash > 0) {
                p.lightOn(b, 0.45, kt * 1.4, YELLOW, flash);
                double[] lit = p.onFront(b, 0.45);
                p.sprite(FLASH, lit, kt * 1.3 * p.kept(b.at(0.45), lit), argb(WHITE, quarter(flash)), true);
            }
            double[] cols = {WHITE, LIME, YELLOW};
            for (int k = 0; k < 3; k++) {
                double sk = t - (217 / 60.0), ring = sk / 0.6;
                if (ring >= 0 && ring < 1) p.flat(SHOCK, feet, kt * (0.6 + (1.4 + 0.5 * k) * outCubic(ring)), k, argb((int) cols[k], 0.7 * (1 - ring)), true);
            }
            burst(s, p, mid, kt * 3.6, kt * 2, 34, since, 1.8, LEAF, kt * 0.1, new int[]{GREEN, LIME, DEEP}, false, 841);
            if (t >= SMOKE) {
                burst(s, p, b.at(0.3), kt * 2.2, -kt * 0.4, 18, t - SMOKE, 1.6, PUFF, kt * 0.45, new int[]{ROSE, SAGE, 0xA87A70}, false, 842);
                burst(s, p, b.at(0.35), kt * 2.6, 0, 12, t - SMOKE, 1.4, SPARK, kt * 0.05, new int[]{WHITE}, true, 843);
            }
        }
        // the shock: green whirling out over the field, leaves, grass coming up (the Grassy Terrain)
        shock(s, p, t - LAST, GREEN, LIME, 3.6);
        if (s.hit && t >= LAST) {
            double u = t - LAST, fade = 1 - smooth((u - 0.8) / 0.5), reach = kt * (0.6 + 3.4 * outCubic(Math.min(1, u / 1.0)));
            for (int i = 0; i < 3 && fade > 0; i++)
                p.flat(SWIRL, feet, kt * (1.0 + 0.8 * i) * outCubic(u / (0.5 + 0.2 * i)), -u * (3 - i), argb(i == 1 ? LIME : GREEN, 0.45 * quarter(fade)), true);
            for (int i = 0; i < 26 && fade > 0; i++) {
                double az = 2 * Math.PI * hash(s.seed + 851, i), d = reach * (0.3 + 0.7 * hash(s.seed + 852, i));
                p.pillar(GRASS, new double[]{b.x() + Math.cos(az) * d, b.y(), b.z() + Math.sin(az) * d}, kt * 0.25, kt * 0.35 * smooth(u / 0.4), argb(i % 2 == 0 ? GREEN : LIME, quarter(fade)), false);
            }
            rising(s, p, feet, reach, kt * 1.4, 20, 1.0, t, LAST, LAST + 1.0, LEAF, kt * 0.06, new int[]{GREEN, LIME}, 853);
        }
    }

    /** A blocky great mushroom h tall at base, turned yaw: a green stem, a wide flat spotted emerald cap, a smaller block on its top. */
    private static void mushroom(Painter p, double[] base, double h, double yaw, double a) {
        int stem = argb(0x3EA04A, a), cap = argb(0xB8E0BC, a);
        p.block(SOLID, new double[]{base[0], base[1] + h * 0.36, base[2]}, h * 0.13, h * 0.36, h * 0.13, yaw, 0, stem);
        p.block(CAP, new double[]{base[0], base[1] + h * 0.8, base[2]}, h * 0.46, h * 0.1, h * 0.46, yaw, 0, cap);
        p.block(CAP, new double[]{base[0], base[1] + h * 0.95, base[2]}, h * 0.3, h * 0.06, h * 0.3, yaw, 0, cap);
    }
}
