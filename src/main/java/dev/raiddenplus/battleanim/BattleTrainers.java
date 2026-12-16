package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.battles.BattleRegistry;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaTransform;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.compat.SvRaidHelpers;
import kotlin.Unit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tells clients which entities are trainers in an ongoing battle, for BattleAnims. Cobblemon's client only knows the local player's
 * own battle, so every EVERY ticks the server walks the battles its players are in and collects each entity-backed actor that is a
 * player. Each player is sent the trainers in their level (one small Trainers payload) only when that list changes, so a client that
 * joins, changes dimension or walks up mid-battle gets it within a quarter of a second. A battle's start sends straight away
 * (BATTLE_STARTED_POST), ahead of its first send-outs. Send-outs and recalls need no packet, since every client sees Cobblemon's beam
 * modes on the Pokémon (BattleAnims.Hold).
 */
public final class BattleTrainers {
    static final int EVERY = 5;
    /** The namespace of Raid Dens' den dimensions. */
    private static final String RAID_DENS = "cobblemonraiddens";
    private static final Map<UUID, Trainers> SENT = new HashMap<>();
    private static MinecraftServer server;

    /** The trainers' entity ids. */
    public record Trainers(int[] ids) implements CustomPacketPayload {
        public static final Type<Trainers> TYPE = new Type<>(RaidDenPlus.id("battle_trainers"));
        public static final StreamCodec<FriendlyByteBuf, Trainers> CODEC = StreamCodec.of((buf, t) -> buf.writeVarIntArray(t.ids),
                buf -> new Trainers(buf.readVarIntArray(4096)));

        boolean same(Trainers other) {
            return other != null && Arrays.equals(ids, other.ids);
        }

        @Override
        public Type<Trainers> type() {
            return TYPE;
        }
    }

    public static void register() {
        Packets.toClient(Trainers.TYPE, Trainers.CODEC);
        // the transformation holds and sequences
        ArenaTransform.init();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> BattleTrainers.tick(event.getServer()));
        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.NORMAL, event -> {
            if (server != null && server.isSameThread()) send(server);
            return Unit.INSTANCE;
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            SENT.clear();
            server = null;
        });
    }

    private static void tick(MinecraftServer now) {
        server = now;
        if (now.getTickCount() % EVERY == 0) send(now);
    }

    private static void send(MinecraftServer server) {
        Set<PokemonBattle> battles = new HashSet<>();
        Set<LivingEntity> trainers = new LinkedHashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (battle == null || battle.getEnded() || !battles.add(battle)) continue;
            if (!held(battle)) continue;
            for (BattleActor actor : battle.getActors()) {
                if (!(actor instanceof EntityBackedBattleActor<?> backed)) continue;
                LivingEntity entity = backed.getEntity();
                if (entity == null || entity.isRemoved() || !(entity instanceof Player)) continue;
                trainers.add(entity);
            }
        }
        // the Tera raid helper trainers (compat.SvRaidHelpers, Townspeople) aren't in a Cobblemon battle but stand in the raid's line,
        // and clients pose them like players
        trainers.addAll(SvRaidHelpers.trainers());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Trainers now = new Trainers(trainers.stream().filter(e -> e.level() == player.level()).mapToInt(LivingEntity::getId).toArray());
            if (now.same(SENT.get(player.getUUID()))) continue;
            SENT.put(player.getUUID(), now);
            if (Packets.canSend(player, Trainers.TYPE)) PacketDistributor.sendToPlayer(player, now);
        }
    }

    /** Whether every player in this battle is held in place for it (BattleHold.locked). Only those battles get our stances, throws and
     *  gestures; in a battle the player can walk about in, Cobblemon's own send-outs play. */
    public static boolean held(PokemonBattle battle) {
        boolean any = false;
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof EntityBackedBattleActor<?> backed) || !(backed.getEntity() instanceof ServerPlayer player)) continue;
            if (!BattleHold.locked(player)) return false;
            any = true;
        }
        return any;
    }

    /** Whether the entity stands in one of Raid Dens' den dimensions, where every Tera and Max raid battle is fought. Safe to call on
     *  either side. */
    public static boolean inRaidDen(Entity entity) {
        return inRaidDen(entity.level());
    }

    /** Whether the level is one of Raid Dens' den dimensions. */
    public static boolean inRaidDen(Level level) {
        return level.dimension().location().getNamespace().equals(RAID_DENS);
    }
}
