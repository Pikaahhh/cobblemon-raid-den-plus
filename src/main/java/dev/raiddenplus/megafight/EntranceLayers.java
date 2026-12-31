package dev.raiddenplus.megafight;

import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;

final class EntranceLayers {
    static final String LIGHT = "light";
    static final String FIT = "fit";
    static final String SWELL = "swell";
    static final String SPLITS = "splits";
    static final String SHAFTS = "shafts";
    static final String CLEAR = "clear";
    static final String SHAKE = "shake";
    static final String GROW = "grow";
    static final String SOUND = "sound";
    static final List<String> ALL = List.of(FIT, LIGHT, SWELL, SPLITS, SHAFTS, CLEAR, SHAKE, GROW, SOUND);

    private static final Set<String> DISABLED = new CopyOnWriteArraySet<>();

    static {
        setDisabled(System.getProperty("raid_den_plus.entrance.without", LIGHT));
    }

    static boolean isEnabled(String layer) { return !DISABLED.contains(layer); }

    static void setDisabled(String names) {
        List<String> requested = Arrays.asList(names.trim().split("[, ]+"));
        DISABLED.clear();
        for (String layer : ALL) if (requested.contains(layer) || requested.contains("all")) DISABLED.add(layer);
    }

    static String describeDisabled() {
        if (DISABLED.isEmpty()) return "nothing";
        return String.join(", ", DISABLED);
    }
}
