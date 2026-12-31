package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.interpreter.BattleContext;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMessagePacket;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.battle.RaidBattleState;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class RaidKnockouts {
    private static final int SAME_LINE_TICKS = 40;
    private static final int NO_BATTLE_TICKS = 160;
    private static final int REMEMBERED_LINES = 8;

    public record KeepBattlePacket(UUID battle, boolean keeping, String reason) implements CustomPacketPayload {
        public static final Type<KeepBattlePacket> TYPE = new Type<>(RaidDenPlus.id("raid_battle_keep"));
        public static final StreamCodec<ByteBuf, KeepBattlePacket> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, KeepBattlePacket::battle,
                ByteBufCodecs.BOOL, KeepBattlePacket::keeping,
                ByteBufCodecs.stringUtf8(128), KeepBattlePacket::reason,
                KeepBattlePacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private record SentLine(String text, @Nullable PokemonBattle from, long sentAt) {}

    static final class KnockedOutRaider {
        final UUID playerId;
        final RaidInstance raid;
        final PokemonBattle battle;
        boolean cheerUsed;
        private final List<SentLine> sentLines = new ArrayList<>();
        private long upSince = -1;

        private KnockedOutRaider(UUID playerId, RaidInstance raid, PokemonBattle battle) {
            this.playerId = playerId;
            this.raid = raid;
            this.battle = battle;
        }

        @Nullable
        ServerPlayer getPlayer() {
            if (server == null) return null;
            return server.getPlayerList().getPlayer(playerId);
        }
    }

    private static final Map<UUID, KnockedOutRaider> KNOCKED_OUT = new LinkedHashMap<>();
    // Raiders who were knocked out last battle. The key is the next battle they go into
    private static final Map<PokemonBattle, KnockedOutRaider> PREVIOUS_KNOCKOUTS = new WeakHashMap<>();
    private static @Nullable MinecraftServer server;
    private static long currentTick;

    static void register() {
        Packets.registerToClient(KeepBattlePacket.TYPE, KeepBattlePacket.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
    }

    static void clear() {
        KNOCKED_OUT.clear();
        PREVIOUS_KNOCKOUTS.clear();
        server = null;
    }

    static void onKnockedOut(@Nullable ServerPlayer player, RaidInstance raid, PokemonBattle battle, boolean fainted) {
        if (player == null || !Packets.canSend(player, KeepBattlePacket.TYPE)) return;
        KnockedOutRaider down = new KnockedOutRaider(player.getUUID(), raid, battle);
        down.cheerUsed = !fainted || !MaxRaids.isMax(raid);
        List<Component> log = List.copyOf(battle.getChatLog());
        for (Component line : log.subList(Math.max(0, log.size() - REMEMBERED_LINES), log.size())) {
            down.sentLines.add(new SentLine(line.getString(), battle, currentTick));
        }
        KNOCKED_OUT.put(down.playerId, down);
        PacketDistributor.sendToPlayer(player, new KeepBattlePacket(battle.getBattleId(), true, ""));
    }

    static boolean isKnockedOut(ServerPlayer player) { return KNOCKED_OUT.containsKey(player.getUUID()); }

    static @Nullable RaidInstance getKnockoutRaid(PokemonBattle battle) {
        KnockedOutRaider previous = getPreviousKnockout(battle);
        if (previous == null) return null;
        return previous.raid;
    }

    private static @Nullable KnockedOutRaider getPreviousKnockout(PokemonBattle battle) {
        KnockedOutRaider previous = PREVIOUS_KNOCKOUTS.get(battle);
        if (previous != null || KNOCKED_OUT.isEmpty()) return previous;
        for (UUID id : battle.getPlayerUUIDs()) {
            KnockedOutRaider down = KNOCKED_OUT.get(id);
            if (down != null && down.battle != battle) previous = down;
        }
        if (previous != null) PREVIOUS_KNOCKOUTS.put(battle, previous);
        return previous;
    }

    public static String removeRepeatedEntry(PokemonBattle battle, String raw) {
        if (battle.getTurn() > 0 || !RaidEntryLines.isBattleStart(raw)) return raw;

        KnockedOutRaider previous = getPreviousKnockout(battle);
        if (previous == null) return raw;
        RaidBattleState state = previous.raid.getBattleState();
        var weather = previous.battle.getContextManager().get(BattleContext.Type.WEATHER);
        var terrain = previous.battle.getContextManager().get(BattleContext.Type.TERRAIN);
        List<String> removed = new ArrayList<>();
        String kept = RaidEntryLines.removeBossEntry(raw, state.weather != null || weather != null && !weather.isEmpty(),
                state.terrain != null || terrain != null && !terrain.isEmpty(), removed);
        for (String line : removed) {
            if (line.startsWith("|-weather|") && state.weather == null) {
                battle.getContextManager().add(weather.toArray(BattleContext[]::new));
            }
            if (line.startsWith("|-fieldstart|") && state.terrain == null) {
                battle.getContextManager().add(terrain.toArray(BattleContext[]::new));
            }
        }
        return kept;
    }

    static List<KnockedOutRaider> getKnockedOut(@Nullable RaidInstance raid) {
        return KNOCKED_OUT.values().stream().filter(down -> down.raid == raid).toList();
    }

    static void release(ServerPlayer player, String reason) {
        KnockedOutRaider down = KNOCKED_OUT.remove(player.getUUID());
        if (down != null) Packets.send(player, new KeepBattlePacket(down.battle.getBattleId(), false, reason));
    }

    private static void tick(MinecraftServer runningServer) {
        server = runningServer;
        currentTick++;
        PREVIOUS_KNOCKOUTS.keySet().removeIf(PokemonBattle::getEnded);
        for (KnockedOutRaider down : List.copyOf(KNOCKED_OUT.values())) {
            ServerPlayer player = down.getPlayer();
            PokemonBattle currentBattle = null;
            if (player != null) currentBattle = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (player == null) KNOCKED_OUT.remove(down.playerId);
            else if (!SvRaidAccess.isActive(down.raid) || SvRaidTimer.isOutOfTime(down.raid)) release(player, "the raid is over");
            else if (SvRaidTimer.getRaid(player) != down.raid) release(player, "out of the raid");
            else if (currentBattle != null && currentBattle != down.battle) {
                PREVIOUS_KNOCKOUTS.putIfAbsent(currentBattle, down);
                if (down.upSince < 0) down.upSince = currentTick;
                if (!RaidTurns.isSharing(down.raid) || RaidTurns.isShared(currentBattle) || currentTick - down.upSince >= NO_BATTLE_TICKS) {
                    KNOCKED_OUT.remove(down.playerId);
                }
            } else if (SvRaidTimer.isReviving(player)) {
                down.upSince = -1;
            } else {
                if (down.upSince < 0) down.upSince = currentTick;
                if (currentTick - down.upSince > NO_BATTLE_TICKS) release(player, "no new battle came");
            }
        }
    }

    static void relayLine(PokemonBattle battle, Component line) {
        if (KNOCKED_OUT.isEmpty()) return;
        for (KnockedOutRaider down : getKnockedOut(RaidTurns.getRaid(battle))) if (down.battle != battle) sendOnce(down, line, battle);
    }

    static void sendToKnockedOut(RaidInstance raid, Component line) {
        if (RaidTurns.isSharing(raid)) return;
        for (KnockedOutRaider down : getKnockedOut(raid)) sendOnce(down, line, null);
    }

    // Every battle in the raid sends these but only the first one gets used
    private static void sendOnce(KnockedOutRaider down, Component line, @Nullable PokemonBattle from) {
        String text = line.getString();
        down.sentLines.removeIf(sent -> currentTick - sent.sentAt() > SAME_LINE_TICKS);
        if (down.sentLines.stream().anyMatch(sent -> sent.from() != from && sent.text().equals(text))) return;
        down.sentLines.add(new SentLine(text, from, currentTick));
        sendLine(down, line);
    }

    static void sendLine(KnockedOutRaider down, Component line) {
        ServerPlayer player = down.getPlayer();
        if (player != null) new BattleMessagePacket(line).sendToPlayer(player);
    }
}
