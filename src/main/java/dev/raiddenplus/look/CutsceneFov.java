package dev.raiddenplus.look;

import dev.raiddenplus.RaidDenPlus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class CutsceneFov {
    public static final double MIN_FOV = 5;
    public static final double MAX_FOV = 110;
    public static final double OFF = Double.NaN;
    public static final int BASE_ORDER = 1000;

    @FunctionalInterface
    public interface Lens {
        double getFov(double gameFov);
    }

    private record Entry(String name, int order, Lens lens) {}

    private static volatile List<Entry> lenses = List.of();
    private static final Set<String> FAILED_LENSES = ConcurrentHashMap.newKeySet();

    public static synchronized void register(String name, int order, Lens lens) {
        List<Entry> updated = new ArrayList<>(lenses);
        updated.removeIf(entry -> entry.name.equals(name));
        updated.add(new Entry(name, order, lens));
        updated.sort(Comparator.comparingInt(Entry::order));
        lenses = updated;
    }

    public static double apply(double gameFov) {
        for (Entry entry : lenses) {
            try {
                double fov = entry.lens.getFov(gameFov);
                if (fov > 0) return Math.clamp(fov, MIN_FOV, MAX_FOV);
            } catch (RuntimeException e) {
                if (FAILED_LENSES.add(entry.name)) RaidDenPlus.LOGGER.warn("Cutscene lens {} failed, treating it as off", entry.name, e);
            }
        }
        return gameFov;
    }
}
