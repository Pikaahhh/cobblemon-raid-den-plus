package dev.raiddenplus.megafight;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.config.MegaBattle;
import dev.raiddenplus.config.RaidsConfig;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MegaChoice {
    public record Wants(boolean realTime) implements CustomPacketPayload {
        public static final Type<Wants> TYPE = new Type<>(RaidDenPlus.id("mega_battle_choice"));
        public static final StreamCodec<ByteBuf, Wants> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Wants::realTime,
                Wants::new);

        @Override public Type<Wants> type() { return TYPE; }
    }

    private static final Map<UUID, Boolean> REAL_TIME_BY_HOST = new ConcurrentHashMap<>();

    private MegaChoice() {}

    static void register() {
        Packets.registerToServer(Wants.TYPE, Wants.CODEC, (payload, context) -> {
            REAL_TIME_BY_HOST.put(context.player().getUUID(), payload.realTime());
            SvRaidLobby.onBattleModeChanged(context.player());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> REAL_TIME_BY_HOST.remove(handler.getPlayer().getUUID()));
    }

    public static boolean isRealTime(@Nullable UUID host) {
        RaidsConfig.reloadIfChanged();
        MegaBattle serverSetting = RaidsConfig.zaBattleInMegaRaid();
        if (serverSetting.isForced() || host == null) return serverSetting.isOn();
        return REAL_TIME_BY_HOST.getOrDefault(host, true);
    }
}
