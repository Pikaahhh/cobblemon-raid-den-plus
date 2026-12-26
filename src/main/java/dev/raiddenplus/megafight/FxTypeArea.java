package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx.Painter;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;
import static dev.raiddenplus.megafight.HandFx.*;

/** An area move without a class of its own, drawn as its type's area. */
final class FxTypeArea extends HandFx.Effect {
    static final double SHOW = 0.9;
    static final double STAGGER = 0.6;
    static final double PIECE_LIFE = 0.55;
    static final double SHOCK_TIME = 0.35;
    static final int PIECES = 14;

    @Override
    void draw(HandFx.Use u, double t, Painter p) {
        HandFx.ready(u, t, p);
        for (HandFx.Shot s : u.shots) {
            double age = t - s.at;
            double show = Math.max(SHOW, s.life);
            if (age < 0 || age > show + 0.4) continue;
            area(u, s, age, show, p);
        }
    }

    static void area(HandFx.Use u, HandFx.Shot s, double age, double show, Painter p) {
        int type = Math.floorMod(u.type, 18);
        int c = main(type);
        int l = light(type);
        int d = dark(type);
        double r = Math.max(0.6, s.reach(age));
        double fade = quarter(1 - clamp01((age - show) / 0.4));
        double[] g = s.ground(age);
        if (age < SHOCK_TIME) {
            double k = age / SHOCK_TIME;
            p.flat(SHOCK, g, r * outCubic(k), 0, argb(l, 0.85 * quarter(1 - k)), true);
        }
        edge(p, g, r, c, d, 0.9 * fade, age * 0.6);
        for (int i = 0; i < PIECES; i++) {
            double born = STAGGER * hash(u.seed + s.id * 31L + 101, i);
            double pa = (age - born) / PIECE_LIFE;
            if (pa < 0 || pa >= 1) continue;
            double az = 2 * Math.PI * hash(u.seed + s.id * 31L + 102, i);
            double rr = r * Math.sqrt(0.08 + 0.92 * hash(u.seed + s.id * 31L + 103, i));
            double[] at = {g[0] + Math.cos(az) * rr, g[1], g[2] + Math.sin(az) * rr};
            piece(p, type, at, pa, r, az, c, l, d, u.seed + i);
        }
    }

