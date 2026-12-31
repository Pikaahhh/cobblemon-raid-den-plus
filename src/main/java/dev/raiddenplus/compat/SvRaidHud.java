package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.status.PersistentStatusContainer;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.megafight.MegaRaids;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class SvRaidHud {
    static final int TIMER_SYNC_TICKS = 10;
    private static final int UPDATE_TICKS = 4;
    private static final int CLEARED_UPDATE_TICKS = 40;
    private static final double CLEARED_RANGE = 256;

    public record Boss(String name, int level, float healthShare, String status, boolean visible) implements CustomPacketPayload {
        public static final Type<Boss> TYPE = new Type<>(RaidDenPlus.id("sv_raid_boss"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Boss> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Boss::name,
                ByteBufCodecs.VAR_INT, Boss::level,
                ByteBufCodecs.FLOAT, Boss::healthShare,
                ByteBufCodecs.STRING_UTF8, Boss::status,
                ByteBufCodecs.BOOL, Boss::visible,
                Boss::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Timer(int ticksLeft, int maxTicks, boolean reviving, Map<String, Integer> statStages) implements CustomPacketPayload {
        public static final Type<Timer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_timer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Timer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Timer::ticksLeft,
                ByteBufCodecs.VAR_INT, Timer::maxTicks,
                ByteBufCodecs.BOOL, Timer::reviving,
                ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Timer::statStages,
                Timer::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Cleared(ResourceLocation dimension, List<BlockPos> crystals) implements CustomPacketPayload {
        public static final Type<Cleared> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cleared"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cleared> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Cleared::dimension,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Cleared::crystals,
                Cleared::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private record SentTimer(Timer timer, long sentAt) {}

    private static final Boss HIDDEN = new Boss("", 0, 0f, "", false);
    private static volatile int sendCheersAt;
    private static final Queue<ServerPlayer> REJOINED = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, Boss> SENT_BARS = new HashMap<>();
    private static final Map<UUID, SentTimer> SENT_TIMERS = new HashMap<>();
    private static final Map<UUID, Cleared> SENT_CLEARED = new HashMap<>();
    private static long currentTick;

    public static void register() {
        Packets.registerToClient(Timer.TYPE, Timer.CODEC);
        Packets.registerToClient(Boss.TYPE, Boss.CODEC);
        Packets.registerToClient(Cleared.TYPE, Cleared.CODEC);
        SvRaidTimer.register();
        SvRaidAllies.register();
        ServerTickEvents.END_SERVER_TICK.register(SvRaidHud::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                // The player isn't in the world yet at this point so wait for the next tick
                REJOINED.add(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            SENT_BARS.remove(id);
            SENT_TIMERS.remove(id);
            SENT_CLEARED.remove(id);
            SvRaidAllies.forget(id);
            sendCheersAt = server.getTickCount() + 10;
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SENT_BARS.clear();
            SENT_TIMERS.clear();
            SENT_CLEARED.clear();
            REJOINED.clear();
            sendCheersAt = 0;
        });
    }

    public static boolean shouldHideBossBars(RaidInstance raid) {
        return SvRaidAccess.isInOurDen(raid) || MegaRaids.isMegaRaid(raid);
    }

    private static void tick(MinecraftServer server) {
        currentTick++;
        SvRaidTimer.tick(server, currentTick);
        if (currentTick % UPDATE_TICKS == 0) updateHuds(server);
        if (currentTick % CLEARED_UPDATE_TICKS == 0) sendClearedCrystals(server);
        ServerPlayer player;
        while ((player = REJOINED.poll()) != null) {
            if (!player.hasDisconnected()) SvRaidAccess.onRejoin(player);
        }

        if (sendCheersAt == 0 || server.getTickCount() < sendCheersAt) return;
        sendCheersAt = 0;
        SvRaidCheer.sendStates();
    }

    private static void updateHuds(MinecraftServer server) {
        Set<UUID> inRaid = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            PokemonEntity boss = SvRaidAccess.getBoss(raid);
            if (!SvRaidAccess.isInOurDen(raid) || SvRaidAccess.isFinished(raid) || boss == null || SvRaidTimer.isOutOfTime(raid)) continue;
            List<PokemonBattle> battles = SvRaidAccess.getBattles(raid);
            int ticksLeft = Math.max(0, SvRaidAccess.getTime(raid));
            int maxTicks = SvRaidAccess.getMaxTime(raid);
            for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                if (player.level() != boss.level() || player.hasDisconnected()) continue;
                inRaid.add(player.getUUID());
                PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                BattlePokemon bossPokemon = null;
                if (battle != null && battles.contains(battle)) bossPokemon = getBossPokemon(battle);
                boolean knockedOut = RaidKnockouts.isKnockedOut(player);
                // Their own battle is over while they're knocked out so this uses someone else's
                if (knockedOut) {
                    for (PokemonBattle otherBattle : battles) {
                        if (bossPokemon == null && !otherBattle.getEnded()) bossPokemon = getBossPokemon(otherBattle);
                    }
                }
                if (bossPokemon != null) sendBossBar(player, boss, raid, bossPokemon, knockedOut);
                else if (!knockedOut) hideBossBar(player);
                sendTimer(player, new Timer(ticksLeft, maxTicks, SvRaidTimer.isReviving(player),
                        bossPokemon == null ? Map.of() : getStatStages(bossPokemon)));
                SvRaidAllies.sync(player, raid);
            }
        }

        for (UUID id : List.copyOf(SENT_TIMERS.keySet())) {
            if (inRaid.contains(id)) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                hideBossBar(player);
                Packets.send(player, new Timer(0, 0, false, Map.of()));
                SvRaidAllies.hideFrom(player);
            }
            SENT_TIMERS.remove(id);
            SENT_BARS.remove(id);
        }
    }

    public static @Nullable BattlePokemon getBossPokemon(PokemonBattle battle) {
        List<ActiveBattlePokemon> active = battle.getSide2().getActivePokemon();
        if (active.isEmpty()) return null;
        return active.getFirst().getBattlePokemon();
    }

    private static Map<String, Integer> getStatStages(BattlePokemon bossPokemon) {
        Map<String, Integer> statStages = new HashMap<>();
        bossPokemon.getStatChanges().forEach((stat, stage) -> {
            if (stage != null && stage != 0) statStages.put(stat.getShowdownId(), stage);
        });
        return statStages;
    }

    private static void sendTimer(ServerPlayer player, Timer newTimer) {
        SentTimer lastSent = SENT_TIMERS.get(player.getUUID());
        // The client counts down by itself so this only gets sent when that would be wrong
        boolean shouldSend = lastSent == null || currentTick - lastSent.sentAt >= TIMER_SYNC_TICKS
                || lastSent.timer.maxTicks != newTimer.maxTicks || lastSent.timer.reviving != newTimer.reviving
                || !lastSent.timer.statStages.equals(newTimer.statStages)
                || Math.abs(lastSent.timer.ticksLeft - (currentTick - lastSent.sentAt) - newTimer.ticksLeft) > UPDATE_TICKS * 2;
        if (!shouldSend || !ServerPlayNetworking.canSend(player, Timer.TYPE)) return;
        SENT_TIMERS.put(player.getUUID(), new SentTimer(newTimer, currentTick));
        ServerPlayNetworking.send(player, newTimer);
    }

    private static void sendBossBar(ServerPlayer player, PokemonEntity boss, RaidInstance raid, BattlePokemon bossPokemon,
            boolean knockedOut) {
        Component species = boss.getPokemon().getSpecies().getTranslatedName();
        String name;
        if (species.getContents() instanceof TranslatableContents translatable) name = translatable.getKey();
        else name = species.getString();
        PersistentStatusContainer status = bossPokemon.getEffectedPokemon().getStatus();
        float healthShare = SvRaidAccess.getHealthShare(raid);
        // The player's game thinks the raid is over if the bar hits 0
        if (knockedOut) healthShare = Math.max(0.001f, healthShare);
        Boss newBar = new Boss(name, boss.getPokemon().getLevel(), healthShare,
                status == null ? "" : status.getStatus().getShowdownName(), true);
        if (newBar.equals(SENT_BARS.get(player.getUUID())) || !ServerPlayNetworking.canSend(player, Boss.TYPE)) return;
        SENT_BARS.put(player.getUUID(), newBar);
        ServerPlayNetworking.send(player, newBar);
    }

    private static void hideBossBar(ServerPlayer player) {
        if (SENT_BARS.remove(player.getUUID()) != null) Packets.send(player, HIDDEN);
    }

    private static void sendClearedCrystals(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.serverLevel();
            List<BlockPos> beaten = new ArrayList<>();
            for (MapDens.Den den : DenRecords.get(level).getDens()) {
                BlockPos pos = den.pos();
                double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
                if (dx * dx + dz * dz > CLEARED_RANGE * CLEARED_RANGE) continue;
                if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) continue;
                BlockEntity crystal = level.getBlockEntity(pos);
                if (crystal != null && SvRaidAccess.hasCleared(player, crystal)) beaten.add(pos);
            }
            Cleared newCleared = new Cleared(level.dimension().location(), beaten);
            if (newCleared.equals(SENT_CLEARED.get(player.getUUID())) || !ServerPlayNetworking.canSend(player, Cleared.TYPE)) continue;
            SENT_CLEARED.put(player.getUUID(), newCleared);
            ServerPlayNetworking.send(player, newCleared);
        }
    }
}
