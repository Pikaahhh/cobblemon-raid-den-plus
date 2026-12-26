package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.interpreter.BattleContext;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMessagePacket;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.battle.RaidBattleState;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Keeps a knocked out raider in the battle until their next one starts. */
public final class RaidKnockouts {
    private static final int SAME = 40;
    private static final int NO_BATTLE = 160;
    private static final int LAST_LINES = 8;

    public record Keep(UUID battle, boolean on, String why) implements CustomPacketPayload {
        public static final Type<Keep> TYPE = new Type<>(RaidDenPlus.id("raid_battle_keep"));
        public static final StreamCodec<ByteBuf, Keep> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Keep::battle,
                ByteBufCodecs.BOOL, Keep::on, ByteBufCodecs.stringUtf8(128), Keep::why, Keep::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private record Told(String text, @Nullable PokemonBattle from, long at) {
    }

    static final class Down {
        final UUID id;
        final RaidInstance raid;
        final PokemonBattle battle;
        boolean cheered;
        private final List<Told> told = new ArrayList<>();
        private long up = -1;

        private Down(UUID id, RaidInstance raid, PokemonBattle battle) {
            this.id = id;
            this.raid = raid;
            this.battle = battle;
        }

        @Nullable
        ServerPlayer player() {
            return server == null ? null : server.getPlayerList().getPlayer(id);
        }
    }

    private record Before(RaidInstance raid, PokemonBattle battle) {
    }

    private static final Map<UUID, Down> DOWN = new LinkedHashMap<>();
    private static final Map<PokemonBattle, Before> AGAIN = new WeakHashMap<>();
    private static @Nullable MinecraftServer server;
    private static long now;

    private RaidKnockouts() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Keep.TYPE, Keep.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(RaidKnockouts::tick);
    }

    static void clear() {
        DOWN.clear();
        AGAIN.clear();
        server = null;
    }

    static void down(@Nullable ServerPlayer player, RaidInstance raid, PokemonBattle battle, boolean fainted) {
        if (player == null || !ServerPlayNetworking.canSend(player, Keep.TYPE)) return;
        Down down = new Down(player.getUUID(), raid, battle);
        down.cheered = !fainted || !MaxRaids.isMax(raid);
        List<Component> log = List.copyOf(battle.getChatLog());
        for (Component line : log.subList(Math.max(0, log.size() - LAST_LINES), log.size())) {
            down.told.add(new Told(line.getString(), battle, now));
        }
        DOWN.put(down.id, down);
        ServerPlayNetworking.send(player, new Keep(battle.getBattleId(), true, ""));
        RaidDenPlus.LOGGER.debug("{} {}: battle {} kept on their screen", player.getName().getString(),
                fainted ? "knocked out" : "starts over", shortened(battle));
    }

    static boolean kept(ServerPlayer player) {
        return DOWN.containsKey(player.getUUID());
    }

    static @Nullable RaidInstance again(PokemonBattle battle) {
        Before before = before(battle);
        return before == null ? null : before.raid();
    }

    private static @Nullable Before before(PokemonBattle battle) {
        Before before = AGAIN.get(battle);
        if (before != null || DOWN.isEmpty()) return before;
        for (UUID id : battle.getPlayerUUIDs()) {
            Down down = DOWN.get(id);
            if (down == null || down.battle == battle) continue;
            before = new Before(down.raid, down.battle);
            AGAIN.put(battle, before);
        }
        return before;
    }

    public static String read(PokemonBattle battle, String raw) {
        if (battle.getTurn() > 0 || !RaidEntryLines.starts(raw)) return raw;
        Before before = before(battle);
        if (before == null) return raw;
        RaidBattleState state = before.raid().getBattleState();
        var weather = before.battle().getContextManager().get(BattleContext.Type.WEATHER);
        var terrain = before.battle().getContextManager().get(BattleContext.Type.TERRAIN);
        List<String> out = new ArrayList<>();
        String kept = RaidEntryLines.without(raw, state.weather != null || weather != null && !weather.isEmpty(),
                state.terrain != null || terrain != null && !terrain.isEmpty(), out);
        for (String line : out) {
            if (line.startsWith("|-weather|") && state.weather == null)
                battle.getContextManager().add(weather.toArray(BattleContext[]::new));
            if (line.startsWith("|-fieldstart|") && state.terrain == null)
                battle.getContextManager().add(terrain.toArray(BattleContext[]::new));
        }
        RaidDenPlus.LOGGER.debug("Battle {} goes on: the boss's entry left out {}", shortened(battle), out);
        return kept;
    }

