package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxShrink;
import dev.raiddenplus.maxmove.MaxMoveList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class RaidCam {
    public static final int MOVE = 0;
    public static final int BOSS_MOVE = 2;
    public static final int DYNAMAX_END = 3;
    public static final int LOOK_AT = 4;
    private static final long SAME_MOVE_NANOS = 1_000_000_000L;
    private static final Map<String, Long> RECENT_MAX_MOVES = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) { return size() > 64; }
    };

    // unusedName doesn't do anything now but older versions of the mod still expect it in the packet
    public record Act(int kind, int userId, int trainerId, int[] targetIds, String move, boolean maxMove, String unusedName, float seconds)
            implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(RaidDenPlus.id("raid_cam_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (buf, act) -> buf.writeVarInt(act.kind).writeVarInt(act.userId).writeVarInt(act.trainerId).writeVarIntArray(act.targetIds)
                        .writeUtf(act.move, 64).writeBoolean(act.maxMove).writeUtf(act.unusedName, 128).writeFloat(act.seconds),
                buf -> new Act(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarIntArray(), buf.readUtf(64),
                        buf.readBoolean(), buf.readUtf(128), buf.readFloat()));

        @Override public Type<Act> type() { return TYPE; }
    }

    static void register() { Packets.registerToClient(Act.TYPE, Act.CODEC); }

    private static @Nullable RaidInstance getFilmedRaid(@Nullable PokemonBattle battle) {
        RaidInstance raid = battle == null ? null : RaidTurns.getRaid(battle);
        if (raid != null && RaidTurns.takesTurns(raid) && (MaxRaids.isMax(raid) || RaidTurns.isSharing(raid))) return raid;
        return null;
    }

    static List<ServerPlayer> getWatchers(RaidInstance raid, @Nullable Entity near) {
        return SvRaidAccess.getPlayers(raid).stream()
                .filter(player -> !player.isRemoved() && (near == null || player.level() == near.level())).toList();
    }

    public static void onMove(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            RaidInstance raid = getFilmedRaid(battle);
            BattlePokemon user = move.getUserPokemon();
            if (raid == null || user == null) return;
            boolean usedByBoss = user.getActor().getSide() == battle.getSide2();
            PokemonEntity userEntity = getRaidEntity(raid, battle, user);
            if (userEntity == null) userEntity = user.getEntity();
            if (userEntity == null) return;
            Set<Integer> targets = new LinkedHashSet<>();
            for (String pnx : move.getSpreadTargets()) {
                for (var slot : battle.getActivePokemon()) {
                    PokemonEntity hitEntity = null;
                    if (pnx.equals(slot.getPNX())) hitEntity = getRaidEntity(raid, battle, slot.getBattlePokemon());
                    if (hitEntity != null && hitEntity != userEntity) targets.add(hitEntity.getId());
                }
            }
            PokemonEntity targetEntity = null;
            if (targets.isEmpty() && target != user) targetEntity = getRaidEntity(raid, battle, target);
            if (targetEntity != null && targetEntity != userEntity) targets.add(targetEntity.getId());
            int trainer = -1;
            if (!usedByBoss && user.getActor() instanceof EntityBackedBattleActor<?> backed && backed.getEntity() != null) {
                trainer = backed.getEntity().getId();
            }
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            var maxMove = MaxMoveList.findMove(id);
            int kind = usedByBoss ? BOSS_MOVE : MOVE;
            float seconds = maxMove == null ? -1f : (float) maxMove.length;
            send(raid, userEntity, new Act(kind, userEntity.getId(), trainer,
                    targets.stream().mapToInt(targetId -> targetId).toArray(), id, maxMove != null, "", seconds));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell the raid about a move", e);
        }
    }

    private static @Nullable PokemonEntity getRaidEntity(RaidInstance raid, PokemonBattle battle, @Nullable BattlePokemon pokemon) {
        if (pokemon == null) return null;
        if (pokemon.getActor().getSide() == battle.getSide2()) return SvRaidAccess.getBoss(raid);
        return pokemon.getEntity();
    }

    public static void addMaxMoveWatchers(PokemonBattle battle, Entity user, String move, Set<ServerPlayer> viewers) {
        try {
            RaidInstance raid = getFilmedRaid(battle);
            if (raid == null) return;
            String key = SvRaidAccess.getShortId(raid) + "/" + user.getId() + "/" + move;
            long now = System.nanoTime();
            Long lastUsed = RECENT_MAX_MOVES.get(key);
            List<ServerPlayer> watchers = getWatchers(raid, user);
            // Every battle shows the same move but only the first one gets the camera
            if (lastUsed != null && now - lastUsed < SAME_MOVE_NANOS) {
                watchers.forEach(viewers::remove);
                return;
            }
            RECENT_MAX_MOVES.put(key, now);
            viewers.addAll(watchers);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't give the raid a Max Move's camera", e);
        }
    }

    public static List<ServerPlayer> getBattleWatchers(PokemonBattle battle, Entity user) {
        try {
            RaidInstance raid = getFilmedRaid(battle);
            if (raid == null) return List.of();
            return getWatchers(raid, user);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public static void onDynamaxEnd(PokemonBattle battle, @Nullable PokemonEntity pokemonEntity) {
        try {
            RaidInstance raid = getFilmedRaid(battle);
            if (raid == null || pokemonEntity == null || pokemonEntity.isRemoved()) return;
            int trainer = -1;
            for (BattleActor actor : battle.getActors()) {
                if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() != null
                        && actor.getPokemonList().stream().anyMatch(pokemon -> pokemon.getEntity() == pokemonEntity)) {
                    trainer = backed.getEntity().getId();
                }
            }
            send(raid, pokemonEntity, new Act(DYNAMAX_END, pokemonEntity.getId(), trainer, new int[0], "dynamax_end", false, "",
                    (float) (DynamaxShrink.SHRINK_SECONDS + 0.6)));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell the raid about a Dynamax end", e);
        }
    }

    public static List<ServerPlayer> getExtraWatchers(PokemonBattle battle, Collection<ServerPlayer> alreadyWatching) {
        try {
            RaidInstance raid = getFilmedRaid(battle);
            if (raid == null) return List.of();
            return getWatchers(raid, null).stream().filter(player -> !alreadyWatching.contains(player)).toList();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't find the raid for a transformation's audience", e);
            return List.of();
        }
    }

    static void lookAt(ServerPlayer player, Entity target, float seconds) {
        Packets.send(player, new Act(LOOK_AT, target.getId(), -1, new int[0], "", false, "", seconds));
    }

    static void send(RaidInstance raid, Entity near, Act act) {
        for (ServerPlayer player : getWatchers(raid, near)) Packets.send(player, act);
    }
}
