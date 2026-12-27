package dev.raiddenplus.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.LevelCap;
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

/** The mod's settings in config/raid_den_plus.json. */
public final class RaidsConfig {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("raid_den_plus.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile boolean otherPackLegendaries = true;
    private static volatile boolean useOldMaxMoveAnimations;
    private static volatile boolean useOldMegaAnimations;
    private static volatile boolean rogueMarkGlow = true;
    private static volatile MegaBattle zaBattleInMegaRaid = MegaBattle.ENABLE;
    private static volatile boolean followRctLevelCap = true;
    private static volatile boolean loaded;
    private static @Nullable FileTime read;
    private static final Map<String, String> COMMENTS = Map.of("otherPackLegendaries",
            "Other Packs' Legendaries: legendary bosses from other datapacks keep the star their pack gives them.",
            "useOldMaxMoveAnimations",
            "Use Old Max Move Animations: true plays the earlier, simpler Max Move animations. It only changes what you see, and counts from "
                    + "the next Max Move, no restart needed.",
            "useOldMegaAnimations",
            "Use Old Mega Animations: true plays the earlier Mega Evolution, with Mega Showdown's full effect, in battles and Mega raids. It counts "
                    + "from your next Mega Evolution, no restart needed.",
            "rogueMarkGlow",
            "Rogue Mark Glow: false hides the glowing outline of Pokémon caught in Mega raids. It only changes what you see, and they keep the Mark. "
                    + "No restart needed.",
            "zaBattleInMegaRaid",
            "ZA Battle In Mega Raid: \"enable\" fights Mega raids in real time as in Legends Z-A, \"disable\" as a regular battle. The raid's host decides. "
                    + "On a server, \"force_enable\" or \"force_disable\" decides for everyone.",
            "followRctLevelCap",
            "Follow RCT Level Cap: Pokémon above their trainer's Radical Cobblemon Trainers level cap can't be used in raids. "
                    + "The server decides. false turns it off, no restart needed.");

    private RaidsConfig() {
    }

    public static boolean otherPackLegendaries() {
        if (!loaded) load();
        return otherPackLegendaries;
    }

    public static boolean useOldMaxMoveAnimations() {
        if (!loaded) load();
        return useOldMaxMoveAnimations;
    }

    public static boolean useOldMegaAnimations() {
        if (!loaded) load();
        return useOldMegaAnimations;
    }

    public static boolean rogueMarkGlow() {
        if (!loaded) load();
        return rogueMarkGlow;
    }

    public static boolean followRctLevelCap() {
        if (!loaded) load();
        return followRctLevelCap;
    }

    public static void useOldMaxMoveAnimations(boolean on) {
        if (!loaded) load();
        useOldMaxMoveAnimations = on;
    }

    public static synchronized void reread() {
        FileTime now = changed();
        if (!loaded || now == null || now.equals(read)) return;
        try (Reader in = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            boolean was = useOldMaxMoveAnimations;
            useOldMaxMoveAnimations = flag(json, "useOldMaxMoveAnimations", false);
            if (was != useOldMaxMoveAnimations) {
                RaidDenPlus.LOGGER.debug("Config: useOldMaxMoveAnimations changed to {}", useOldMaxMoveAnimations);
            }
            useOldMegaAnimations = flag(json, "useOldMegaAnimations", false);
            rogueMarkGlow = flag(json, "rogueMarkGlow", true);
            zaBattleInMegaRaid = megaBattle(json);
            followRctLevelCap = flag(json, "followRctLevelCap", true);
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

    private static boolean added(JsonObject json, String name, boolean value) {
        if (json.has(name) && json.get(name).isJsonPrimitive()) return false;
        json.addProperty(name, value);
        return true;
    }

    private static String written(JsonObject json) {
        String text = GSON.toJson(json);
        for (Map.Entry<String, String> c : COMMENTS.entrySet()) {
            text = text.replace("  \"" + c.getKey() + "\":", "  // " + c.getValue() + "\n  \"" + c.getKey() + "\":");
        }
        return text + "\n";
    }

    public static MegaBattle zaBattleInMegaRaid() {
        if (!loaded) load();
        return zaBattleInMegaRaid;
    }

    private static MegaBattle megaBattle(JsonObject json) {
        if (!json.has("zaBattleInMegaRaid") || !json.get("zaBattleInMegaRaid").isJsonPrimitive()) return MegaBattle.ENABLE;
        MegaBattle set = MegaBattle.read(json.get("zaBattleInMegaRaid").getAsString());
        if (set == null) {
            RaidDenPlus.LOGGER.warn("zaBattleInMegaRaid in {} should be enable, disable, force_enable or force_disable; using enable",
                    FILE);
        }
        return set == null ? MegaBattle.ENABLE : set;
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
        useOldMegaAnimations = flag(json, "useOldMegaAnimations", false);
        rogueMarkGlow = flag(json, "rogueMarkGlow", true);
        followRctLevelCap = flag(json, "followRctLevelCap", true);
        write |= added(json, "otherPackLegendaries", otherPackLegendaries);
        write |= added(json, "useOldMaxMoveAnimations", useOldMaxMoveAnimations);
        write |= added(json, "useOldMegaAnimations", useOldMegaAnimations);
        write |= added(json, "rogueMarkGlow", rogueMarkGlow);
        zaBattleInMegaRaid = megaBattle(json);
        if (!json.has("zaBattleInMegaRaid")) {
            json.addProperty("zaBattleInMegaRaid", zaBattleInMegaRaid.written());
            write = true;
        }
        if (LevelCap.RCT) write |= added(json, "followRctLevelCap", followRctLevelCap);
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
        RaidDenPlus.LOGGER.debug(
                "Config: otherPackLegendaries {}, useOldMaxMoveAnimations {}, useOldMegaAnimations {}, zaBattleInMegaRaid {}, followRctLevelCap {}",
                otherPackLegendaries, useOldMaxMoveAnimations, useOldMegaAnimations, zaBattleInMegaRaid.written(), followRctLevelCap);
    }
}
