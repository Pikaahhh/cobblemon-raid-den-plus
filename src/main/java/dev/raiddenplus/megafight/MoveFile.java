package dev.raiddenplus.megafight;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/** What a datapack changes about a Mega boss's move. */
record MoveFile(double damage, double range, double charge, double cooldown, double first) {
    static final MoveFile NOTHING = new MoveFile(1, 0, 0, 0, 0);
    private static final String FOLDER = "mega_move";
    private static final String JSON = ".json";
    private static final int FRAMES = 30;

    static Map<String, MoveFile> all(MinecraftServer server) {
        Map<String, MoveFile> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : server.getResourceManager()
                .listResources(FOLDER, id -> id.getPath().endsWith(JSON))
                .entrySet()) {
            String path = e.getKey().getPath();
            String name = path.substring(FOLDER.length() + 1, path.length() - JSON.length());
            String move = name.endsWith(BossFile.BIG) ? name.substring(0, name.length() - BossFile.BIG.length()) : name;
            if (name.equals(move) ? ZaMoves.forBoss(move) == null : BossActs.named(move) == null && ZaMoves.forBoss(move) == null)
                RaidDenPlus.LOGGER.warn("{}: there's no \"{}\" for a Mega to use", e.getKey(), name);
            try (Reader in = e.getValue().openAsReader()) {
                JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
                out.put(name, new MoveFile(num(o, "damage", 1), num(o, "range", 0), num(o, "charge", 0), num(o, "cooldown", 0),
                        num(o, "first", 0)));
            } catch (Exception ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read {}", e.getKey(), ex);
            }
        }
        return out;
    }

    private static double num(JsonObject o, String key, double none) {
        return o.has(key) ? Math.max(0, o.get(key).getAsDouble()) : none;
    }

    ZaMoves.Move of(ZaMoves.Move m) {
        return range <= 0 && charge <= 0 && cooldown <= 0 ? m
                : m.changed(charge > 0 ? frames() : m.chargeFrames(), range > 0 ? range : m.rangeMax(),
                        cooldown > 0 ? cooldown / MegaFight.BOSS_RECAST_SCALE : m.recast());
    }

    BossActs.Entry of(BossActs.Entry e) {
        if (first <= 0 && cooldown <= 0) return e;
        return new BossActs.Entry(e.when(), e.move(), first > 0 ? (int) Math.round(first * 20) : e.first(),
                cooldown > 0 && e.every() > 0 ? (int) Math.round(cooldown * 20) : e.every(), e.make(), e.alone());
    }

    int frames() {
        return (int) Math.round(charge * FRAMES);
    }
}
