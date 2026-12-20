package dev.raiddenplus.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;

/**
 * The mod's settings in config/raid_den_plus.json. The file is written with the defaults, each with a comment over it, when it or a
 * setting is missing. Which star levels are open is set with gamerules instead (RaidRules).
 * <ul>
 * <li>otherPackLegendaries (default true): legendary, mythical, Ultra Beast and restricted bosses from other datapacks keep the
 *     star their pack gives them, where the usual star rules would never let them be bosses.</li>
 * <li>useOldMaxMoveAnimations (default false): this client plays the old Max Move animations (maxmove.MaxMoveStyle). Picked up
 *     while the game runs when the file changes.</li>
 * </ul>
 */
public final class RaidsConfig {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("raid_den_plus.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile boolean otherPackLegendaries = true;
    private static volatile boolean useOldMaxMoveAnimations;
    private static volatile boolean loaded;
    private static @Nullable FileTime read;
    /** The comment over each setting in the file. */
    private static final Map<String, String> COMMENTS = Map.of(
            "otherPackLegendaries", "Other Packs' Legendaries: legendary bosses from other datapacks keep the star their pack gives them.",
            "useOldMaxMoveAnimations", "Use Old Max Move Animations: true plays the earlier, simpler Max Move animations. It only changes what you see, and counts from "
                    + "the next Max Move, no restart needed.");

    private RaidsConfig() {
    }

    /** Whether other datapacks' legendary bosses keep their pack's star, their 7 star ones included. */
    public static boolean otherPackLegendaries() {
        if (!loaded) load();
        return otherPackLegendaries;
    }

    /** Whether this player sees the old Max Move animations. Client side only: each client tells the server its own. */
    public static boolean useOldMaxMoveAnimations() {
        if (!loaded) load();
        return useOldMaxMoveAnimations;
    }

    /** Changes the setting until the file changes, without saving it (for a dev command). */
    public static void useOldMaxMoveAnimations(boolean on) {
        if (!loaded) load();
        useOldMaxMoveAnimations = on;
    }

    /** Picks up settings that may change while the game runs, if the file has changed. An unreadable file is tried later. */
    public static synchronized void reread() {
        FileTime now = changed();
        if (!loaded || now == null || now.equals(read)) return;
        try (Reader in = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            boolean was = useOldMaxMoveAnimations;
            useOldMaxMoveAnimations = flag(json, "useOldMaxMoveAnimations", false);
            if (was != useOldMaxMoveAnimations) RaidDenPlus.LOGGER.debug("Config: useOldMaxMoveAnimations changed to {}", useOldMaxMoveAnimations);
            read = now;
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.debug("Couldn't read {} again ({})", FILE, e.toString());
        }
    }

    private static @Nullable FileTime changed() {
        try {
            return Files.getLastModifiedTime(FILE);
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean flag(JsonObject json, String name, boolean otherwise) {
        return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsBoolean() : otherwise;
    }

    /** Adds a setting the file doesn't have. Returns whether it did. */
    private static boolean added(JsonObject json, String name, boolean value) {
        if (json.has(name) && json.get(name).isJsonPrimitive()) return false;
        json.addProperty(name, value);
        return true;
    }

    /** The settings as JSON with a comment over each, which the reader skips. */
    private static String written(JsonObject json) {
        String text = GSON.toJson(json);
        for (Map.Entry<String, String> c : COMMENTS.entrySet()) text = text.replace("  \"" + c.getKey() + "\":", "  // " + c.getValue() + "\n  \"" + c.getKey() + "\":");
        return text + "\n";
    }

    public static synchronized void load() {
        if (loaded) return;
        JsonObject json = new JsonObject();
        boolean write = true;
        if (Files.exists(FILE)) {
            try (Reader in = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                json = JsonParser.parseReader(in).getAsJsonObject();
                write = false;
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read {} ({}), using the defaults", FILE, e.toString());
                json = new JsonObject();
            }
        }
        otherPackLegendaries = flag(json, "otherPackLegendaries", true);
        useOldMaxMoveAnimations = flag(json, "useOldMaxMoveAnimations", false);
        write |= added(json, "otherPackLegendaries", otherPackLegendaries);
        write |= added(json, "useOldMaxMoveAnimations", useOldMaxMoveAnimations);
        if (write) {
            try {
                Files.createDirectories(FILE.getParent());
                try (Writer out = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                    out.write(written(json));
                }
            } catch (IOException e) {
                RaidDenPlus.LOGGER.warn("Couldn't write {} ({})", FILE, e.toString());
            }
        }
        read = changed();
        loaded = true;
        RaidDenPlus.LOGGER.debug("Config: otherPackLegendaries {}, useOldMaxMoveAnimations {}", otherPackLegendaries, useOldMaxMoveAnimations);
    }
}
