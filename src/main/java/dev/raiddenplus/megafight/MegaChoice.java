package dev.raiddenplus.megafight;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.config.MegaBattle;
import dev.raiddenplus.config.RaidsConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
        Packets.registerToServer(Wants.TYPE, Wants.CODEC, (payload, player) -> {
            REAL_TIME_BY_HOST.put(player.getUUID(), payload.realTime());
            SvRaidLobby.onBattleModeChanged(player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> REAL_TIME_BY_HOST.remove(event.getEntity().getUUID()));
    }

    public static boolean isRealTime(@Nullable UUID host) {
        RaidsConfig.reloadIfChanged();
        MegaBattle serverSetting = RaidsConfig.zaBattleInMegaRaid();
        if (serverSetting.isForced() || host == null) return serverSetting.isOn();
        return REAL_TIME_BY_HOST.getOrDefault(host, true);
    }
}
