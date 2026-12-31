package dev.raiddenplus;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// NeoForge only takes packets in its own event so they're kept here until then
public final class Packets {
    private static final List<Consumer<PayloadRegistrar>> REGISTRATIONS = new ArrayList<>();
    private static final Map<CustomPacketPayload.Type<?>, Consumer<?>> CLIENT_HANDLERS = new HashMap<>();

    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> void registerToClient(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        REGISTRATIONS.add(registrar -> registrar.playToClient(type, codec,
                (packet, context) -> ((Consumer<T>) CLIENT_HANDLERS.get(type)).accept(packet)));
    }

    // This is separate from registerToClient because a server doesn't have the classes for it
    public static <T extends CustomPacketPayload> void setClientHandler(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        CLIENT_HANDLERS.put(type, handler);
    }

    public static <T extends CustomPacketPayload> void registerToServer(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) {
        REGISTRATIONS.add(registrar -> registrar.playToServer(type, codec,
                (packet, context) -> handler.accept(packet, (ServerPlayer) context.player())));
    }

    static void register(RegisterPayloadHandlersEvent event) {
        // Players can still join without the mod or with an older version
        PayloadRegistrar registrar = event.registrar("1").optional();
        REGISTRATIONS.forEach(registration -> registration.accept(registrar));
    }

    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection != null && player.connection.hasChannel(type);
    }

    public static void send(ServerPlayer player, CustomPacketPayload packet) {
        if (canSend(player, packet.type())) PacketDistributor.sendToPlayer(player, packet);
    }

    public static List<ServerPlayer> getTrackingPlayers(Entity entity) {
        ChunkMap.TrackedEntity tracked = null;
        if (entity.level() instanceof ServerLevel level) {
            tracked = level.getChunkSource().chunkMap.entityMap.get(entity.getId());
        }
        if (tracked == null) return List.of();
        return tracked.seenBy.stream().map(ServerPlayerConnection::getPlayer).toList();
    }
}
