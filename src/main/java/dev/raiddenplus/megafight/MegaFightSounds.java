package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MegaFightSounds {
    static final float BOSS_VOLUME = 3f;
    static final float MOVE_VOLUME = 1.5f;
    static final float HIT_VOLUME = 1.8f;
    static final float HIT_LAYER_VOLUME = 0.8f;
    static final float BOSS_HIT_VOLUME = 1.2f;

    private static final SoundEvent[] CHARGE = createPerType("charge.");
    private static final SoundEvent[] BOSS_CHARGE = createPerType("boss_charge.");
    private static final SoundEvent[] IMPACT = createPerType("impact.");
    private static final SoundEvent RELEASE = createEvent("release");

    private static final SoundEvent HIT_NORMAL = createEvent("hit.normal");
    private static final SoundEvent HIT_SUPER = createEvent("hit.super");
    private static final SoundEvent HIT_WEAK = createEvent("hit.weak");
    static final SoundEvent HIT_CRITICAL = createEvent("hit.critical");
    static final SoundEvent HIT_BLOCKED = createEvent("hit.blocked");

    static final SoundEvent BOSS_HIT = createEvent("boss.hit");
    public static final SoundEvent DODGE = createEvent("dodge");
    static final SoundEvent TRAINER_HIT = createEvent("trainer.hit");
    static final SoundEvent TRAINER_FALL = createEvent("trainer.fall");

    static final SoundEvent BOSS_BIG_CHARGE = createEvent("boss.big_charge");
    static final SoundEvent BOSS_ROAR = createEvent("boss.roar");
    static final SoundEvent BOSS_BIG_RELEASE = createEvent("boss.big_release");
    static final SoundEvent BOSS_STUN = createEvent("boss.stun");
    static final SoundEvent BOSS_HEAT_UP = createEvent("boss.heat_up");
    static final SoundEvent BOSS_DEFEAT = createEvent("boss.defeat");
    static final SoundEvent BOSS_DOWN = createEvent("boss.down");

    static final SoundEvent STONE_LIGHT = createEvent("stone.light");
    static final SoundEvent STONE_FORMS = createEvent("stone.forms");
    static final SoundEvent STONE_COMES = createEvent("stone.comes");

    static final SoundEvent LOOP_AURA = createEvent("loop.aura");
    static final SoundEvent LOOP_AURA_HEATED = createEvent("loop.aura_heated");
    static final SoundEvent LOOP_STUN = createEvent("loop.stun");
    static final SoundEvent ORB_DROP = createEvent("orb.drop");
    static final SoundEvent ORB_PICKUP = createEvent("orb.pickup");

    static final SoundEvent MEGA_FULL = createEvent("mega.full");
    static final SoundEvent MEGA_START = createEvent("mega.start");
    static final SoundEvent MEGA_DONE = createEvent("mega.done");
    static final SoundEvent MEGA_REVERT = createEvent("mega.revert");

    public static final SoundEvent LOCK_ON = createEvent("lock_on");
    public static final SoundEvent MOVE_SELECT = createEvent("move_select");
    public static final SoundEvent MOVE_DENIED = createEvent("move_denied");
    public static final SoundEvent SWITCH = createEvent("switch");
    public static final SoundEvent MOVE_READY = createEvent("move_ready");
    public static final SoundEvent MEGA_BUTTON = createEvent("mega.button");
    static final SoundEvent HIT_LAYER = createEvent("hit.layer");
    static final SoundEvent HIT_LAYER_BIG = createEvent("hit.layer_big");
    static final SoundEvent SEND_OUT = createEvent("send_out");
    static final SoundEvent RECALL = createEvent("recall");

    static final SoundEvent FIGHT_START = createEvent("fight.start");
    static final SoundEvent ENTRANCE = createEvent("fight.entrance");
    static final SoundEvent FIGHT_WIN = createEvent("fight.win");
    static final SoundEvent FIGHT_LOSE = createEvent("fight.lose");
    static final String RELEASE_SLOT = "release";
    private static final int BOSS_MOVE_OFFSET = 2000;

    private static volatile @Nullable Map<String, Map<Integer, String>> moveSlots;

    private MegaFightSounds() {}

    private static SoundEvent createEvent(String cue) {
        return SoundEvent.createVariableRangeEvent(RaidDenPlus.id("megafight." + cue));
    }

    private static SoundEvent[] createPerType(String cue) {
        return Arrays.stream(ZaDamage.TYPES).map(type -> createEvent(cue + type)).toArray(SoundEvent[]::new);
    }

    private static SoundEvent getSound(ZaMoves.Move move, boolean isBoss, String slot, SoundEvent[] typeSounds) {
        SoundEvent ownSound = findOwnSound(move, isBoss, slot);
        if (ownSound != null) return ownSound;
        return typeSounds[move.type >= 0 && move.type < typeSounds.length ? move.type : 0];
    }

    static SoundEvent getChargeSound(ZaMoves.Move move, boolean isBoss) {
        return getSound(move, isBoss, "charge", isBoss ? BOSS_CHARGE : CHARGE);
    }

    static SoundEvent getImpactSound(ZaMoves.Move move, boolean isBoss) {
        return getSound(move, isBoss, "hit", IMPACT);
    }

    static SoundEvent getReleaseSound(ZaMoves.Move move, boolean isBoss) {
        SoundEvent ownSound = findOwnSound(move, isBoss, RELEASE_SLOT);
        if (ownSound != null) return ownSound;
        return RELEASE;
    }

    // The sounds of a full body animation only line up with that look of the move
    static SoundEvent getSoundForLook(MoveAction action, String slot, SoundEvent normalSound) {
        MoveSounds.Cue cue = getLookCue(action, slot);
        return cue == null ? normalSound : cue.sound();
    }

    static int getChargeSoundDelay(MoveAction action) {
        MoveSounds.Cue cue = getLookCue(action, "charge");
        if (cue == null || cue.countedFrom() != MoveSounds.CountedFrom.HIT) return 0;
        return Math.max(0, action.windup + action.travelTicks + (int) Math.round(cue.delaySeconds() * 20));
    }

    private static MoveSounds.@Nullable Cue getLookCue(MoveAction action, String slot) {
        if (!BattleMoves.FIGHT_BODY_MOVES.contains(action.move.id)) return null;
        return MoveSounds.getCues(action.move.id, action.lookVariant).get(slot);
    }

    private static @Nullable SoundEvent findOwnSound(ZaMoves.Move move, boolean isBoss, String slot) {
        int moveNumber = move.number >= BOSS_MOVE_OFFSET ? move.number - BOSS_MOVE_OFFSET : move.number;
        for (String prefix : isBoss ? List.of("emw", "ew") : List.of("ew")) {
            String slots = getMoveSlots().getOrDefault(prefix, Map.of()).get(moveNumber);
            if (slots != null && slots.indexOf(slot.charAt(0)) >= 0) return createEvent("move." + prefix + moveNumber + "." + slot);
        }
        if (isBoss) return null;
        return MoveSounds.getFightSound(move, slot);
    }

    private static Map<String, Map<Integer, String>> getMoveSlots() {
        Map<String, Map<Integer, String>> loaded = moveSlots;
        if (loaded != null) return loaded;

        loaded = new HashMap<>();
        String path = "/data/" + RaidDenPlus.NAMESPACE + "/za/move_sounds.json";
        try (InputStream stream = AddonFiles.openOurs(path)) {
            if (stream == null) throw new IllegalStateException(path + " is missing from the jar");
            JsonObject root = AddonFiles.merge(path,
                    JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject(), true);
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                loaded.put(entry.getKey(), new Gson().fromJson(entry.getValue(), new TypeToken<Map<Integer, String>>() {}.getType()));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read the move sounds, every move uses its type's", e);
        }
        moveSlots = loaded;
        return loaded;
    }

    static SoundEvent getHitSound(int effectiveness) {
        if (effectiveness > 0) return HIT_SUPER;
        return effectiveness < 0 ? HIT_WEAK : HIT_NORMAL;
    }

    static void play(ServerLevel level, Vec3 pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, source, volume, pitch);
    }

    public static void playMegaStart(PokemonEntity pokemon) { playFrom(pokemon, MEGA_START); }
    public static void playMegaDone(PokemonEntity pokemon) { playFrom(pokemon, MEGA_DONE); }

    private static void playFrom(PokemonEntity pokemon, SoundEvent sound) {
        if (pokemon.level() instanceof ServerLevel level) {
            play(level, pokemon.getBoundingBox().getCenter(), sound, SoundSource.PLAYERS, 1f, 1f);
        }
    }

    static void playTo(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.PLAYERS, volume, pitch);
    }
}
