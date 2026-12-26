package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.config.MegaBattle;
import dev.raiddenplus.config.RaidsConfig;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Which kind of battle a Mega raid is. */
public final class MegaChoice {
    public record Wants(boolean za) implements CustomPacketPayload {
        public static final Type<Wants> TYPE = new Type<>(RaidDenPlus.id("mega_battle_choice"));
        public static final StreamCodec<ByteBuf, Wants> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Wants::za, Wants::new);

        @Override
        public Type<Wants> type() {
            return TYPE;
        }
    }

    private static final Map<UUID, Boolean> WANTS = new ConcurrentHashMap<>();

    private MegaChoice() {
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Wants.TYPE, Wants.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Wants.TYPE, (payload, context) -> {
            WANTS.put(context.player().getUUID(), payload.za());
            SvRaidLobby.battleChanged(context.player());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WANTS.remove(handler.getPlayer().getUUID()));
    }

    public static boolean za(@Nullable UUID host) {
        RaidsConfig.reread();
        MegaBattle server = RaidsConfig.zaBattleInMegaRaid();
        return server.forced() || host == null ? server.on() : WANTS.getOrDefault(host, true);
    }
}
