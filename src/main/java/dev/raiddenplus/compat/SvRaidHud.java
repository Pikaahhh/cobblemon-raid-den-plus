package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Server side of the raid battle HUD in the Scarlet/Violet dens, and of which crystals each player has beaten.
 * <ul>
 * <li>Boss HP bar (Boss, drawn by SvRaidHudClient in a Scarlet/Violet style): each raider in one of our dens gets the boss's name
 *     and level, the raid's shared HP (Raid Dens' currentHealth / maxHealth) and its major status in their own battle, resent when
 *     anything changes (checked every CHECK ticks) and hidden when their battle ends. Raid Dens' own boss and timer bars are never
 *     shown in our dens (hidesBossBars, RaidInstanceMixin); its overlay, logs and health bars, and Cobblemon's tile for the boss
 *     (RaidBossTileMixin), are hidden on the client.</li>
 * <li>Timer (Timer, drawn by SvRaidHudClient): ticks left and total from SvRaidTimer, whether the player is waiting to revive, and
 *     the boss's stat stages. Sent every SYNC ticks, with the client counting down in between, and straight away when it jumps
 *     (time lost to a faint).</li>
 * <li>Beaten crystals (Cleared): Raid Dens tracks who cleared each crystal (RaidHelper.hasClearedRaid, reset with its next boss)
 *     and already refuses them. Every CLEARED_EVERY ticks each player is sent the crystals they've cleared within CLEARED_REACH
 *     blocks (from maps.DenRecords, loaded chunks only), and their client draws just those greyed out. Everyone else sees them as
 *     normal. Raid Dens' shutdown after max_clears is disabled (RaidClearsMixin), so a beaten crystal stays up for everyone else.</li>
 * </ul>
 */
public final class SvRaidHud {
    static final int CHECK = 4, SYNC = 10, CLEARED_EVERY = 40;
    private static final double CLEARED_REACH = 256;

    /**
     * Server to client: the raid boss's bar (species name key, level, the raid's shared HP from 0 to 1, major status). shown false
     * hides it.
     */
    public record Boss(String name, int level, float hp, String status, boolean shown) implements CustomPacketPayload {
        public static final Type<Boss> TYPE = new Type<>(RaidDenPlus.id("sv_raid_boss"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Boss> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Boss::name, ByteBufCodecs.VAR_INT, Boss::level, ByteBufCodecs.FLOAT, Boss::hp,
                ByteBufCodecs.STRING_UTF8, Boss::status, ByteBufCodecs.BOOL, Boss::shown, Boss::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server to client: the raid timer's ticks left out of max (max 0 hides it), whether the player is waiting to revive, and the
     * boss's stat stages in their battle (Showdown stat ids to -6..6).
     */
    public record Timer(int left, int max, boolean reviving, Map<String, Integer> stages) implements CustomPacketPayload {
        public static final Type<Timer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_timer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Timer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Timer::left, ByteBufCodecs.VAR_INT, Timer::max, ByteBufCodecs.BOOL, Timer::reviving,
                ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Timer::stages, Timer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: the crystals in that dimension this player has beaten. */
    public record Cleared(ResourceLocation dimension, List<BlockPos> crystals) implements CustomPacketPayload {
        public static final Type<Cleared> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cleared"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cleared> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Cleared::dimension, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Cleared::crystals, Cleared::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private record Bar(int entity, String name, int level, float hp, String status) {
    }

    private record Sent(int left, int max, boolean reviving, Map<String, Integer> stages, long at) {
    }

    /** The tick at which to recheck who is left in the raids after someone logged out, or 0 for none. */
    private static volatile int leftAt;
    /** Players just logged in. */
    private static final Queue<ServerPlayer> BACK = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, Bar> BARS = new HashMap<>();
    private static final Map<UUID, Sent> TIMERS = new HashMap<>();
    private static final Map<UUID, Cleared> CLEARED = new HashMap<>();
    private static long tick;

    public static void register() {
        Packets.toClient(Timer.TYPE, Timer.CODEC);
        Packets.toClient(Boss.TYPE, Boss.CODEC);
        Packets.toClient(Cleared.TYPE, Cleared.CODEC);
        SvRaidTimer.register();
        SvRaidAllies.register();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SvRaidHud.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            for (ServerPlayer player; (player = BACK.poll()) != null; ) if (!player.hasDisconnected()) SvRaidAccess.rejoined(player);   // after Raid Dens' own join handling
            if (leftAt == 0 || event.getServer().getTickCount() < leftAt) return;
            leftAt = 0;
            SvRaidCheer.refresh();
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> BACK.add((ServerPlayer) event.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            UUID id = event.getEntity().getUUID();
            BARS.remove(id);
            TIMERS.remove(id);
            CLEARED.remove(id);
            SvRaidAllies.gone(id);
            leftAt = event.getEntity().getServer().getTickCount() + 10;
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            BARS.clear();
            TIMERS.clear();
            CLEARED.clear();
            BACK.clear();
            leftAt = 0;
        });
    }

    /** Whether Raid Dens' own boss and timer bars should be hidden because our bar replaces them (RaidInstanceMixin). */
    public static boolean hidesBossBars(RaidInstance raid) {
        return SvRaidAccess.ours(raid);
    }


    private static void tick(MinecraftServer server) {
        tick++;
        SvRaidTimer.tick(server, tick);
        if (tick % CHECK == 0) hud(server);
        if (tick % CLEARED_EVERY == 0) cleared(server);
    }

    private static void hud(MinecraftServer server) {
        Set<UUID> shown = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.raids()) {
            if (!SvRaidAccess.ours(raid) || SvRaidAccess.finished(raid)) continue;
            PokemonEntity boss = SvRaidAccess.boss(raid);
            if (boss == null) continue;
            List<PokemonBattle> battles = SvRaidAccess.battles(raid);
            int left = Math.max(0, SvRaidAccess.time(raid)), max = SvRaidAccess.maxTime(raid);
            boolean out = SvRaidTimer.outOfTime(raid);
            for (ServerPlayer player : SvRaidAccess.players(raid)) {
                if (player.level() != boss.level() || player.hasDisconnected()) continue;
                UUID id = player.getUUID();
                PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
                BattlePokemon foe = battle != null && battles.contains(battle) ? foe(battle) : null;
                boolean reviving = SvRaidTimer.reviving(player);
                if (out) continue;
                shown.add(id);
                if (foe != null) bar(player, boss, raid, foe);
                else hideBar(player);
                timer(player, left, max, reviving, foe == null ? Map.of() : stages(foe));
                SvRaidAllies.sync(player, raid);
            }
        }
        for (UUID id : List.copyOf(TIMERS.keySet())) {
            if (shown.contains(id)) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                hideBar(player);
                if (Packets.canSend(player, Timer.TYPE)) PacketDistributor.sendToPlayer(player, new Timer(0, 0, false, Map.of()));
                SvRaidAllies.away(player);
                RaidDenPlus.LOGGER.debug("{}: timer and boss bar away", player.getName().getString());
            }
            TIMERS.remove(id);
            BARS.remove(id);
        }
    }

