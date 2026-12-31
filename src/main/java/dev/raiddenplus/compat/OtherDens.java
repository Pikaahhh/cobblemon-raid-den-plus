package dev.raiddenplus.compat;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class OtherDens {
    public record InsideDenPacket(String kind, double x, double y, double z) implements CustomPacketPayload {
        public static final Type<InsideDenPacket> TYPE = new Type<>(RaidDenPlus.id("other_den"));
        public static final StreamCodec<ByteBuf, InsideDenPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, InsideDenPacket::kind,
                ByteBufCodecs.DOUBLE, InsideDenPacket::x,
                ByteBufCodecs.DOUBLE, InsideDenPacket::y,
                ByteBufCodecs.DOUBLE, InsideDenPacket::z,
                InsideDenPacket::new);
        static final InsideDenPacket NONE = new InsideDenPacket("", 0, 0, 0);

        @Override public Type<InsideDenPacket> type() { return TYPE; }
    }

    record Den(BlockPos centre, String kind) {}

    private static final Map<UUID, Den> DENS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SENT_KINDS = new HashMap<>();
    private static volatile InsideDenPacket currentDen = InsideDenPacket.NONE;

    public static void register() {
        Packets.registerToClient(InsideDenPacket.TYPE, InsideDenPacket.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            DENS.clear();
            SENT_KINDS.clear();
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT_KINDS.remove(event.getEntity().getUUID()));
    }

    public static void onRaidStarted(RaidCrystalBlockEntity crystal, RaidRegion region) {
        RaidBoss boss = crystal.getRaidBoss();
        if (boss == null || SvRaidDens.isOurDen(region.structure())) return;

        String kind = SvRaidDens.getDenType(boss);
        if (kind == null) return;
        if (!kind.equals(MaxRaids.STELLAR)) kind = crystal.getBlockState().getValue(RaidCrystalBlock.RAID_TYPE).getSerializedName();
        DENS.put(crystal.getUuid(), new Den(region.centre().immutable(), kind));
    }

    public static void onPlayerEntering(ServerPlayer player, RaidRegion region) {
        String kind = findKind(DENS, region.centre().getX(), region.centre().getZ());
        String lastSent = SENT_KINDS.put(player.getUUID(), kind == null ? "" : kind);
        if (kind == null && (lastSent == null || lastSent.isEmpty())) return;
        Vec3 bossPos = region.getBossPos();
        Packets.send(player, kind == null ? InsideDenPacket.NONE : new InsideDenPacket(kind, bossPos.x, bossPos.y, bossPos.z));
    }

    static void setCurrentDen(InsideDenPacket den) { currentDen = den; }

    static @Nullable InsideDenPacket getCurrentDen() {
        InsideDenPacket den = currentDen;
        if (den.kind().isEmpty()) return null;
        return den;
    }

    static boolean isInOtherDen(RaidSession raid) { return DENS.containsKey(raid.getRaid()); }

    static @Nullable String getKindAt(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) {
            InsideDenPacket den = getCurrentDen();
            if (den != null && RaidUtils.isRaidDimension(level)) return den.kind();
            return null;
        }
        if (pos == null || DENS.isEmpty() || !RaidUtils.isRaidDimension(level)) return null;
        // Raid Dens puts its dens 2000 blocks apart
        return findKind(DENS, Math.round(pos.x / 2000) * 2000, Math.round(pos.z / 2000) * 2000);
    }

    static @Nullable String findKind(Map<UUID, Den> dens, long x, long z) {
        for (Map.Entry<UUID, Den> entry : dens.entrySet()) {
            RaidRegion region = RaidRegionHelper.getRegion(entry.getKey());
            BlockPos pos = entry.getValue().centre();
            if (region == null || !region.centre().equals(pos)) dens.remove(entry.getKey());
            else if (pos.getX() == x && pos.getZ() == z) return entry.getValue().kind();
        }
        return null;
    }
}
