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

/**
 * The real power of a Max Move or G-Max Move. Showdown's moves data gives every Max Move a placeholder base power of 10; in battle
 * it takes the base move's maxMove.basePower instead (sim/battle-actions.js getActiveMaxMove), except G-Max Drum Solo, Fireball and
 * Hydrosnipe, which keep their own 160. Cobblemon's move templates only carry the 10, so that is what the move screen and Mega
 * Showdown's move preview would show.
 * <p>The power is worked out as Showdown does:
 * <ul>
 * <li>Use the move's own maxMove.basePower where Showdown's moves data lists one (about 50 moves: Low Kick, multi-hit and
 *     fixed-damage moves and so on). It is read once from the moves.js the game's Showdown actually runs: Mega Showdown's, which its
 *     ShowdownPatcher copies over showdown/data/moves.js, or else the one in Cobblemon's showdown.zip.</li>
 * <li>For every other move, Showdown derives maxMove when it loads the move (sim/dex-moves.js) from its base power and type; powerFor
 *     does the same, using the base power, type and category from Cobblemon's template.</li>
 * <li>Status moves become Max Guard, which has no power, and are left alone.</li>
 * </ul>
 * Plain Java, usable on either side.
 */
public final class MaxPower {
    /** The G-Max Moves that keep their own power whatever the base move (sim/battle-actions.js getActiveMaxMove). */
    private static final Set<String> OWN_POWER = Set.of("gmaxdrumsolo", "gmaxfireball", "gmaxhydrosnipe");
    private static final String MEGA_SHOWDOWN_MOVES = "assets/mega_showdown/showdown/moves.js";
    private static final String COBBLEMON_SHOWDOWN = "data/cobblemon/showdown.zip";
    private static final String ZIP_MOVES = "data/moves.js";
    /** A move's key line in moves.js ("  absorb: {" or "  \"10000000voltthunderbolt\": {") and its maxMove line
     *  ("    maxMove: { basePower: 130 },"). */
    private static final Pattern KEY = Pattern.compile("^  (?:\"([^\"]+)\"|([A-Za-z0-9_$]+)): \\{\\s*$");
    private static final Pattern MAX = Pattern.compile("^    maxMove: \\{ basePower: (\\d+) \\}");
    private static @Nullable Map<String, Integer> written;

    private MaxPower() {
    }

    /**
     * The power a Max or G-Max Move (Showdown id, such as "maxgeyser") has when made from this base move (such as "hydropump"), or -1
     * when it has none to show (Max Guard from a status move) or the move isn't known.
     */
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

    /** A damaging move's Max Move power when its data doesn't list one, as in sim/dex-moves.js (Fighting and Poison use lower steps). */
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

    /** A file in a mod's jar, or empty if the mod or the file is missing. */
    private static Optional<Path> modFile(String mod, String path) {
        IModFileInfo file = ModList.get().getModFileById(mod);
        if (file == null) return Optional.empty();
        Path found = file.getFile().findResource(path);
        return Files.exists(found) ? Optional.of(found) : Optional.empty();
    }

    /** The maxMove powers listed in Showdown's moves data, by move id. */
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
                        for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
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
        for (String line; (line = reader.readLine()) != null; ) {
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
