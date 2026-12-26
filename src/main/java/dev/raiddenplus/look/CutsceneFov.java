package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One field of view for every cutscene. */
public final class CutsceneFov {
    public static final double MIN = 5;
    public static final double MAX = 110;
    public static final double OFF = Double.NaN;
    public static final int ORDER_OTHER = 1000;

    @FunctionalInterface
    public interface Lens {
        double fov(double game);
    }

    private record Entry(String name, int order, Lens lens) {
    }

    private static final List<Entry> LENSES = new ArrayList<>();
    private static volatile List<Entry> snapshot = List.of();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private CutsceneFov() {
    }

    public static synchronized void register(String name, int order, Lens lens) {
        LENSES.removeIf(e -> e.name.equals(name));
        LENSES.add(new Entry(name, order, lens));
        LENSES.sort((a, b) -> Integer.compare(a.order, b.order));
        snapshot = List.copyOf(LENSES);
    }

    public static double apply(double game) {
        for (Entry e : snapshot) {
            double fov;
            try {
                fov = e.lens.fov(game);
            } catch (RuntimeException ex) {
                if (FAILED.add(e.name)) RaidDenPlus.LOGGER.warn("Cutscene lens {} failed, treating it as off", e.name, ex);
                continue;
            }
            if (on(fov)) return clamp(fov);
        }
        return game;
    }

    private static boolean on(double fov) {
        return !Double.isNaN(fov) && fov > 0;
    }

    private static double clamp(double fov) {
        return Math.max(MIN, Math.min(MAX, fov));
    }
}
