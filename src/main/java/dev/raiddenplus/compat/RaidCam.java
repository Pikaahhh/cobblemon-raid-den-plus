package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxShrink;
import dev.raiddenplus.maxmove.MaxMoveList;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Server side of the Max raid camera. Each raider fights the boss in a battle of their own, so a client only hears about its own
 * battle. This tells every raider about every action in a Max raid ({@link Act}) and RaidCamClient cuts to it, as Sword and
 * Shield's raids do.
 * <ul>
 * <li>Moves: sent from mixin.RaidMoveDispatchMixin when a move's dispatch starts, so the shot lines up with the animation.
 *     Cobblemon already plays the animation to nearby players; only the camera is added. A Max Move gets its own camera on every
 *     raider's client (maxWatchers), once per use even when a spread move lands in several battles.</li>
 * <li>Helpers (SvRaidHelpers): a helper's attack at the end of each turn (MaxPace) and the boss's hit on a helper's Pokémon.</li>
 * <li>A Dynamax running out, as it shrinks back at the turn's end (MaxPace; arena.DynamaxShrink plays the shrink itself).</li>
 * <li>Transformations: arena.ArenaTransform also sends its Transform and TransformPlan to the raid's other players (audience),
 *     so they see the same sequence. Only the battle's own players' timing answers count.</li>
 * </ul>
 * A shared round runs one action at a time, MaxPace.GAP_TICKS apart, so the shots arrive one at a time and the client holds each
 * until the next one or its move menu. Tera raids don't use this: Scarlet and Violet keep the camera on the player's own Pokémon.
 */