    static List<Down> in(RaidInstance raid) {
        if (DOWN.isEmpty()) return List.of();
        List<Down> out = new ArrayList<>();
        for (Down down : DOWN.values()) {
            if (down.raid == raid) out.add(down);
        }
        return out;
    }

    static void free(ServerPlayer player, String why) {
        Down down = DOWN.remove(player.getUUID());
        if (down == null) return;
        if (ServerPlayNetworking.canSend(player, Keep.TYPE))
            ServerPlayNetworking.send(player, new Keep(down.battle.getBattleId(), false, why));
        RaidDenPlus.LOGGER.debug("{}'s kept battle {} let go: {}", player.getName().getString(), shortened(down.battle), why);
    }

    private static void tick(MinecraftServer running) {
        server = running;
        now++;
        if (!AGAIN.isEmpty()) AGAIN.keySet().removeIf(PokemonBattle::getEnded);
        if (DOWN.isEmpty()) return;
        for (Down down : new ArrayList<>(DOWN.values())) {
            ServerPlayer player = down.player();
            if (player == null) {
                DOWN.remove(down.id);
                RaidDenPlus.LOGGER.debug("A kept battle {} forgotten: its raider has left the game", shortened(down.battle));
                continue;
            }
            if (!SvRaidAccess.active(down.raid) || SvRaidAccess.finished(down.raid) || SvRaidTimer.outOfTime(down.raid)) {
                free(player, "the raid is over");
                continue;
            }
            if (SvRaidTimer.raidOf(player) != down.raid) {
                free(player, "out of the raid");
                continue;
            }
            PokemonBattle on = BattleRegistry.getBattleByParticipatingPlayer(player);
            if (on != null && on != down.battle) {
                AGAIN.putIfAbsent(on, new Before(down.raid, down.battle));
                if (down.up < 0) down.up = now;
                if (RaidTurns.sharing(down.raid) && !RaidTurns.shared(on) && now - down.up < NO_BATTLE) continue;
                DOWN.remove(down.id);
                RaidDenPlus.LOGGER.debug("{}'s kept battle {} goes on as battle {}", player.getName().getString(), shortened(down.battle),
                        shortened(on));
                continue;
            }
            if (SvRaidTimer.reviving(player)) {
                down.up = -1;
                continue;
            }
            if (down.up < 0) down.up = now;
            if (now - down.up > NO_BATTLE) free(player, "no new battle came");
        }
    }

    static void relay(PokemonBattle battle, Component line) {
        if (DOWN.isEmpty()) return;
        RaidInstance raid = RaidTurns.raidOf(battle);
        if (raid == null) return;
        for (Down down : in(raid)) {
            if (down.battle != battle) tell(down, line, battle);
        }
    }

    static void say(RaidInstance raid, Component line) {
        if (RaidTurns.sharing(raid)) return;
        for (Down down : in(raid)) {
            tell(down, line, null);
        }
    }

    private static void tell(Down down, Component line, @Nullable PokemonBattle from) {
        String text = line.getString();
        down.told.removeIf(t -> now - t.at() > SAME);
        for (Told t : down.told) {
            if (t.from() != from && t.text().equals(text)) return;
        }
        down.told.add(new Told(text, from, now));
        send(down, line);
    }

    static void send(Down down, Component line) {
        ServerPlayer player = down.player();
        if (player == null) return;
        new BattleMessagePacket(line).sendToPlayer(player);
        RaidDenPlus.LOGGER.debug("To {} (knocked out): \"{}\"", player.getName().getString(), line.getString());
    }

    private static String shortened(PokemonBattle battle) {
        return battle.getBattleId().toString().substring(0, 8);
    }
}
