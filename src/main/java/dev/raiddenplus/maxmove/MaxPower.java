package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The real power of a Max Move or G-Max Move. */
public final class MaxPower {
    private static final Set<String> OWN_POWER = Set.of("gmaxdrumsolo", "gmaxfireball", "gmaxhydrosnipe");
    private static final String MEGA_SHOWDOWN_MOVES = "assets/mega_showdown/showdown/moves.js";
    private static final String COBBLEMON_SHOWDOWN = "data/cobblemon/showdown.zip";
    private static final String ZIP_MOVES = "data/moves.js";
    private static final Pattern KEY = Pattern.compile("^  (?:\"([^\"]+)\"|([A-Za-z0-9_$]+)): \\{\\s*$");
    private static final Pattern MAX = Pattern.compile("^    maxMove: \\{ basePower: (\\d+) \\}");
    private static @Nullable Map<String, Integer> written;

    private MaxPower() {
    }

    public static int of(String baseMove, String maxMove) {
        String max = id(maxMove);
        if (OWN_POWER.contains(max)) {
            MoveTemplate own = Moves.getByName(max);
            return own == null ? -1 : (int) Math.round(own.getPower());
        }
        String id = id(baseMove);
        MoveTemplate base = Moves.getByName(id);
        if (base == null || base.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS() || id.equals("struggle")) return -1;
        Integer power = written().get(id);
        return power != null ? power : powerFor(base.getPower(), base.getElementalType().getName());
    }

    static int powerFor(double basePower, String type) {
        if (basePower <= 0) return 100;
        String t = type.toLowerCase(Locale.ROOT);
        if (t.equals("fighting") || t.equals("poison")) {
            if (basePower >= 150) return 100;
            if (basePower >= 110) return 95;
            if (basePower >= 75) return 90;
            if (basePower >= 65) return 85;
            if (basePower >= 55) return 80;
            if (basePower >= 45) return 75;
            return 70;
        }
        if (basePower >= 150) return 150;
        if (basePower >= 110) return 140;
        if (basePower >= 75) return 130;
        if (basePower >= 65) return 120;
        if (basePower >= 55) return 110;
        if (basePower >= 45) return 100;
        return 90;
    }

    private static String id(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Optional<Path> modFile(String mod, String path) {
        IModFileInfo file = ModList.get().getModFileById(mod);
        if (file == null) return Optional.empty();
        Path found = file.getFile().findResource(path);
        return Files.exists(found) ? Optional.of(found) : Optional.empty();
    }

    private static synchronized Map<String, Integer> written() {
        if (written != null) return written;
        Map<String, Integer> out = new HashMap<>();
        String from = "nowhere";
        try {
            Optional<Path> mega = modFile("mega_showdown", MEGA_SHOWDOWN_MOVES);
            if (mega.isPresent() && Files.isRegularFile(mega.get())) {
                try (InputStream in = Files.newInputStream(mega.get())) {
                    read(in, out);
                }
                from = "Mega Showdown's moves.js";
            } else {
                Optional<Path> zip = modFile("cobblemon", COBBLEMON_SHOWDOWN);
                if (zip.isPresent()) {
                    try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip.get()))) {
                        for (ZipEntry entry; (entry = in.getNextEntry()) != null;) {
                            if (!entry.getName().equals(ZIP_MOVES)) continue;
                            read(in, out);
                            from = "Cobblemon's showdown.zip";
                            break;
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Showdown's moves data ({}); Max Move powers will use the default steps", e.toString());
        }
        RaidDenPlus.LOGGER.debug("Read {} listed Max Move powers from {}", out.size(), from);
        written = out;
        return out;
    }

    private static void read(InputStream in, Map<String, Integer> out) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String move = null;
        for (String line; (line = reader.readLine()) != null;) {
            Matcher key = KEY.matcher(line);
            if (key.find()) {
                move = id(key.group(1) != null ? key.group(1) : key.group(2));
                continue;
            }
            if (move == null) continue;
            Matcher max = MAX.matcher(line);
            if (max.find()) out.put(move, Integer.parseInt(max.group(1)));
        }
    }
}
