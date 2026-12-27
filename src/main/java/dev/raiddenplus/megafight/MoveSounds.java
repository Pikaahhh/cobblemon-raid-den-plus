package dev.raiddenplus.megafight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Reads the battle moves' own sounds from battle_sounds.json. */
final class MoveSounds {
    static final String CHARGE = "charge";
    static final String RELEASE = "release";
    static final String STRIKE = "strike";
    static final String HIT = "hit";
    static final String GO = "go";

    enum To {
        START, RELEASE, HIT
    }

    record Cue(SoundEvent sound, To to, double at, float volume) {
    }

    private record Move(Map<String, Cue> cues, Map<String, Map<String, Cue>> looks) {
    }

    private static final String PATH = "/data/" + RaidDenPlus.NAMESPACE + "/battle_sounds.json";
    private static volatile Map<String, Move> moves;

    private MoveSounds() {
    }

    static Map<String, Cue> of(String move, String look) {
        Move m = all().get(move.toLowerCase(Locale.ROOT));
        return m == null ? Map.of() : m.looks.getOrDefault(look, m.cues);
    }

    static boolean hasHitSound(String move, String look) {
        return of(move, look).containsKey(HIT);
    }

    static @Nullable SoundEvent inFight(ZaMoves.Move move, String slot) {
        Map<String, Cue> its = of(move.id(), "");
        Cue c = slot.equals(MegaFightSounds.RELEASE_SLOT) ? its.getOrDefault(RELEASE, its.get(STRIKE)) : its.get(slot);
        return c == null ? null : c.sound;
    }

    static void preload() {
        all();
    }

    private static Map<String, Move> all() {
        Map<String, Move> m = moves;
        if (m != null) return m;
        Map<String, Move> out = new HashMap<>();
        try (InputStream in = AddonFiles.openOurs(PATH)) {
            if (in == null) throw new IllegalStateException(PATH + " is missing from the jar");
            JsonObject ours = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : AddonFiles.merge(PATH, ours, false).entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Map<String, Map<String, Cue>> looks = new HashMap<>();
                if (o.has("looks")) {
                    for (Map.Entry<String, JsonElement> l : o.getAsJsonObject("looks").entrySet()) {
                        looks.put(l.getKey(), cues(l.getValue().getAsJsonObject()));
                    }
                }
                out.put(e.getKey(), new Move(cues(o), looks));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Battle moves: their sounds couldn't be read, so none of them is heard", e);
        }
        moves = out;
        return out;
    }

    private static Map<String, Cue> cues(JsonObject o) {
        Map<String, Cue> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            if (e.getKey().equals("from") || e.getKey().equals("looks")) continue;
            JsonObject c = e.getValue().getAsJsonObject();
            out.put(e.getKey(), new Cue(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(c.get("sound").getAsString())),
                    To.valueOf(c.get("to").getAsString().toUpperCase(Locale.ROOT)), c.get("at").getAsDouble(), c.get("vol").getAsFloat()));
        }
        return out;
    }
}
