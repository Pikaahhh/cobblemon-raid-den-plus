package dev.raiddenplus.compat;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Tera and Max raids fought in a den a datapack made: one it added to our pools, or one its boss's file names. */
public final class OtherDens {
    public record Inside(String kind, double x, double y, double z) implements CustomPacketPayload {
        public static final Type<Inside> TYPE = new Type<>(RaidDenPlus.id("other_den"));
        public static final StreamCodec<ByteBuf, Inside> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Inside::kind,
                ByteBufCodecs.DOUBLE, Inside::x, ByteBufCodecs.DOUBLE, Inside::y, ByteBufCodecs.DOUBLE, Inside::z, Inside::new);
        static final Inside NONE = new Inside("", 0, 0, 0);

        @Override
        public Type<Inside> type() {
            return TYPE;
        }
    }

    private record Den(BlockPos centre, String kind) {
    }

    private static final Map<UUID, Den> DENS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> TOLD = new HashMap<>();
    private static volatile Inside here = Inside.NONE;

    private OtherDens() {
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Inside.TYPE, Inside.CODEC);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            DENS.clear();
            TOLD.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TOLD.remove(handler.getPlayer().getUUID()));
    }

    public static void started(RaidCrystalBlockEntity crystal, RaidRegion region) {
        RaidBoss boss = crystal.getRaidBoss();
        if (boss == null || SvRaidDens.ours(region.structure())) return;
        String kind = SvRaidDens.kind(boss);
        if (kind == null) return;
        if (!kind.equals(MaxRaids.STELLAR)) kind = crystal.getBlockState().getValue(RaidCrystalBlock.RAID_TYPE).getSerializedName();
        DENS.put(crystal.getUuid(), new Den(region.centre().immutable(), kind));
        RaidDenPlus.LOGGER.debug("A {} raid starts in the den {}", kind, region.structure());
    }

    public static void entering(ServerPlayer player, RaidRegion region) {
        String kind = kind(region.centre().getX(), region.centre().getZ());
        String told = kind == null ? "" : kind;
        String was = TOLD.put(player.getUUID(), told);
        if (kind == null && (was == null || was.isEmpty())) return;
        Vec3 boss = region.getBossPos();
        if (ServerPlayNetworking.canSend(player, Inside.TYPE)) {
            ServerPlayNetworking.send(player, kind == null ? Inside.NONE : new Inside(kind, boss.x, boss.y, boss.z));
        }
    }

    static void told(Inside inside) {
        here = inside;
    }

    static @Nullable Inside here() {
        return here.kind().isEmpty() ? null : here;
    }

    static boolean is(RaidSession raid) {
        return DENS.containsKey(raid.getRaid());
    }

    static @Nullable String at(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) return here() != null && RaidUtils.isRaidDimension(level) ? here.kind() : null;
        if (pos == null || DENS.isEmpty() || !RaidUtils.isRaidDimension(level)) return null;
        return kind(Math.round(pos.x / 2000) * 2000, Math.round(pos.z / 2000) * 2000);
    }

    private static @Nullable String kind(long x, long z) {
        for (Map.Entry<UUID, Den> each : DENS.entrySet()) {
            RaidRegion region = RaidRegionHelper.getRegion(each.getKey());
            BlockPos at = each.getValue().centre();
            if (region == null || !region.centre().equals(at)) {
                DENS.remove(each.getKey());
            } else if (at.getX() == x && at.getZ() == z) {
                return each.getValue().kind();
            }
        }
        return null;
    }
}
