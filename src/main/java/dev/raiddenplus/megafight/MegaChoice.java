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
        Packets.toServer(Wants.TYPE, Wants.CODEC);
        Packets.onServer(Wants.TYPE, (payload, player) -> {
            WANTS.put(player.getUUID(), payload.za());
            SvRaidLobby.battleChanged(player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> WANTS.remove(event.getEntity().getUUID()));
    }

    public static boolean za(@Nullable UUID host) {
        RaidsConfig.reread();
        MegaBattle server = RaidsConfig.zaBattleInMegaRaid();
        return server.forced() || host == null ? server.on() : WANTS.getOrDefault(host, true);
    }
}
