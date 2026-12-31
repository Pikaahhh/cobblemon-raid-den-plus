package dev.raiddenplus.compat;

import java.util.*;

// Getting back up starts a new battle and the boss would do its whole entrance again
final class RaidEntryLines {
    private static final Set<String> FOLLOW_UP_KINDS = Set.of("-boost", "-unboost", "-fail", "-immune", "-block");
    private static final String BOSS_PREFIX = "p2a: ";
    private static final String RAIDER_PREFIX = "p1a: ";

    static boolean isBattleStart(String raw) {
        return raw.startsWith("update\n") && (raw + "\n").contains("\n|start\n");
    }

    static String removeBossEntry(String raw, boolean hideWeather, boolean hideTerrain, List<String> removed) {
        List<String> kept = new ArrayList<>();
        List<String> group = new ArrayList<>();
        boolean started = false;
        for (String line : raw.split("\n", -1)) {
            if (line.equals("|start")) started = true;
            String kind = line.startsWith("|") ? line.split("\\|", 3)[1] : "";
            if (group.isEmpty() || !FOLLOW_UP_KINDS.contains(kind)) finishGroup(group, kept, removed);
            boolean continuesGroup = !group.isEmpty();
            (continuesGroup || started && isBossEntry(line, kind, hideWeather, hideTerrain) ? group : kept).add(line);
        }
        finishGroup(group, kept, removed);
        return String.join("\n", kept);
    }

    // Anything that hits the raider's own Pokemon still gets shown, like Intimidate
    private static void finishGroup(List<String> group, List<String> kept, List<String> removed) {
        (group.stream().anyMatch(line -> line.contains(RAIDER_PREFIX)) ? kept : removed).addAll(group);
        group.clear();
    }

    private static boolean isBossEntry(String line, String kind, boolean hideWeather, boolean hideTerrain) {
        return switch (kind) {
            case "-ability", "-activate", "-start" -> line.startsWith("|" + kind + "|" + BOSS_PREFIX);
            case "-weather" -> hideWeather && line.contains("|[of] " + BOSS_PREFIX);
            case "-fieldstart" -> hideTerrain && line.contains("|[of] " + BOSS_PREFIX);
            default -> false;
        };
    }
}
