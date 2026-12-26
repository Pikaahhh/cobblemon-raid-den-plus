package dev.raiddenplus.megafight;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.maxmove.MaxMoveFx.hash;

/** The shapes of what bosses leave standing. */
final class StandShape {
    record Part(double x, double z, double halfX, double halfZ, double low, double high) {
    }

    static final double ICICLE_HIGH = 6;
    static final double ROCK_HIGH = 3;
    private static final double LONGEST = 3;
    private static final Part[] BOULDER = {new Part(0, 0, 1.15, 1.15, 0.35, 2.65), new Part(0, 0, 1.5, 0.82, 0.7, 2.3),
            new Part(0, 0, 0.82, 1.5, 0.66, 2.26), new Part(0, 0, 1.36, 1.2, 0.92, 2.02), new Part(0, 0, 1.2, 1.36, 0.96, 2.08),
            new Part(0.04, 0, 0.8, 0.86, 0, ROCK_HIGH - 0.06), new Part(0.02, 0.04, 1.02, 0.74, 0.14, 2.86),
            new Part(-0.02, 0, 0.7, 1.06, 0.18, 2.82), new Part(0.62, 0.52, 0.56, 0.6, 1.5, 2.72),
            new Part(-0.42, -0.3, 0.5, 0.44, 2.5, ROCK_HIGH)};
    private static final Part[] BOULDER_STOPS = {new Part(0, 0, 1.5, 0.82, 0, 2.3), new Part(0, 0, 0.82, 1.5, 0, 2.3),
            new Part(0, 0, 1.26, 1.26, 0, 2.3), new Part(0, 0, 0.9, 0.9, 2.3, ROCK_HIGH)};
    static final List<Part> ICICLE_STOPS = List.of(new Part(0, 0, 1.5, 1.5, 0, 2), new Part(0, 0, 1.5, 0.5, 2, 4),
            new Part(0, 0, 0.5, 1.5, 2, 4), new Part(0, 0, 0.5, 0.5, 4, ICICLE_HIGH));

    private StandShape() {
    }

    static List<Part> icicle(int id) {
        List<Part> out = new ArrayList<>();
        shaft(out, 0, 0, 0.42, ICICLE_HIGH - 0.95, 3);
        for (int k = 0; k < 5; k++) {
            double a = 2 * Math.PI * (k + 0.5 * hash(id, k)) / 5;
            shaft(out, Math.cos(a) * 0.52, Math.sin(a) * 0.52, 0.36 + 0.06 * hash(id, k + 10L), 3.1 + 1.3 * hash(id, k + 20L), 2);
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                int k = (x + 1) * 3 + z + 1;
                if (k == 4) continue;
                boolean corner = x != 0 && z != 0;
                double w = (corner ? 0.36 : 0.44) + 0.06 * hash(id, k + 40L);
                double at = 1.5 - w;
                shaft(out, x * at + (x == 0 ? 0.3 * (hash(id, k + 30L) - 0.5) : 0), z * at + (z == 0 ? 0.3 * (hash(id, k + 60L) - 0.5) : 0),
                        w, (corner ? 1.3 : 2.5) + (corner ? 0.6 : 1) * hash(id, k + 50L), corner ? 1 : 2);
            }
        }
        out.add(new Part(0, 0, 1.22, 1.22, 0, 1.25));
        return out;
    }

    private static void shaft(List<Part> out, double x, double z, double half, double high, int steps) {
        for (double low = 0; low < high; low += LONGEST) {
            out.add(new Part(x, z, half, half, low, Math.min(high, low + LONGEST)));
        }
        for (int i = 1; i <= steps; i++) {
            double w = half * (1 - i / (steps + 0.9));
            double step = 0.95 / steps * (steps == 1 ? 0.45 : 1);
            out.add(new Part(x, z, w, w, high + (i - 1) * step, high + i * step));
        }
    }

    static List<Part> rock(int id) {
        List<Part> out = new ArrayList<>();
        for (Part p : BOULDER) {
            for (int i = 0; i < (id & 3); i++) {
                p = new Part(-p.z, p.x, p.halfZ, p.halfX, p.low, p.high);
            }
            out.add(p);
        }
        return out;
    }

    static List<Part> rockStops() {
        return List.of(BOULDER_STOPS);
    }

    static final List<Part> WHIRL = List.of(new Part(0, 0, 0.8, 0.45, 0, 3), new Part(0, 0, 0.45, 0.8, 0, 3));

    static final double WALL_THICK = 0.5;
    static final double PANE_WIDE = 3.2;
    static final double PANE_HIGH = 3.6;

    static int along(double length) {
        int n = (int) Math.ceil(length / PANE_WIDE);
        return n % 2 == 0 ? n + 1 : n;
    }

    static int up(double high) {
        return Math.max(1, (int) Math.ceil(high / PANE_HIGH - 0.01));
    }
}
