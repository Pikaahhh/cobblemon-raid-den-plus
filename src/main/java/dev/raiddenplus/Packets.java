package dev.raiddenplus;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The mod's network payloads, registered in one place. */
public final class Packets {
    private static final List<Channel<?>> CHANNELS = new ArrayList<>();
    private static final Map<CustomPacketPayload.Type<?>, BiConsumer<?, ServerPlayer>> SERVER_HANDLERS = new ConcurrentHashMap<>();
    private static final Map<CustomPacketPayload.Type<?>, Consumer<?>> CLIENT_HANDLERS = new ConcurrentHashMap<>();
    private static boolean registered;

    private Packets() {
    }

    public static <T extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        add(new Channel<>(type, codec, true));
    }

    public static <T extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        add(new Channel<>(type, codec, false));
    }

    public static <T extends CustomPacketPayload> void onServer(CustomPacketPayload.Type<T> type, BiConsumer<T, ServerPlayer> handler) {
        SERVER_HANDLERS.put(type, handler);
    }

    public static <T extends CustomPacketPayload> void onClient(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        CLIENT_HANDLERS.put(type, handler);
    }

    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection != null && player.connection.hasChannel(type);
    }

    private static synchronized void add(Channel<?> channel) {
        if (registered) throw new IllegalStateException("Payload " + channel.type().id() + " declared after the payloads were registered");
        CHANNELS.add(channel);
    }

    static synchronized void register(RegisterPayloadHandlersEvent event) {
        registered = true;
        PayloadRegistrar registrar = event.registrar("1").optional();
        for (Channel<?> channel : CHANNELS) {
            channel.register(registrar);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void handleOnServer(T payload, IPayloadContext context) {
        BiConsumer<T, ServerPlayer> handler = (BiConsumer<T, ServerPlayer>) SERVER_HANDLERS.get(payload.type());
        if (handler != null && context.player() instanceof ServerPlayer player) handler.accept(payload, player);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void handleOnClient(T payload, IPayloadContext context) {
        Consumer<T> handler = (Consumer<T>) CLIENT_HANDLERS.get(payload.type());
        if (handler != null) handler.accept(payload);
    }

    private record Channel<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec, boolean toClient) {
        void register(PayloadRegistrar registrar) {
            if (toClient) {
                registrar.playToClient(type, codec, Packets::handleOnClient);
            } else {
                registrar.playToServer(type, codec, Packets::handleOnServer);
            }
        }
    }
}
