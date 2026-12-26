package dev.raiddenplus.megafight;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** The parts of the entrance that can be turned on and off. */
public final class EntranceLayers {
    public static final String LIGHT = "light";
    public static final String FIT = "fit";
    public static final String SWELL = "swell";
    public static final String SPLITS = "splits";
    public static final String SHAFTS = "shafts";
    public static final String CLEAR = "clear";
    public static final String SHAKE = "shake";
    public static final String GROW = "grow";
    public static final String SOUND = "sound";
    public static final List<String> ALL = List.of(FIT, LIGHT, SWELL, SPLITS, SHAFTS, CLEAR, SHAKE, GROW, SOUND);

    private static final Set<String> WITHOUT = new CopyOnWriteArraySet<>();

    static {
        without(System.getProperty("raid_den_plus.entrance.without", LIGHT));
    }

    private EntranceLayers() {
    }

    public static boolean on(String layer) {
        return !WITHOUT.contains(layer);
    }

    public static void without(String names) {
        List<String> out = Arrays.asList(names.trim().split("[, ]+"));
        WITHOUT.clear();
        for (String l : ALL) {
            if (out.contains(l) || out.contains("all")) WITHOUT.add(l);
        }
    }

    public static String left() {
        return WITHOUT.isEmpty() ? "nothing" : String.join(", ", WITHOUT);
    }
}
