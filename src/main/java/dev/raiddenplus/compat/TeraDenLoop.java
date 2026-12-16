package dev.raiddenplus.compat;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The active Tera dens near each player that loop Scarlet's crystal sound (TeraDenLoopClient): every den on the maps' list
 * (maps.DenRecords) in the player's dimension within RANGE whose chunk is loaded, whose crystal is active and not a Max den, with no
 * raid on. Sent every second when it changed.
 */
public final class TeraDenLoop {
    /** How near a den is sent (its loop is heard to about 12 blocks). */
    private static final double RANGE = 48;
    private static final Map<UUID, Dens> SENT = new HashMap<>();

    /** Server to client: the Tera dens that loop near this player, in this dimension. */
    public record Dens(ResourceLocation dimension, List<BlockPos> dens) implements CustomPacketPayload {
        public static final Type<Dens> TYPE = new Type<>(RaidDenPlus.id("tera_den_loop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Dens> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Dens::dimension, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Dens::dens, Dens::new);

        public Dens {
            dens = List.copyOf(dens);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private TeraDenLoop() {
    }

    public static void register() {
        Packets.toClient(Dens.TYPE, Dens.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (event.getServer().getTickCount() % 20 == 7) for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) sync(player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> SENT.clear());
    }

    private static void sync(ServerPlayer player) {
        if (!Packets.canSend(player, Dens.TYPE)) return;
        ServerLevel level = player.serverLevel();
        List<BlockPos> dens = new ArrayList<>();
        for (MapDens.Den each : List.copyOf(DenRecords.get(level).dens())) {
            BlockPos pos = each.pos();
            if (!each.active() || !each.in(level.dimension()) || pos.distToCenterSqr(player.position()) > RANGE * RANGE) continue;
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) continue;
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof RaidCrystalBlock && active(state) && !MaxRaids.isMax(state) && !busy(level.getBlockEntity(pos))) {
                dens.add(pos.immutable());
            }
        }
        Dens sent = new Dens(level.dimension().location(), dens);
        if (sent.equals(SENT.get(player.getUUID()))) return;
        SENT.put(player.getUUID(), sent);
        PacketDistributor.sendToPlayer(player, sent);
    }

    private static boolean active(BlockState state) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty("is_active");
        return p != null && "true".equals(String.valueOf(state.getValue(p)));
    }

    /** Whether a raid is on at this crystal. */
    private static boolean busy(BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && raidCrystal.isInProgress();
    }
}