public final class RaidCam {
    public static final int MOVE = 0, HELPER = 1, BOSS = 2, SHRINK = 3;
    /** How long (nanoseconds) the same Max Move of the same user counts as one use (a spread move used in several battles at once). */
    private static final long SAME_USE = 1_000_000_000L;
    private static final Map<String, Long> MAX_USES = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > 64;
        }
    };

    /**
     * Server to every raider: an action to film. kind MOVE (a raider's Pokémon), HELPER (a helper's), BOSS (the boss's), SHRINK (a
     * Dynamax ending, user the shrinking Pokémon, no targets); user: the acting Pokémon's entity; trainer: its trainer's (-1 for
     * none, as for the boss); targets: the entities it acts on; move: Showdown's id; max: a Max Move, which has its own camera in
     * MaxMovesClient; who: a name such as "Steve's Primarina" for the log; length: the move's length in seconds when known, else -1.
     */
    public record Act(int kind, int user, int trainer, int[] targets, String move, boolean max, String who, float length) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(RaidDenPlus.id("raid_cam_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of((buf, a) -> {
            buf.writeVarInt(a.kind);
            buf.writeVarInt(a.user);
            buf.writeVarInt(a.trainer);
            buf.writeVarInt(a.targets.length);
            for (int t : a.targets) buf.writeVarInt(t);
            buf.writeUtf(a.move, 64);
            buf.writeBoolean(a.max);
            buf.writeUtf(a.who, 128);
            buf.writeFloat(a.length);
        }, buf -> {
            int kind = buf.readVarInt(), user = buf.readVarInt(), trainer = buf.readVarInt();
            int n = Math.min(buf.readVarInt(), 8);
            int[] targets = new int[n];
            for (int i = 0; i < n; i++) targets[i] = buf.readVarInt();
            return new Act(kind, user, trainer, targets, buf.readUtf(64), buf.readBoolean(), buf.readUtf(128), buf.readFloat());
        });

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    private RaidCam() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Act.TYPE, Act.CODEC);
    }

    /** The raid a battle is one of when its actions are filmed for everyone (a Max raid in our dens), else null. */
    static @Nullable RaidInstance filmed(@Nullable PokemonBattle battle) {
        if (battle == null) return null;
        RaidInstance raid = RaidTurns.raidOf(battle);
        if (raid == null || !SvRaidAccess.ours(raid) || !MaxRaids.isMax(raid)) return null;
        return raid;
    }

    /** The raid's players in the same level as this entity, still connected. */
    static List<ServerPlayer> watchers(RaidInstance raid, @Nullable Entity near) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : SvRaidAccess.players(raid)) {
            if (p.isRemoved() || p.hasDisconnected() || near != null && p.level() != near.level()) continue;
            out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------------ moves in the raiders' battles

    /** mixin.RaidMoveDispatchMixin, a move's dispatch starting in any battle: in a filmed raid, told to every raider. */
    public static void moved(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            RaidInstance raid = filmed(battle);
            if (raid == null) return;
            BattlePokemon user = move.getUserPokemon();
            if (user == null) return;
            boolean boss = user.getActor().getSide() == battle.getSide2();
            PokemonEntity at = boss ? SvRaidAccess.boss(raid) : user.getEntity();
            if (boss && at == null) at = user.getEntity();
            if (at == null) return;
            List<Integer> ids = new ArrayList<>();
            for (String pnx : move.getSpreadTargets())
                for (var slot : battle.getActivePokemon())
                    if (pnx.equals(slot.getPNX()) && slot.getBattlePokemon() != null) {
                        Entity e = slot.getBattlePokemon().getActor().getSide() == battle.getSide2() ? SvRaidAccess.boss(raid) : slot.getBattlePokemon().getEntity();
                        if (e != null && e.getId() != at.getId() && !ids.contains(e.getId())) ids.add(e.getId());
                    }
            if (ids.isEmpty() && target != null && target != user) {
                Entity e = target.getActor().getSide() == battle.getSide2() ? SvRaidAccess.boss(raid) : target.getEntity();
                if (e != null && e.getId() != at.getId()) ids.add(e.getId());
            }
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            var fx = MaxMoveList.of(id);
            int trainer = -1;
            String who = boss ? at.getPokemon().getSpecies().getName() : user.getName().getString();
            if (!boss && user.getActor() instanceof EntityBackedBattleActor<?> backed && backed.getEntity() != null) {
                trainer = backed.getEntity().getId();
                who = backed.getEntity().getName().getString() + "'s " + user.getEffectedPokemon().getSpecies().getName();
            }
            send(raid, at, new Act(boss ? BOSS : MOVE, at.getId(), trainer, ids.stream().mapToInt(Integer::intValue).toArray(), id, fx != null, who,
                    fx == null ? -1f : (float) fx.length));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell the raid about a move", e);
        }
    }

    /** maxmove.MaxMoves.used: in a filmed raid, adds every raider to the players given a Max Move's camera. The same spread move
     *  landing in the other battles within {@link #SAME_USE} takes the raiders off again, since each client already has one. */
    public static void maxWatchers(PokemonBattle battle, Entity user, String move, Set<ServerPlayer> cam) {
        try {
            RaidInstance raid = filmed(battle);
            if (raid == null) return;
            String key = SvRaidAccess.id(raid) + "/" + user.getId() + "/" + move;
            long now = System.nanoTime();
            Long was = MAX_USES.get(key);
            List<ServerPlayer> all = watchers(raid, user);
            if (was != null && now - was < SAME_USE) {
                all.forEach(cam::remove);
                return;
            }
            MAX_USES.put(key, now);
            cam.addAll(all);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't give the raid a Max Move's camera", e);
        }
    }

    // ------------------------------------------------------------------ the helpers

    /** SvRaidHelpers.attack: a helper's Pokémon attacks the boss (seconds: its attack to its hit). */
    static void helper(RaidInstance raid, @Nullable LivingEntity trainer, PokemonEntity mon, String helperName, String moveId, double seconds) {
        if (!SvRaidAccess.ours(raid) || !MaxRaids.isMax(raid)) return;
        PokemonEntity boss = SvRaidAccess.boss(raid);
        send(raid, mon, new Act(HELPER, mon.getId(), trainer == null ? -1 : trainer.getId(), boss == null ? new int[0] : new int[]{boss.getId()}, moveId,
                false, helperName + "'s " + mon.getPokemon().getSpecies().getName(), (float) seconds));
    }

    /** SvRaidHelpers.bossHit: the boss's move on a helper's Pokémon (max: its Max Move is played, with its own camera). */
    static void bossOnHelper(RaidInstance raid, PokemonEntity boss, PokemonEntity target, String moveId, boolean max, double seconds) {
        if (!SvRaidAccess.ours(raid) || !MaxRaids.isMax(raid)) return;
        send(raid, boss, new Act(BOSS, boss.getId(), -1, new int[]{target.getId()}, moveId, max, boss.getPokemon().getSpecies().getName(), (float) seconds));
    }

    // ------------------------------------------------------------------ the Dynamax end

    /** MaxPace's turn end, a Dynamax that ran out shrinking back: in a filmed raid every raider's camera goes to it (SHRINK). */
    public static void shrink(PokemonBattle battle, @Nullable PokemonEntity mon) {
        try {
            RaidInstance raid = filmed(battle);
            if (raid == null || mon == null || mon.isRemoved()) return;
            int trainer = -1;
            String who = mon.getPokemon().getSpecies().getName();
            for (var actor : battle.getActors()) {
                if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() != null
                        && actor.getPokemonList().stream().anyMatch(bp -> bp.getEntity() == mon)) {
                    trainer = backed.getEntity().getId();
                    who = backed.getEntity().getName().getString() + "'s " + who;
                }
            }
            send(raid, mon, new Act(SHRINK, mon.getId(), trainer, new int[0], "dynamax_end", false, who, (float) (DynamaxShrink.SECONDS + 0.6)));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't tell the raid about a Dynamax end", e);
        }
    }

    // ------------------------------------------------------------------ transformations (arena.ArenaTransform)

    /** arena.ArenaTransform: who else is sent a battle's Transform and TransformPlan: in a filmed raid, its other players. */
    public static List<ServerPlayer> audience(PokemonBattle battle, Collection<ServerPlayer> already) {
        RaidInstance raid;
        try {
            raid = filmed(battle);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't find the raid for a transformation's audience", e);
            return List.of();
        }
        if (raid == null) return List.of();
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : watchers(raid, null)) if (!already.contains(p)) out.add(p);
        return out;
    }

    private static void send(RaidInstance raid, Entity near, Act act) {
        int told = 0;
        for (ServerPlayer p : watchers(raid, near)) {
            if (!ServerPlayNetworking.canSend(p, Act.TYPE)) continue;
            ServerPlayNetworking.send(p, act);
            told++;
        }
        RaidDenPlus.LOGGER.debug("Raid camera: {} {} {} on {} target(s){}, sent to {} raider(s)", act.kind() == BOSS ? "the boss" : act.kind() == HELPER ? "a helper's"
                        : act.kind() == SHRINK ? "a Dynamax end:" : "a raider's",
                act.who(), act.move(), act.targets().length, act.max() ? " (a Max Move)" : "", told);
    }
}