    private static BattlePokemon foe(PokemonBattle battle) {
        List<ActiveBattlePokemon> active = battle.getSide2().getActivePokemon();
        return active.isEmpty() ? null : active.getFirst().getBattlePokemon();
    }

    private static Map<String, Integer> stages(BattlePokemon foe) {
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<Stat, Integer> each : foe.getStatChanges().entrySet()) {
            if (each.getValue() != null && each.getValue() != 0) out.put(each.getKey().getShowdownId(), each.getValue());
        }
        return out;
    }

    private static void timer(ServerPlayer player, int left, int max, boolean reviving, Map<String, Integer> stages) {
        Sent last = TIMERS.get(player.getUUID());
        boolean due = last == null || tick - last.at >= SYNC || last.max != max || last.reviving != reviving || !last.stages.equals(stages)
                || Math.abs((last.left - (tick - last.at)) - left) > CHECK * 2;
        if (!due || !Packets.canSend(player, Timer.TYPE)) return;
        if (last == null) RaidDenPlus.LOGGER.debug("{}: timer {} of {} s", player.getName().getString(), left / 20, max / 20);
        TIMERS.put(player.getUUID(), new Sent(left, max, reviving, Map.copyOf(stages), tick));
        PacketDistributor.sendToPlayer(player, new Timer(left, max, reviving, stages));
    }

    private static void bar(ServerPlayer player, PokemonEntity boss, RaidInstance raid, BattlePokemon foe) {
        Component species = boss.getPokemon().getSpecies().getTranslatedName();
        String name = species.getContents() instanceof TranslatableContents key ? key.getKey() : species.getString();
        PersistentStatusContainer status = foe.getEffectedPokemon().getStatus();
        Bar now = new Bar(boss.getId(), name, boss.getPokemon().getLevel(), SvRaidAccess.hp(raid),
                status == null ? "" : status.getStatus().getShowdownName());
        Bar last = BARS.get(player.getUUID());
        if (now.equals(last)) return;
        if (send(player, now, true)) {
            if (last == null) RaidDenPlus.LOGGER.debug("{}: boss bar for {} Lv.{} at {}%", player.getName().getString(), name, now.level(),
                    Math.round(now.hp() * 1000) / 10.0);
            BARS.put(player.getUUID(), now);
        }
    }

    private static void hideBar(ServerPlayer player) {
        Bar last = BARS.remove(player.getUUID());
        if (last != null) send(player, last, false);
    }

    /** Sends our boss bar to this player, or hides it when shown is false. Returns false when their client can't receive it. */
    private static boolean send(ServerPlayer player, Bar bar, boolean shown) {
        if (!Packets.canSend(player, Boss.TYPE)) return false;
        PacketDistributor.sendToPlayer(player, shown ? new Boss(bar.name(), bar.level(), bar.hp(), bar.status(), true) : new Boss("", 0, 0f, "", false));
        return true;
    }

    private static void cleared(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.serverLevel();
            List<BlockPos> beaten = new ArrayList<>();
            for (MapDens.Den den : DenRecords.get(level).dens()) {
                BlockPos pos = den.pos();
                double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
                if (dx * dx + dz * dz > CLEARED_REACH * CLEARED_REACH) continue;
                if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) continue;
                BlockEntity crystal = level.getBlockEntity(pos);
                if (crystal != null && SvRaidAccess.cleared(player, crystal)) beaten.add(pos);
            }
            Cleared now = new Cleared(level.dimension().location(), List.copyOf(beaten));
            Cleared last = CLEARED.get(player.getUUID());
            if (now.equals(last) || !Packets.canSend(player, Cleared.TYPE)) continue;
            CLEARED.put(player.getUUID(), now);
            PacketDistributor.sendToPlayer(player, now);
            if (last != null || !beaten.isEmpty()) {
                RaidDenPlus.LOGGER.debug("{}: {} beaten crystal(s) near them in {} {}", player.getName().getString(), beaten.size(),
                        now.dimension(), beaten);
            }
        }
    }
}
