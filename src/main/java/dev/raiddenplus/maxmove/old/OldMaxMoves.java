package dev.raiddenplus.maxmove.old;

import dev.raiddenplus.maxmove.MaxMoveFx;

import java.util.LinkedHashMap;
import java.util.Map;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

/**
 * The old Max Move animations, for players who turn on Use Old Max Move Animations (config.RaidsConfig), and the glow and final
 * shock they share. They use textures/max_move/atlas_old.png, which holds only the cells. The scene, the painter's other shapes and
 * the camera rules are the current moves' own.
 */
public final class OldMaxMoves {
    /** Their atlas. */
    public static final String ATLAS = "textures/max_move/atlas_old.png";
    private static final Map<String, MaxMoveFx.Move> MOVES = new LinkedHashMap<>();

    static {
        for (MaxMoveFx.Move m : new MaxMoveFx.Move[]{new MoveFlare(), new MoveStrike(), new MoveGuard(), new MoveGeyser(), new MoveLightning(), new MoveKnuckle(),
                new MoveHailstorm(), new MoveOoze(), new MoveAirstream(), new MoveFlutterby(), new MoveOvergrowth(), new MoveQuake(), new MoveRockfall(),
                new MoveSteelspike(), new MovePhantasm(), new MoveStarfall(), new MoveWyrmwind(), new MoveMindstorm(), new MoveDarkness()}) MOVES.put(m.id, m);
    }

    private OldMaxMoves() {
    }

    /** The old move for a Showdown id ("maxflare"), or null. */
    public static MaxMoveFx.Move of(String id) {
        return id == null ? null : MOVES.get(id);
    }

    /** Passes a painter's quads on with their UVs moved from the current atlas to the old one. */
    public static Sink sink(Sink out) {
        final int pages = (ROWS + PAGE - 1) / PAGE;
        final float down = (float) PAGE / SHARED;
        return (p, uv, argb, add) -> {
            float[] c = new float[8];
            for (int i = 0; i < 8; i += 2) {
                c[i] = uv[i] * pages;
                c[i + 1] = uv[i + 1] * down;
            }
            out.quad(p, c, argb, add);
        };
    }

    /**
     * A glow at a user's front (Scene.atFront). Close front-on shots put it right at the camera, so its size is capped by fit() and
     * it fades near the eye.
     */
    static void glow(Painter p, double[] at, double half, int rgb, double a) {
        p.light(at, p.fit(at, half), rgb, a);
    }

    /**
     * The final shock, since seconds after it starts: a blocky white light that swells and fades at the target, then a ring
     * spreading out to reach (times kt) with a band of the move's colour behind it and sparks along its edge. Only drawn when the
     * move landed.
     */
    static void shock(Scene s, Painter p, double since, int rgb, int edge, double reach) {
        if (!s.hit || since < 0 || since > 1.6) return;
        for (Body b : s.targets.length > 0 ? s.targets : new Body[]{s.user}) {
            double k = s.kt(b);
            double[] mid = b.at(0.4), feet = b.feet();
            feet[1] += 0.05;
            double flash = since < 0.12 ? since / 0.12 : 1 - (since - 0.12) / 0.3;
            if (flash > 0) {
                p.light(mid, k * (0.9 + 0.6 * smooth(since / 0.25)), 0xFFFFFF, flash);
                p.sprite(FLASH, mid, k * 1.1, argb(0xFFFFFF, quarter(flash)), true);
            }
            double u = outCubic(Math.min(1, since / 1.1)), r = k * (0.6 + reach * u), fade = 1 - smooth((since - 0.7) / 0.9);
            if (fade <= 0) continue;
            p.flat(SHOCK, feet, r, since * 0.6, argb(edge, 0.6 * quarter(fade)), true);
            p.flat(RING, feet, r * 0.82, -since * 0.4, argb(rgb, 0.5 * quarter(fade)), true);
            int n = 28;
            for (int i = 0; i < n; i++) {
                double az = 2 * Math.PI * (i + hash(s.seed, i)) / n, rr = r * (0.92 + 0.12 * hash(s.seed + 3, i));
                double[] at = {feet[0] + Math.cos(az) * rr, feet[1] + k * 0.08 * (1 + 3 * hash(s.seed + 5, i)) * u, feet[2] + Math.sin(az) * rr};
                p.sprite(SPARK, at, k * 0.09 * (1 + hash(s.seed + 7, i)), argb(i % 3 == 0 ? 0xFFFFFF : edge, 0.9 * quarter(fade)), true);
            }
        }
    }
}
