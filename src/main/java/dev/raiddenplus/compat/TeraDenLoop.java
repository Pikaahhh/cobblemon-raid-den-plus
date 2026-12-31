package dev.raiddenplus.compat;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public final class TeraDenLoop {
    private static final double SYNC_RANGE = 48;
    private static final Map<UUID, Dens> LAST_SENT = new HashMap<>();

    public record Dens(ResourceLocation dimension, List<BlockPos> dens) implements CustomPacketPayload {
        public static final Type<Dens> TYPE = new Type<>(RaidDenPlus.id("tera_den_loop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Dens> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Dens::dimension,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Dens::dens,
                Dens::new);

        public Dens { dens = List.copyOf(dens); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register() {
        Packets.registerToClient(Dens.TYPE, Dens.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 == 7) server.getPlayerList().getPlayers().forEach(TeraDenLoop::syncDens);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_SENT.clear());
    }

    private static void syncDens(ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, Dens.TYPE)) return;
        ServerLevel level = player.serverLevel();
        List<BlockPos> dens = DenRecords.get(level).getDens().stream().filter(den -> den.active() && den.isIn(level.dimension())
                && !(den.pos().distToCenterSqr(player.position()) > SYNC_RANGE * SYNC_RANGE) && level.getChunkSource()
                .getChunkNow(den.pos().getX() >> 4, den.pos().getZ() >> 4) != null && shouldHum(level, den.pos()))
                .map(den -> den.pos().immutable()).toList();
        Dens nearbyDens = new Dens(level.dimension().location(), dens);
        if (!nearbyDens.equals(LAST_SENT.put(player.getUUID(), nearbyDens))) ServerPlayNetworking.send(player, nearbyDens);
    }

    private static boolean shouldHum(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof RaidCrystalBlock && state.getValue(RaidCrystalBlock.ACTIVE) && !MaxRaids.isMax(state)
                && !(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal && crystal.isInProgress());
    }
}
