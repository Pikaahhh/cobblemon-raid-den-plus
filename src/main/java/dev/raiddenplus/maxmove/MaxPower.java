package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class MaxPower {
    private static final Set<String> KEEPS_OWN_POWER = Set.of("gmaxdrumsolo", "gmaxfireball", "gmaxhydrosnipe");
    private static final Pattern MOVE_LINE = Pattern.compile("^  (?:\"([^\"]+)\"|([A-Za-z0-9_$]+)): \\{\\s*$");
    private static final Pattern MAX_POWER_LINE = Pattern.compile("^    maxMove: \\{ basePower: (\\d+) \\}");
    private static final int[][] POWER_STEPS = {{150, 150, 100}, {110, 140, 95}, {75, 130, 90}, {65, 120, 85}, {55, 110, 80},
            {45, 100, 75}};
    private static @Nullable Map<String, Integer> showdownPowers;

    private MaxPower() {}

    public static int getMaxPower(String baseMove, String maxMove) {
        String maxId = toShowdownId(maxMove);
        String id = toShowdownId(baseMove);
        if (KEEPS_OWN_POWER.contains(maxId)) {
            MoveTemplate maxTemplate = Moves.getByName(maxId);
            if (maxTemplate == null) return -1;
            return (int) Math.round(maxTemplate.getPower());
        }
        MoveTemplate baseTemplate = Moves.getByName(id);
        if (baseTemplate == null || baseTemplate.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS() || id.equals("struggle")) {
            return -1;
        }
        Integer power = getShowdownPowers().get(id);
        if (power != null) return power;
        return getDefaultPower(baseTemplate.getPower(), baseTemplate.getElementalType().getName());
    }

    private static int getDefaultPower(double basePower, String type) {
        boolean isWeakType = type.equalsIgnoreCase("fighting") || type.equalsIgnoreCase("poison");
        if (basePower <= 0) return 100;
        for (int[] step : POWER_STEPS) if (basePower >= step[0]) return step[isWeakType ? 2 : 1];
        return isWeakType ? 70 : 90;
    }

    private static String toShowdownId(String name) {
        if (name == null) return "";
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Optional<Path> findFile(String modId, String path) {
        return Optional.ofNullable(ModList.get().getModFileById(modId)).map(file -> file.getFile().findResource(path))
                .filter(Files::exists);
    }

    // Showdown has its own Max power for some moves and Mega Showdown swaps that file for its own copy
    private static synchronized Map<String, Integer> getShowdownPowers() {
        if (showdownPowers != null) return showdownPowers;

        Map<String, Integer> powers = new HashMap<>();
        try {
            Optional<Path> megaShowdownFile = findFile("mega_showdown", "assets/mega_showdown/showdown/moves.js")
                    .filter(Files::isRegularFile);
            Optional<Path> showdownZip = findFile("cobblemon", "data/cobblemon/showdown.zip");
            if (megaShowdownFile.isPresent()) {
                try (InputStream input = Files.newInputStream(megaShowdownFile.get())) {
                    readPowers(input, powers);
                }
            } else if (showdownZip.isPresent()) {
                try (ZipInputStream input = new ZipInputStream(Files.newInputStream(showdownZip.get()))) {
                    ZipEntry entry = input.getNextEntry();
                    while (entry != null && !entry.getName().equals("data/moves.js")) entry = input.getNextEntry();
                    if (entry != null) readPowers(input, powers);
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Showdown's moves data ({}); Max Move powers will use the default steps", e.toString());
        }
        return showdownPowers = powers;
    }

    private static void readPowers(InputStream input, Map<String, Integer> powers) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        String move = null;
        for (String line; (line = reader.readLine()) != null;) {
            Matcher moveMatch = MOVE_LINE.matcher(line);
            Matcher powerMatch = MAX_POWER_LINE.matcher(line);
            if (moveMatch.find()) move = toShowdownId(moveMatch.group(1) != null ? moveMatch.group(1) : moveMatch.group(2));
            else if (move != null && powerMatch.find()) powers.put(move, Integer.parseInt(powerMatch.group(1)));
        }
    }
}
