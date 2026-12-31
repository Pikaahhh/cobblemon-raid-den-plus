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
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.megafight.MegaRaids;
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

import java.util.*;

public final class BattleTrainers {
    private static final Map<UUID, int[]> SENT_IDS = new HashMap<>();
    private static MinecraftServer server;

    public record Trainers(int[] ids) implements CustomPacketPayload {
        public static final Type<Trainers> TYPE = new Type<>(RaidDenPlus.id("battle_trainers"));
        public static final StreamCodec<FriendlyByteBuf, Trainers> CODEC = StreamCodec.of((buf, t) -> buf.writeVarIntArray(t.ids),
                buf -> new Trainers(buf.readVarIntArray(4096)));

        @Override public Type<Trainers> type() { return TYPE; }
    }

    public static void register() {
        Packets.registerToClient(Trainers.TYPE, Trainers.CODEC);
        ArenaTransform.register();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            MinecraftServer currentServer = event.getServer();
            server = currentServer;
            if (currentServer.getTickCount() % 5 == 0) sendTrainers(currentServer);
        });

        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.NORMAL, event -> {
            if (server != null && server.isSameThread()) sendTrainers(server);
            return Unit.INSTANCE;
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT_IDS.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            SENT_IDS.clear();
            server = null;
        });
    }

    private static void sendTrainers(MinecraftServer server) {
        Set<LivingEntity> trainers = new LinkedHashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (battle == null || battle.getEnded() || !isHeldInPlace(battle)) continue;
            for (BattleActor actor : battle.getActors()) {
                if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() instanceof Player trainer
                        && !trainer.isRemoved()) {
                    trainers.add(trainer);
                }
            }
        }

        trainers.addAll(SvRaidHelpers.getTrainers());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int[] ids = trainers.stream().filter(entity -> entity.level() == player.level()).mapToInt(LivingEntity::getId).toArray();
            if (Arrays.equals(ids, SENT_IDS.put(player.getUUID(), ids))) continue;
            Packets.send(player, new Trainers(ids));
        }
    }

    public static boolean isHeldInPlace(PokemonBattle battle) {
        boolean hasPlayer = false;
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof EntityBackedBattleActor<?> backed) || !(backed.getEntity() instanceof ServerPlayer player)) continue;
            if (!BattleHold.isLocked(player)) return false;
            hasPlayer = true;
        }
        return hasPlayer;
    }

    public static boolean isInRaidDen(Entity entity) {
        return isInRaidDen(entity.level()) && !StandardDens.isInStandardDen(entity) && !MegaRaids.isInArena(entity);
    }

    public static boolean isInRaidDen(Level level) {
        return level.dimension().location().getNamespace().equals("cobblemonraiddens") && !StandardDens.isInStandardDen(level, null)
                && !MegaRaids.isInArena(level, null);
    }
}
