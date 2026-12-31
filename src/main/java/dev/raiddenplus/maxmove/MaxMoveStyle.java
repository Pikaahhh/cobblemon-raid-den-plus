package dev.raiddenplus.maxmove;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maxmove.MaxMoveFx.Move;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

// The battle waits for whoever's watching the longest version
public final class MaxMoveStyle {
    public record StylePacket(boolean usesOld) implements CustomPacketPayload {
        public static final Type<StylePacket> TYPE = new Type<>(RaidDenPlus.id("max_move_style"));
        public static final StreamCodec<ByteBuf, StylePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, StylePacket::usesOld,
                StylePacket::new);

        @Override public Type<StylePacket> type() { return TYPE; }
    }

    public record WaitPacket(int token, double seconds) implements CustomPacketPayload {
        public static final Type<WaitPacket> TYPE = new Type<>(RaidDenPlus.id("max_move_wait"));
        public static final StreamCodec<ByteBuf, WaitPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WaitPacket::token,
                ByteBufCodecs.DOUBLE, WaitPacket::seconds,
                WaitPacket::new);

        @Override public Type<WaitPacket> type() { return TYPE; }
    }

    private static final Set<UUID> OLD_STYLE_PLAYERS = ConcurrentHashMap.newKeySet();

    private MaxMoveStyle() {}

    static void register() {
        Packets.registerToClient(WaitPacket.TYPE, WaitPacket.CODEC);
        Packets.registerToServer(StylePacket.TYPE, StylePacket.CODEC, (told, sender) -> {
            UUID player = sender.getUUID();
            if (told.usesOld) OLD_STYLE_PLAYERS.add(player);
            else OLD_STYLE_PLAYERS.remove(player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> OLD_STYLE_PLAYERS.remove(event.getEntity().getUUID()));
    }

    private static double getLength(Move move, ServerPlayer player) {
        return MaxMoveList.findMove(move.id, OLD_STYLE_PLAYERS.contains(player.getUUID())).length;
    }

    static double getLongestLength(Move move, Collection<ServerPlayer> watching) {
        return watching.stream().mapToDouble(player -> getLength(move, player)).max().orElse(move.length);
    }

    static void sendWait(Move move, int token, double seconds, Collection<ServerPlayer> cameraPlayers) {
        for (ServerPlayer player : cameraPlayers) {
            if (getLength(move, player) < seconds - 1e-6) Packets.send(player, new WaitPacket(token, seconds));
        }
    }
}
