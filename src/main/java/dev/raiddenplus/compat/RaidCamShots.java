package dev.raiddenplus.compat;

import dev.raiddenplus.compat.RaidCamFrame.Body;
import dev.raiddenplus.compat.RaidCamFrame.Style;
import dev.raiddenplus.compat.RaidCamFrame.V;

import java.util.ArrayList;
import java.util.List;

/**
 * The Max raid action shots filmed by RaidCamClient. Each method returns its candidate places in the order they are tried,
 * and RaidCamFrame.expand fits them. It has no Minecraft types, so it can be run outside the game.
 */
public final class RaidCamShots {
    /** The lenses, in vertical degrees. */
    public static final double LENS_CALL = 42, LENS_ATTACK = 48, LENS_WIND = 55, LENS_HIT = 45, LENS_SHRINK = 52;
    /** How far each shot pushes in, as a share of the distance to its subject. */
    public static final double PUSH = 0.08;

    private RaidCamShots() {
    }

    private static String side(int side) {
        return side > 0 ? "right" : "left";
    }

    /** The attack: low over the Pokémon's shoulder with its target ahead. facing is used when there is no target. */
    public static List<Style> attack(Body user, Body target, V facing, int first) {
        List<Style> out = new ArrayList<>();
        V up = user.feet();
        double uh = user.h(), uw = user.w();
        V f = target == null ? facing.flat() : target.feet().sub(up).flat();
        V r = new V(-f.z(), 0, f.x());
        double rise = uh > 5 ? uh * 0.4 : Math.min(4, Math.max(0.8, uh * 0.55 + 0.5));
        V uMid = user.at(0.55);
        V tMid = target == null ? up.add(f.scale(10)).add(0, uh * 0.5, 0) : target.at(0.45);
        List<Body> of = target == null ? List.of(user) : List.of(user, target);
        for (double k : new double[] {1.0, 0.8, 0.62, 0.48, 1.3}) {
            for (int side : new int[] {first, -first}) {
                double back = Math.max(1.6 + uw * 0.5, (uh * 1.5 + uw * 0.5 + 2.6) * k), off = (uw * 0.5 + 1.2 + uh * 0.35) * k;
                V cam = up.sub(f.scale(back)).add(r.scale(side * off)).add(0, rise, 0);
                V look = between(cam, uMid, tMid, 0.42);
                out.add(new Style(cam, look, uMid, PUSH, LENS_ATTACK, of, up, "behind the Pokémon, " + side(side) + " shoulder x" + k));
            }
        }
        return out;
    }

    /** A Dynamax ending: the whole giant from its boss's side, low and looking up. */
    public static List<Style> shrinking(Body mon, V toBoss, int first) {
        List<Style> out = new ArrayList<>();
        V mp = mon.feet();
        V f = toBoss.flat(), r = new V(-f.z(), 0, f.x());
        double h = mon.h(), w = mon.w();
        V look = mp.add(0, h * 0.42, 0);
        for (double k : new double[] {1.0, 0.85, 1.2, 0.7}) {
            for (int side : new int[] {first, -first}) {
                double d = (h * 0.95 + w * 0.5 + 3) * k;
                V cam = mp.add(f.scale(d)).add(r.scale(side * d * 0.45)).add(0, 1.4 + h * 0.08, 0);
                out.add(new Style(cam, look, look, PUSH * 2, LENS_SHRINK, List.of(mon), mp, "the giant whole, " + side(side) + " x" + k));
            }
        }
        return out;
    }

    /** The call: the trainer and Pokémon from the side, a little ahead so their faces show. */
    public static List<Style> call(Body trainer, Body user, int first) {
        List<Style> out = new ArrayList<>();
        V a = user.feet().sub(trainer.feet()).flat();
        double apart = Math.hypot(user.x() - trainer.x(), user.z() - trainer.z());
        V p = new V(-a.z(), 0, a.x()), middle = trainer.feet().lerp(user.feet(), 0.5);
        double uh = user.h();
        V look = middle.add(0, Math.max(1.0, uh * 0.45), 0);
        for (double k : new double[] {1.0, 0.8, 1.25, 0.65}) {
            for (int side : new int[] {first, -first}) {
                double d = Math.max(4, apart * 0.75 + uh * 0.8 + 1.5) * k;
                V cam = middle.add(p.scale(side * d)).add(a.scale(d * 0.45)).add(0, 1.5, 0);
                out.add(new Style(cam, look, look, PUSH * 0.75, LENS_CALL, List.of(trainer, user), middle, "the trainer and the Pokémon, " + side(side) + " x" + k));
            }
        }
        return out;
    }

    /** The boss winding up: low, between it and its targets, looking up. */
    public static List<Style> windUp(Body boss, V targetsAt, int first) {
        List<Style> out = new ArrayList<>();
        V bp = boss.feet(), tc = targetsAt;
        V f = bp.sub(tc).flat(), r = new V(-f.z(), 0, f.x());
        double gap = Math.hypot(bp.x() - tc.x(), bp.z() - tc.z()), bh = boss.h(), bw = boss.w();
        V look = boss.at(0.6);
        for (double k : new double[] {0.7, 0.85, 1.0, 0.55}) {
            for (int side : new int[] {first, -first}) {
                double d = Math.max(bw * 0.5 + 3, gap * k);
                V cam = bp.sub(f.scale(d)).add(r.scale(side * (bw * 0.3 + 2 + gap * 0.15))).add(0, 1.2, 0);
                out.add(new Style(cam, look, look, PUSH * 0.5, LENS_WIND, List.of(boss), bp, "low up at the boss, " + side(side) + " x" + k));
            }
        }
        return out;
    }

    /** The hit: on the targets from the boss's side, so they face the camera. */
    public static List<Style> hit(Body boss, List<Body> targets, int first) {
        List<Style> out = new ArrayList<>();
        if (targets.isEmpty()) return out;
        V tc = centre(targets);
        V f = boss.feet().sub(tc).flat(), r = new V(-f.z(), 0, f.x());
        double th = 0, spread = 0;
        for (Body e : targets) {
            th = Math.max(th, e.h());
            spread = Math.max(spread, Math.hypot(e.x() - tc.x(), e.z() - tc.z()) + e.w() * 0.5);
        }
        V look = tc.add(0, th * 0.5, 0);
        double eyeUp = th * 0.55 + 0.7;
        if (eyeUp > 5) eyeUp = 5 + (eyeUp - 5) * 0.55;
        for (double k : new double[] {1.0, 0.8, 1.25, 0.62}) {
            for (int side : new int[] {first, -first}) {
                double d = (th * 1.3 + spread + 2.5) * k;
                V cam = tc.add(f.scale(d)).add(r.scale(side * d * 0.7)).add(0, eyeUp, 0);
                out.add(new Style(cam, look, look, PUSH, LENS_HIT, targets, tc, "on the Pokémon hit, " + side(side) + " x" + k));
            }
        }
        return out;
    }

    /** A point to look at between a and b. w is the weight of a. */
    static V between(V eye, V a, V b, double w) {
        V d = a.sub(eye).normalize().scale(w).add(b.sub(eye).normalize().scale(1 - w));
        return eye.add((d.lengthSqr() < 1e-6 ? b.sub(eye) : d).normalize().scale(10));
    }

    /** The middle of their feet. */
    public static V centre(List<Body> es) {
        if (es.isEmpty()) return V.ZERO;
        V sum = V.ZERO;
        for (Body e : es) sum = sum.add(e.feet());
        return sum.scale(1.0 / es.size());
    }
}
