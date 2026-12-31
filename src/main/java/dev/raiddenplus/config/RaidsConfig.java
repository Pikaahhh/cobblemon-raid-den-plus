package dev.raiddenplus.config;

import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.LevelCap;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

public final class RaidsConfig {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("raid_den_plus.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Switch OTHER_PACKS = new Switch("otherPackLegendaries", true,
            "Other Packs' Legendaries: legendary bosses from other datapacks keep the star their pack gives them.");
    private static final Switch OLD_MAX_MOVES = new Switch("useOldMaxMoveAnimations", false,
            "Use Old Max Move Animations: true plays the earlier, simpler Max Move animations. It only changes what you see, and counts from "
                    + "the next Max Move, no restart needed.");
    private static final Switch OLD_MEGAS = new Switch("useOldMegaAnimations", false,
            "Use Old Mega Animations: true plays the earlier Mega Evolution, with Mega Showdown's full effect, in battles and Mega raids. It counts "
                    + "from your next Mega Evolution, no restart needed.");
    private static final Switch MARK_GLOW = new Switch("rogueMarkGlow", true,
            "Rogue Mark Glow: false hides the glowing outline of Pokémon caught in Mega raids. It only changes what you see, and they keep the Mark. "
                    + "No restart needed.");
    private static final Switch ZA_LOG = new Switch("zaBattleLogInMaxAndTeraRaids", false,
            "ZA Battle Log In Max And Tera Raids: true swaps the battle log in Max and Tera Raids for the small one on the right from Mega Raids. "
                    + "It only changes what you see. No restart needed.");
    private static final Switch LEVEL_CAP = new Switch("followRctLevelCap", true,
            "Follow RCT Level Cap: Pokémon above their trainer's Radical Cobblemon Trainers level cap can't be used in raids. "
                    + "The server decides. false turns it off, no restart needed.");
    private static final Switch RED_DISTORTIONS = new Switch("useRedDistortions", false,
            "Use Red Distortions: true shows Rogue Mega raids as red distortions on nearby walls instead of crystals. "
                    + "The server decides. No restart needed.");
    private static final List<Switch> SWITCHES = List.of(OTHER_PACKS, OLD_MAX_MOVES, OLD_MEGAS, MARK_GLOW, ZA_LOG, LEVEL_CAP,
            RED_DISTORTIONS);
    private static final String ZA_BATTLE = "zaBattleInMegaRaid";
    private static final String ZA_COMMENT = "ZA Battle In Mega Raid: \"enable\" fights Mega raids in real time as in Legends Z-A, \"disable\" "
            + "as a regular battle. The raid's host decides. On a server, \"force_enable\" or \"force_disable\" decides for everyone.";

    private static volatile MegaBattle zaBattle = MegaBattle.ENABLE;
    private static volatile boolean loaded;
    private static @Nullable FileTime lastChangedAt;

    private static final class Switch {
        final String name;
        final String comment;
        final boolean defaultValue;
        volatile boolean enabled;

        Switch(String name, boolean defaultValue, String comment) {
            this.name = name;
            this.defaultValue = defaultValue;
            this.comment = comment;
        }

        boolean isOn() {
            if (!loaded) load();
            return enabled;
        }

        void read(JsonObject json) {
            enabled = hasValue(json, name) ? json.get(name).getAsBoolean() : defaultValue;
        }

        void write(JsonObject json) { if (!hasValue(json, name)) json.addProperty(name, enabled); }
    }

    private RaidsConfig() {}

    public static boolean otherPackLegendaries() { return OTHER_PACKS.isOn(); }
    public static boolean useOldMaxMoveAnimations() { return OLD_MAX_MOVES.isOn(); }
    public static boolean useOldMegaAnimations() { return OLD_MEGAS.isOn(); }
    public static boolean rogueMarkGlow() { return MARK_GLOW.isOn(); }
    public static boolean zaBattleLogInMaxAndTeraRaids() { return ZA_LOG.isOn(); }
    public static boolean followRctLevelCap() { return LEVEL_CAP.isOn(); }
    public static boolean useRedDistortions() { return RED_DISTORTIONS.isOn(); }

    public static MegaBattle zaBattleInMegaRaid() {
        if (!loaded) load();
        return zaBattle;
    }

    public static void useOldMaxMoveAnimations(boolean enabled) {
        if (!loaded) load();
        OLD_MAX_MOVES.enabled = enabled;
    }

    public static void useRedDistortions(boolean enabled) {
        if (!loaded) load();
        RED_DISTORTIONS.enabled = enabled;
    }

    public static synchronized void reloadIfChanged() {
        FileTime changedAt = getFileTime();
        if (!loaded || changedAt == null || changedAt.equals(lastChangedAt)) return;
        try {
            JsonObject json = readFile();
            // OTHER_PACKS needs a restart
            for (Switch setting : SWITCHES) if (setting != OTHER_PACKS) setting.read(json);
            zaBattle = readZaBattle(json);
            lastChangedAt = changedAt;
        } catch (IOException | RuntimeException e) {
            // There's a mistake in the file so the old settings stay until it's fixed
        }
    }

    public static synchronized void load() {
        if (loaded) return;

        JsonObject saved = null;
        try {
            if (Files.exists(FILE)) saved = readFile();
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {} ({}), using the defaults", FILE, e.toString());
        }

        JsonObject json = saved == null ? new JsonObject() : saved.deepCopy();
        for (Switch setting : SWITCHES) setting.read(json);
        zaBattle = readZaBattle(json);
        for (Switch setting : SWITCHES) if (setting != LEVEL_CAP) setting.write(json);
        if (!json.has(ZA_BATTLE)) json.addProperty(ZA_BATTLE, zaBattle.toConfigText());
        if (LevelCap.RCT_INSTALLED) LEVEL_CAP.write(json);
        try {
            if (!json.equals(saved)) {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, toCommentedText(json));
            }
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't write {} ({})", FILE, e.toString());
        }
        lastChangedAt = getFileTime();
        loaded = true;
    }

    private static JsonObject readFile() throws IOException {
        try (Reader reader = Files.newBufferedReader(FILE)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static @Nullable FileTime getFileTime() {
        try {
            return Files.getLastModifiedTime(FILE);
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean hasValue(JsonObject json, String name) {
        return json.has(name) && json.get(name).isJsonPrimitive();
    }

    private static MegaBattle readZaBattle(JsonObject json) {
        if (!hasValue(json, ZA_BATTLE)) return MegaBattle.ENABLE;
        MegaBattle chosen = MegaBattle.read(json.get(ZA_BATTLE).getAsString());
        if (chosen != null) return chosen;
        RaidDenPlus.LOGGER.warn("zaBattleInMegaRaid in {} should be enable, disable, force_enable or force_disable; using enable", FILE);
        return MegaBattle.ENABLE;
    }

    private static String toCommentedText(JsonObject json) {
        String text = addComment(GSON.toJson(json), ZA_BATTLE, ZA_COMMENT);
        for (Switch setting : SWITCHES) text = addComment(text, setting.name, setting.comment);
        return text + "\n";
    }

    private static String addComment(String text, String name, String comment) {
        return text.replace("  \"" + name + "\":", "  // " + comment + "\n  \"" + name + "\":");
    }
}