    static void piece(Painter p, int type, double[] at, double pa, double r, double az, int c, int l, int d, long seed) {
        double up = Math.sin(Math.PI * pa);
        double step = quarter(1 - pa);
        double size = Math.max(0.35, r * 0.16);
        switch (type) {
            case T_FIRE -> {
                p.pillar(FLAME, at, size * 0.8, size * 3 * up, argb(c, 0.95 * step), true);
                p.sprite(SPARK, new double[]{at[0], at[1] + size * 4 * pa, at[2]}, size * 0.3, argb(l, step), true);
            }
            case T_WATER -> {
                p.pillar(SPLASH, at, size, size * 2.6 * up, argb(c, 0.9 * step), false);
                p.sprite(DROP, new double[]{at[0], at[1] + size * 2.5 * up, at[2]}, size * 0.4, argb(l, step), false);
            }
            case T_ELECTRIC -> {
                if (pa < 0.5 && ((int) (pa * 12)) % 2 == 0) {
                    double[] sky = {at[0] + (hash(seed, 1) - 0.5) * size * 2, at[1] + size * 7, at[2] + (hash(seed, 2) - 0.5) * size * 2};
                    p.ribbon(BOLT, sky, at, size * 0.45, argb(l, 1), true);
                    p.flat(SHOCK, at, size * 1.2, 0, argb(c, 0.9), true);
                }
            }
            case T_GRASS -> {
                double a2 = az + pa * 4;
                double[] q = {at[0] + Math.cos(a2) * size, at[1] + size * 3 * pa, at[2] + Math.sin(a2) * size};
                p.spin(LEAF, q, size * 0.6, pa * 8, argb(pa < 0.5 ? c : l, step), false);
            }
            case T_ICE ->
                p.pillar(ICE, at, size * 0.7, size * 2.4 * Math.min(1, pa * 4) * (pa > 0.7 ? (1 - pa) / 0.3 : 1), argb(l, 0.95), false);
            case T_GROUND -> {
                p.flat(CRACK, at, size * 2, az, argb(d, 0.9 * step), false);
                double h = size * 0.9 * up;
                p.block(ROCK, new double[]{at[0], at[1] + h - size * 0.4, at[2]}, size * 0.5, size * 0.5, size * 0.5, az, 0.3, argb(c, 1));
                if (pa > 0.3) {
                    p.spin(PUFF, new double[]{at[0], at[1] + size, at[2]}, size, az, argb(l, 0.8 * step), false);
                }
            }
            case T_ROCK -> {
                double fall = Math.max(0, 1 - pa * 2.2);
                double y = at[1] + size * 6 * fall * fall + size * 0.5;
                p.block(ROCK, new double[]{at[0], y, at[2]}, size * 0.6, size * 0.6, size * 0.6, az + pa * 3, pa * 2,
                        argb(c, step < 0.5 ? 0.6 : 1));
                if (fall <= 0) {
                    p.spin(PUFF, new double[]{at[0], at[1] + size * 0.6, at[2]}, size * 1.1, az, argb(l, 0.8 * step), false);
                }
            }
            case T_POISON -> {
                p.flat(SLUDGE, at, size * 1.2, az, argb(d, 0.9 * step), false);
                p.sprite(BUBBLE, new double[]{at[0], at[1] + size * 2 * pa, at[2]}, size * 0.4, argb(c, 0.95), true);
            }
            case T_PSYCHIC ->
                p.flat(PSY, new double[]{at[0], at[1] + 0.02, at[2]}, size * (0.6 + 1.4 * pa), pa * 3, argb(c, 0.9 * step), true);
            case T_GHOST ->
                p.sprite(WISP, new double[]{at[0], at[1] + size * 3 * pa, at[2]}, size * 0.8, argb(pa < 0.5 ? c : l, 0.9 * step), true);
            case T_DARK, T_DRAGON -> {
                p.flat(VORTEX, at, size * 1.6, pa * 6, argb(d, 0.9 * step), false);
                p.pillar(STREAK, at, size * 0.25, size * 3 * up, argb(c, 0.9 * step), true);
            }
            case T_FAIRY -> {
                double[] q = {at[0], at[1] + size * 3 * pa, at[2]};
                if (((int) (pa * 8)) % 3 == 0) {
                    star(p, q, size * 0.5, pa * 5, l, step);
                } else {
                    p.sprite(TWINKLE, q, size * 0.45, argb(c, step), true);
                }
            }
            case T_STEEL ->
                p.pillar(SPIKE, at, size * 0.5, size * 2.6 * Math.min(1, pa * 5) * (pa > 0.7 ? (1 - pa) / 0.3 : 1), argb(l, 1), false);
            case T_FIGHTING -> {
                p.flat(SHOCK, at, size * (0.5 + 2 * pa), 0, argb(c, 0.9 * step), true);
                if (pa < 0.3) {
                    p.sprite(FLASH, new double[]{at[0], at[1] + size, at[2]}, size * 1.2, argb(l, step), true);
                }
            }
            case T_BUG -> {
                for (int k = 0; k < 3; k++) {
                    double a2 = az + pa * 10 + k * 2.1;
                    p.sprite(SPARK, new double[]{at[0] + Math.cos(a2) * size, at[1] + size * (1 + Math.sin(pa * 9 + k)),
                            at[2] + Math.sin(a2) * size}, size * 0.3, argb(k == 0 ? l : c, step), true);
                }
            }
            case T_FLYING -> {
                double a2 = az + pa * 5;
                double[] q = {at[0] + Math.cos(a2) * size * 1.5, at[1] + size * (0.5 + 1.5 * pa), at[2] + Math.sin(a2) * size * 1.5};
                p.spin(WIND, q, size * 0.9, a2, argb(0xFFFFFF, 0.9 * step), false);
            }
            default -> p.spin(PUFF, new double[]{at[0], at[1] + size * (0.5 + pa), at[2]}, size * (0.8 + pa), az,
                    argb(pa < 0.5 ? c : d, 0.85 * step), false);
        }
    }
}
