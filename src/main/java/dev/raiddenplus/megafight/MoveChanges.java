package dev.raiddenplus.megafight;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.MinecraftServer;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

// Everything is in seconds and blocks except for damage which gets multiplied
record MoveChanges(double damage, double range, double charge, double cooldown, double firstUse) {
    static final MoveChanges NOTHING = new MoveChanges(1, 0, 0, 0, 0);
    private static final String FOLDER = "mega_move";

    static Map<String, MoveChanges> loadAll(MinecraftServer server) {
        Map<String, MoveChanges> moveFiles = new HashMap<>();
        server.getResourceManager().listResources(FOLDER, id -> id.getPath().endsWith(".json")).forEach((id, file) -> {
            String name = id.getPath().substring(FOLDER.length() + 1, id.getPath().length() - 5);
            boolean isBigMove = name.endsWith(BossFile.BOSS_MOVE_SUFFIX);
            String move = name;
            if (isBigMove) move = name.substring(0, name.length() - BossFile.BOSS_MOVE_SUFFIX.length());
            if (ZaMoves.getForBoss(move) == null && !(isBigMove && BossActs.findByMove(move) != null)) {
                RaidDenPlus.LOGGER.warn("{}: there's no \"{}\" for a Mega to use", id, name);
            }
            try (Reader reader = file.openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                moveFiles.put(name, new MoveChanges(readNumber(json, "damage", 1), readNumber(json, "range", 0),
                        readNumber(json, "charge", 0), readNumber(json, "cooldown", 0), readNumber(json, "first", 0)));
            } catch (Exception e) {
                RaidDenPlus.LOGGER.warn("Couldn't read {}", id, e);
            }
        });
        return moveFiles;
    }

    private static double readNumber(JsonObject json, String key, double fallback) {
        if (json.has(key)) return Math.max(0, json.get(key).getAsDouble());
        return fallback;
    }

    int getChargeFrames() { return (int) Math.round(charge * 30); }

    ZaMoves.Move applyTo(ZaMoves.Move move) {
        if (range <= 0 && charge <= 0 && cooldown <= 0) return move;
        int frames = charge > 0 ? getChargeFrames() : move.chargeFrames;
        double newRange = range > 0 ? range : move.rangeMax;
        double newCooldown = cooldown > 0 ? cooldown / BossTurns.BOSS_RECAST_SCALE : move.cooldownSeconds;
        return move.withTiming(frames, newRange, newCooldown);
    }

    BossActs.Entry applyTo(BossActs.Entry entry) {
        if (firstUse <= 0 && cooldown <= 0) return entry;
        int firstTick = firstUse > 0 ? (int) Math.round(firstUse * 20) : entry.firstTick();
        int newCooldown;
        if (cooldown > 0 && entry.repeatTicks() > 0) newCooldown = (int) Math.round(cooldown * 20);
        else newCooldown = entry.repeatTicks();
        return new BossActs.Entry(entry.when(), entry.move(), firstTick, newCooldown, entry.maker(), entry.isExclusive());
    }
}
