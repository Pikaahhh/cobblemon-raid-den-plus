package dev.raiddenplus.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The mod's settings in config/raid_den_plus.json, read at start-up. The file is written with the defaults when it or a setting is
 * missing.
 * <ul>
 * <li>sixStarOpen (default true): 6-star dens are open to everyone. False keeps them shut for everyone.</li>
 * </ul>
 */
public final class RaidsConfig {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("raid_den_plus.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile boolean sixStarOpen = true;
    private static volatile boolean loaded;

    private RaidsConfig() {
    }

    /** Whether 6-star dens are open to everyone. */
    public static boolean sixStarOpen() {
        if (!loaded) load();
        return sixStarOpen;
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
        if (json.has("sixStarOpen") && json.get("sixStarOpen").isJsonPrimitive()) sixStarOpen = json.get("sixStarOpen").getAsBoolean();
        else {
            json.addProperty("sixStarOpen", sixStarOpen);
            write = true;
        }
        if (write) {
            try {
                Files.createDirectories(FILE.getParent());
                try (Writer out = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                    GSON.toJson(json, out);
                }
            } catch (IOException e) {
                RaidDenPlus.LOGGER.warn("Couldn't write {} ({})", FILE, e.toString());
            }
        }
        loaded = true;
        RaidDenPlus.LOGGER.debug("Config: sixStarOpen {}", sixStarOpen);
    }
}
