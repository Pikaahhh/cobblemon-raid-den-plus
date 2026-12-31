package dev.raiddenplus.megafight;

import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class MoveSounds {
    static final String CHARGE = "charge";
    static final String RELEASE = "release";
    static final String STRIKE = "strike";
    static final String HIT = "hit";
    static final String GO = "go";

    enum CountedFrom {
        START, RELEASE, HIT
    }

    record Cue(SoundEvent sound, CountedFrom countedFrom, double delaySeconds, float volume) {}

    private record Move(Map<String, Cue> cues, Map<String, Map<String, Cue>> looks) {}

    private static volatile Map<String, Move> moves;

    private MoveSounds() {}

    static Map<String, Cue> getCues(String move, String look) {
        if (moves == null) preload();
        Move sounds = moves.get(move.toLowerCase(Locale.ROOT));
        if (sounds == null) return Map.of();
        return sounds.looks.getOrDefault(look, sounds.cues);
    }

    static boolean hasHitSound(String move, String look) { return getCues(move, look).containsKey(HIT); }

    static @Nullable SoundEvent getFightSound(ZaMoves.Move move, String slot) {
        Map<String, Cue> cues = getCues(move.id, "");
        Cue cue;
        if (slot.equals(MegaFightSounds.RELEASE_SLOT)) cue = cues.getOrDefault(RELEASE, cues.get(STRIKE));
        else cue = cues.get(slot);
        if (cue == null) return null;
        return cue.sound;
    }

    static void preload() {
        if (moves != null) return;
        moves = BattleMoveFiles.readWithAddons("/data/raid_den_plus/battle_sounds.json", json -> {
            Map<String, Map<String, Cue>> looks = new HashMap<>();
            if (json.has("looks")) {
                json.getAsJsonObject("looks").asMap().forEach((look, lookJson) -> looks.put(look, parseCues(lookJson.getAsJsonObject())));
            }
            return new Move(parseCues(json), looks);
        });
    }

    private static Map<String, Cue> parseCues(JsonObject json) {
        Map<String, Cue> cues = new HashMap<>();
        json.asMap().forEach((slot, element) -> {
            if (slot.equals("from") || slot.equals("looks")) return;
            JsonObject cueJson = element.getAsJsonObject();
            cues.put(slot, new Cue(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(cueJson.get("sound").getAsString())),
                    CountedFrom.valueOf(cueJson.get("to").getAsString().toUpperCase(Locale.ROOT)), cueJson.get("at").getAsDouble(),
                    cueJson.get("vol").getAsFloat()));
        });
        return cues;
    }
}
