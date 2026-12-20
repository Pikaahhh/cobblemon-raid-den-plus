package dev.raiddenplus.maxmove;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maxmove.old.OldMaxMoves;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which set of Max Move animations a player sees, the current ones (MaxMoveList) or the old ones (old.OldMaxMoves). It's each
 * player's own setting (config.RaidsConfig), so players in one battle may see different ones.
 * <p>The two sets differ in length, so each client tells the server its choice (Told) and a battle is held for the longest
 * animation among those watching. A player whose own is shorter is told how long to keep its last shot (Wait).
 */
public final class MaxMoveStyle {
    /** Client to server: whether this player sees the old animations. Sent on joining and when it changes. */
    public record Told(boolean old) implements CustomPacketPayload {
        public static final Type<Told> TYPE = new Type<>(RaidDenPlus.id("max_move_style"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Told> CODEC = StreamCodec.of((buf, p) -> buf.writeBoolean(p.old), buf -> new Told(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server to client, just before the Play with that token: the battle waits this many seconds, longer than the player's own
     * animation.
     */
    public record Wait(int token, double seconds) implements CustomPacketPayload {
        public static final Type<Wait> TYPE = new Type<>(RaidDenPlus.id("max_move_wait"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Wait> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.token);
            buf.writeDouble(p.seconds);
        }, buf -> new Wait(buf.readVarInt(), buf.readDouble()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The online players who see the old animations (server side). */
    private static final Set<UUID> OLD = ConcurrentHashMap.newKeySet();

    private MaxMoveStyle() {
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Told.TYPE, Told.CODEC);
        PayloadTypeRegistry.playS2C().register(Wait.TYPE, Wait.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Told.TYPE, (told, context) -> {
            ServerPlayer player = context.player();
            if (told.old ? OLD.add(player.getUUID()) : OLD.remove(player.getUUID())) {
                RaidDenPlus.LOGGER.debug("{} sees the {} Max Move animations", player.getName().getString(), told.old ? "old" : "current");
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OLD.remove(handler.player.getUUID()));
    }

    /** The move for a Showdown id in the old set or the current one, or null. */
    public static MaxMoveFx.Move of(String id, boolean old) {
        return old ? OldMaxMoves.of(id) : MaxMoveList.of(id);
    }

    /** How long this player's animation of a move is, in seconds. */
    private static double length(MaxMoveFx.Move m, ServerPlayer p) {
        MaxMoveFx.Move own = of(m.id, OLD.contains(p.getUUID()));
        return own == null ? m.length : own.length;
    }

    /** The longest of the watchers' animations of a move, in seconds, or the current one's when nobody watches. */
    static double seconds(MaxMoveFx.Move m, Collection<ServerPlayer> watching) {
        return watching.stream().mapToDouble(p -> length(m, p)).max().orElse(m.length);
    }

    /** Tells those whose own animation ends before seconds that the battle waits until then. */
    static void wait(MaxMoveFx.Move m, int token, double seconds, Collection<ServerPlayer> cam) {
        for (ServerPlayer p : cam) {
            if (length(m, p) >= seconds - 1e-6 || !ServerPlayNetworking.canSend(p, Wait.TYPE)) continue;
            ServerPlayNetworking.send(p, new Wait(token, seconds));
            RaidDenPlus.LOGGER.debug("{}: {} sees the old one, {} s long, and is held with the others to {} s", m.name, p.getName().getString(),
                    String.format(Locale.ROOT, "%.1f", length(m, p)), String.format(Locale.ROOT, "%.1f", seconds));
        }
    }
}
