package dev.raiddenplus.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Takes the boss's entry out of a battle's first message from Showdown, for a battle that only goes on after its raider was knocked
 * out. */
final class RaidEntryLines {
    private static final Set<String> FIRST = Set.of("-ability", "-activate", "-weather", "-fieldstart", "-start");
    private static final Set<String> AFTER = Set.of("-boost", "-unboost", "-fail", "-immune", "-block");
    private static final String BOSS = "p2a: ";
    private static final String RAIDER = "p1a: ";

    private RaidEntryLines() {
    }

    static boolean starts(String raw) {
        return raw.startsWith("update\n") && (raw + "\n").contains("\n|start\n");
    }

    static String without(String raw, boolean weather, boolean terrain, List<String> out) {
        List<String> kept = new ArrayList<>();
        List<String> group = new ArrayList<>();
        boolean started = false;
        for (String line : raw.split("\n", -1)) {
            if (line.equals("|start")) started = true;
            String kind = kind(line);
            if (!group.isEmpty() && AFTER.contains(kind)) {
                group.add(line);
                continue;
            }
            settle(group, kept, out);
            if (started && FIRST.contains(kind) && bosses(line, kind) && (!kind.equals("-weather") || weather)
                    && (!kind.equals("-fieldstart") || terrain)) {
                group.add(line);
            } else {
                kept.add(line);
            }
        }
        settle(group, kept, out);
        return String.join("\n", kept);
    }

    private static void settle(List<String> group, List<String> kept, List<String> out) {
        (group.stream().anyMatch(line -> line.contains(RAIDER)) ? kept : out).addAll(group);
        group.clear();
    }

    private static boolean bosses(String line, String kind) {
        return kind.equals("-weather") || kind.equals("-fieldstart") ? line.contains("|[of] " + BOSS)
                : line.startsWith("|" + kind + "|" + BOSS);
    }

    private static String kind(String line) {
        if (!line.startsWith("|")) return "";
        int end = line.indexOf('|', 1);
        return end < 0 ? line.substring(1) : line.substring(1, end);
    }
}
