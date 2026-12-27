package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** The Mega fight's sounds. */
public final class MegaFightSounds {
    static final float BOSS_VOLUME = 3f;
    static final float MOVE_VOLUME = 1.5f;
    static final float HIT_VOLUME = 1.8f;
    static final float HIT_LAYER_VOLUME = 0.8f;
    static final float BOSS_HIT_VOLUME = 1.2f;

    static final SoundEvent[] CHARGE = new SoundEvent[ZaDamage.TYPES.length];
    static final SoundEvent[] BOSS_CHARGE = new SoundEvent[ZaDamage.TYPES.length];
    static final SoundEvent[] IMPACT = new SoundEvent[ZaDamage.TYPES.length];
    static final SoundEvent RELEASE = event("release");
    static final SoundEvent HIT_NORMAL = event("hit.normal");
    static final SoundEvent HIT_SUPER = event("hit.super");
    static final SoundEvent HIT_WEAK = event("hit.weak");
    static final SoundEvent HIT_CRITICAL = event("hit.critical");
    static final SoundEvent HIT_BLOCKED = event("hit.blocked");
    static final SoundEvent BOSS_HIT = event("boss.hit");
    public static final SoundEvent DODGE = event("dodge");
    static final SoundEvent TRAINER_HIT = event("trainer.hit");
    static final SoundEvent TRAINER_FALL = event("trainer.fall");
    static final SoundEvent BOSS_BIG_CHARGE = event("boss.big_charge");
    static final SoundEvent BOSS_ROAR = event("boss.roar");
    static final SoundEvent BOSS_BIG_RELEASE = event("boss.big_release");
    static final SoundEvent BOSS_STUN = event("boss.stun");
    static final SoundEvent BOSS_HEAT_UP = event("boss.heat_up");
    static final SoundEvent BOSS_DEFEAT = event("boss.defeat");
    static final SoundEvent BOSS_DOWN = event("boss.down");
    static final SoundEvent STONE_LIGHT = event("stone.light");
    static final SoundEvent STONE_FORMS = event("stone.forms");
    static final SoundEvent STONE_COMES = event("stone.comes");
    static final SoundEvent LOOP_AURA = event("loop.aura");
    static final SoundEvent LOOP_AURA_HEATED = event("loop.aura_heated");
    static final SoundEvent LOOP_STUN = event("loop.stun");
    static final SoundEvent ORB_DROP = event("orb.drop");
    static final SoundEvent ORB_PICKUP = event("orb.pickup");
    static final SoundEvent MEGA_FULL = event("mega.full");
    static final SoundEvent MEGA_START = event("mega.start");
    static final SoundEvent MEGA_DONE = event("mega.done");
    static final SoundEvent MEGA_REVERT = event("mega.revert");
    public static final SoundEvent LOCK_ON = event("lock_on");
    public static final SoundEvent MOVE_SELECT = event("move_select");
    public static final SoundEvent MOVE_DENIED = event("move_denied");
    public static final SoundEvent SWITCH = event("switch");
    public static final SoundEvent MOVE_READY = event("move_ready");
    public static final SoundEvent MEGA_BUTTON = event("mega.button");
    static final SoundEvent HIT_LAYER = event("hit.layer");
    static final SoundEvent HIT_LAYER_BIG = event("hit.layer_big");
    static final SoundEvent SEND_OUT = event("send_out");
    static final SoundEvent RECALL = event("recall");
    static final SoundEvent FIGHT_START = event("fight.start");
    static final SoundEvent ENTRANCE = event("fight.entrance");
    static final SoundEvent FIGHT_WIN = event("fight.win");
    static final SoundEvent FIGHT_LOSE = event("fight.lose");
    static final String CHARGE_SLOT = "charge";
    static final String RELEASE_SLOT = "release";
    static final String HIT_SLOT = "hit";
    static final int BOSS_NUM = 2000;

    static {
        for (int i = 0; i < CHARGE.length; i++) {
            CHARGE[i] = event("charge." + ZaDamage.TYPES[i]);
            BOSS_CHARGE[i] = event("boss_charge." + ZaDamage.TYPES[i]);
            IMPACT[i] = event("impact." + ZaDamage.TYPES[i]);
        }
    }

    private static volatile Map<String, Map<Integer, String>> moves;

    private MegaFightSounds() {
    }

    private static SoundEvent event(String cue) {
        return SoundEvent.createVariableRangeEvent(RaidDenPlus.id("megafight." + cue));
    }

    private static int type(int type) {
        return type >= 0 && type < CHARGE.length ? type : 0;
    }

    static SoundEvent charge(ZaMoves.Move move, boolean boss) {
        SoundEvent own = own(move, boss, CHARGE_SLOT);
        return own != null ? own : boss ? BOSS_CHARGE[type(move.type())] : CHARGE[type(move.type())];
    }

    static SoundEvent release(ZaMoves.Move move, boolean boss) {
        SoundEvent own = own(move, boss, RELEASE_SLOT);
        return own != null ? own : RELEASE;
    }

    static SoundEvent impact(ZaMoves.Move move, boolean boss) {
        SoundEvent own = own(move, boss, HIT_SLOT);
        return own != null ? own : IMPACT[type(move.type())];
    }

    static @Nullable SoundEvent own(ZaMoves.Move move, boolean boss, String slot) {
        Map<String, Map<Integer, String>> all = moves();
        int base = move.num() >= BOSS_NUM ? move.num() - BOSS_NUM : move.num();
        char letter = slot.charAt(0);
        for (String prefix : boss ? new String[]{"emw", "ew"} : new String[]{"ew"}) {
            String has = all.getOrDefault(prefix, Map.of()).get(base);
            if (has != null && has.indexOf(letter) >= 0) return event("move." + prefix + base + "." + slot);
        }
        return boss ? null : MoveSounds.inFight(move, slot);
    }

    private static Map<String, Map<Integer, String>> moves() {
        Map<String, Map<Integer, String>> m = moves;
        if (m != null) return m;
        Map<String, Map<Integer, String>> out = new HashMap<>();
        String path = "/data/" + RaidDenPlus.NAMESPACE + "/za/move_sounds.json";
        try (InputStream in = AddonFiles.openOurs(path)) {
            if (in == null) throw new IllegalStateException(path + " is missing from the jar");
            JsonObject root = AddonFiles.merge(path,
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), true);
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                Map<Integer, String> each = new HashMap<>();
                for (Map.Entry<String, JsonElement> n : e.getValue().getAsJsonObject().entrySet()) {
                    each.put(Integer.parseInt(n.getKey()), n.getValue().getAsString());
                }
                out.put(e.getKey(), each);
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read the move sounds, every move uses its type's", e);
        }
        moves = out;
        return out;
    }

    static SoundEvent hit(int step) {
        return step > 0 ? HIT_SUPER : step < 0 ? HIT_WEAK : HIT_NORMAL;
    }

    static void play(ServerLevel level, Vec3 at, SoundEvent sound, SoundSource source, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, source, volume, pitch);
    }

    public static void megaStart(PokemonEntity mon) {
        if (mon.level() instanceof ServerLevel level)
            play(level, mon.getBoundingBox().getCenter(), MEGA_START, SoundSource.PLAYERS, 1f, 1f);
    }

    public static void megaDone(PokemonEntity mon) {
        if (mon.level() instanceof ServerLevel level) play(level, mon.getBoundingBox().getCenter(), MEGA_DONE, SoundSource.PLAYERS, 1f, 1f);
    }

    static void tell(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.PLAYERS, volume, pitch);
    }
}
