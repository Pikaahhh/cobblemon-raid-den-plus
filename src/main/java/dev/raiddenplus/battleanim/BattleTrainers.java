package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.battles.BattleRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaTransform;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidHelpers;
import dev.raiddenplus.megafight.MegaRaids;
import kotlin.Unit;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tells clients which entities are trainers in an ongoing battle, for BattleAnims. */
public final class BattleTrainers {
    static final int EVERY = 5;
    private static final String RAID_DENS = "cobblemonraiddens";
    private static final Map<UUID, Trainers> SENT = new HashMap<>();
    private static MinecraftServer server;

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
        PayloadTypeRegistry.playS2C().register(Trainers.TYPE, Trainers.CODEC);
        ArenaTransform.init();
        ServerTickEvents.END_SERVER_TICK.register(BattleTrainers::tick);
        CobblemonEvents.BATTLE_STARTED_POST.subscribe(Priority.NORMAL, event -> {
            if (server != null && server.isSameThread()) send(server);
            return Unit.INSTANCE;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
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
        trainers.addAll(SvRaidHelpers.trainers());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Trainers now = new Trainers(trainers.stream().filter(e -> e.level() == player.level()).mapToInt(LivingEntity::getId).toArray());
            if (now.same(SENT.get(player.getUUID()))) continue;
            SENT.put(player.getUUID(), now);
            if (ServerPlayNetworking.canSend(player, Trainers.TYPE)) ServerPlayNetworking.send(player, now);
        }
    }

    public static boolean held(PokemonBattle battle) {
        boolean any = false;
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof EntityBackedBattleActor<?> backed) || !(backed.getEntity() instanceof ServerPlayer player)) continue;
            if (!BattleHold.locked(player)) return false;
            any = true;
        }
        return any;
    }

    public static boolean inRaidDen(Entity entity) {
        return inRaidDen(entity.level()) && !StandardDens.at(entity) && !MegaRaids.at(entity);
    }

    public static boolean inRaidDen(Level level) {
        return level.dimension().location().getNamespace().equals(RAID_DENS) && !StandardDens.at(level, null) && !MegaRaids.at(level, null);
    }
}
