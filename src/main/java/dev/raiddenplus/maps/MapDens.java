package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megaden.MegaDens;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class MapDens {
    private static final int SYNC_INTERVAL = 20;
    private static final Queue<Found> FOUND_CRYSTALS = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, List<Den>> SENT_DENS = new HashMap<>();
    private static boolean needsSync;

    private record Found(ServerLevel level, BlockPos pos, BlockState state, BlockEntity crystal) {}

    public record Den(ResourceLocation dimension, BlockPos pos, int stars, String type, boolean active, List<String> bossTypes, boolean max,
            String boss, List<String> bossAspects, long changesAt) {
        public static final Codec<Den> CODEC = RecordCodecBuilder.create(den -> den.group(
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Den::dimension), BlockPos.CODEC.fieldOf("pos").forGetter(Den::pos),
                Codec.INT.fieldOf("stars").forGetter(Den::stars), Codec.STRING.fieldOf("type").forGetter(Den::type),
                Codec.BOOL.fieldOf("active").forGetter(Den::active),
                Codec.STRING.listOf().optionalFieldOf("boss_types", List.of()).forGetter(Den::bossTypes),
                Codec.BOOL.optionalFieldOf("max", false).forGetter(Den::max), Codec.STRING.optionalFieldOf("boss", "").forGetter(Den::boss),
                Codec.STRING.listOf().optionalFieldOf("boss_aspects", List.of()).forGetter(Den::bossAspects),
                Codec.LONG.optionalFieldOf("changes", 0L).forGetter(Den::changesAt)).apply(den, Den::new));
        private static final StreamCodec<ByteBuf, List<String>> STRINGS_CODEC = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
        public static final StreamCodec<RegistryFriendlyByteBuf, Den> STREAM_CODEC = StreamCodec.of((buf, den) -> {
            ResourceLocation.STREAM_CODEC.encode(buf, den.dimension);
            BlockPos.STREAM_CODEC.encode(buf, den.pos);
            buf.writeVarInt(den.stars);
            buf.writeUtf(den.type);
            buf.writeBoolean(den.active);
            STRINGS_CODEC.encode(buf, den.bossTypes);
            buf.writeBoolean(den.max);
            buf.writeUtf(den.boss);
            STRINGS_CODEC.encode(buf, den.bossAspects);
            buf.writeVarLong(den.changesAt);
        }, buf -> new Den(ResourceLocation.STREAM_CODEC.decode(buf), BlockPos.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readUtf(),
                buf.readBoolean(), STRINGS_CODEC.decode(buf), buf.readBoolean(), buf.readUtf(), STRINGS_CODEC.decode(buf),
                buf.readVarLong()));

        public Den {
            bossTypes = List.copyOf(bossTypes);
            if (boss == null) boss = "";
            bossAspects = List.copyOf(bossAspects);
        }

        public boolean isIn(ResourceKey<Level> levelKey) {
            return levelKey != null && dimension.equals(levelKey.location());
        }
    }

    public record Dens(List<Den> dens) implements CustomPacketPayload {
        public static final Type<Dens> TYPE = new Type<>(RaidDenPlus.id("map_dens"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Dens> CODEC = StreamCodec.composite(
                Den.STREAM_CODEC.apply(ByteBufCodecs.list()), Dens::dens,
                Dens::new);

        @Override public Type<Dens> type() { return TYPE; }
    }

    public static void register() {
        Packets.registerToClient(Dens.TYPE, Dens.CODEC);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT_DENS.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            FOUND_CRYSTALS.clear();
            SENT_DENS.clear();
            needsSync = false;
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (event.getServer().getTickCount() % SYNC_INTERVAL == 0) sync(event.getServer());
        });
    }

    public static void onLoaded(BlockEntity entity, ServerLevel level) {
        if (isCrystal(entity.getBlockState())) {
            FOUND_CRYSTALS.add(new Found(level, entity.getBlockPos().immutable(), entity.getBlockState(), entity));
        }
    }

    private static boolean isCrystal(BlockState state) {
        return state.getBlock() instanceof RaidCrystalBlock;
    }

    private static void sync(MinecraftServer server) {
        for (Found found = FOUND_CRYSTALS.poll(); found != null; found = FOUND_CRYSTALS.poll()) {
            if (StandardDens.isStandard(found.crystal) && found.crystal instanceof RaidCrystalBlockEntity standardCrystal) {
                StandardDens.recordDen(found.level, standardCrystal);
            } else if (StandardDens.shouldTurnStandard(found.level, found.pos, found.crystal, found.state)) {
                removeDen(found.level, found.pos);
            } else if (DenRecords.get(found.level).putDen(createDen(found.level, found.pos, found.state, found.crystal))) needsSync = true;
        }

        for (ServerLevel level : server.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            for (Den den : List.copyOf(records.getDens())) if (refreshDen(level, records, den)) discoverDen(level, records, den);
        }
        boolean rebuild = needsSync;
        needsSync = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (!Packets.canSend(player, Dens.TYPE) || !rebuild && SENT_DENS.containsKey(id)) continue;
            List<Den> dens = new ArrayList<>();
            for (ServerLevel level : server.getAllLevels()) DenRecords.get(level).collectDens(id, dens);
            if (dens.equals(SENT_DENS.get(id))) continue;
            SENT_DENS.put(id, dens);
            PacketDistributor.sendToPlayer(player, new Dens(dens));
        }
    }

    public static void removeDen(ServerLevel level, BlockPos pos) {
        DenRecords records = DenRecords.get(level);
        if (!records.hasDen(pos)) return;
        records.removeDen(pos);
        needsSync = true;
    }

    public static void addIfMissing(ServerLevel level, BlockEntity crystal) {
        if (!DenRecords.get(level).hasDen(crystal.getBlockPos())) onLoaded(crystal, level);
    }

    // Updates a den for the map. Returns false if it isn't there anymore
    private static boolean refreshDen(ServerLevel level, DenRecords records, Den den) {
        BlockPos pos = den.pos();
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            if (StandardDens.shouldTurnStandard(level, records, pos)) {
                removeDen(level, pos);
                return false;
            }
            if (SvRaidCycle.updateUnloadedDen(level, records, pos, den.stars)) needsSync = true;
            if (SvRaidCycle.pickEarlyBoss(level, records, pos, den)) needsSync = true;
            if (records.fillMapCard(pos)) needsSync = true;
            return true;
        }

        if (isCrystal(chunk.getBlockState(pos))) {
            SvRaidCycle.updateLoadedDen(level, records, pos, chunk.getBlockEntity(pos), chunk.getBlockState(pos));
        }
        BlockState state = chunk.getBlockState(pos);
        if (!isCrystal(state)) {
            records.removeDen(pos);
            records.setPlacedKind(pos, null);
            needsSync = true;
            return false;
        }

        BlockEntity crystal = chunk.getBlockEntity(pos);
        if (StandardDens.isStandard(crystal)) {
            removeDen(level, pos);
            return false;
        }
        records.setPlacedByPlayer(pos, !StandardDens.isNatural(state));
        records.setBoss(pos, SvRaidBossTypes.getBossId(crystal));
        if (records.putDen(createDen(level, pos, state, crystal))) needsSync = true;
        if (crystal == null) return true;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (records.setBeaten(player.getUUID(), pos, SvRaidAccess.hasCleared(player, crystal))) needsSync = true;
        }
        return true;
    }

    private static void discoverDen(ServerLevel level, DenRecords records, Den den) {
        ChunkPos chunkPos = new ChunkPos(den.pos);
        for (ServerPlayer player : level.players()) {
            if (player.getChunkTrackingView().contains(chunkPos) && records.markSeen(player.getUUID(), den.pos)) needsSync = true;
        }
    }

    private static Den createDen(ServerLevel level, BlockPos pos, BlockState state, BlockEntity crystal) {
        RaidType raidType = state.getValue(RaidCrystalBlock.RAID_TYPE);
        String type = MegaDens.isMega(crystal) ? MegaDens.MAP_CARD : raidType.getSerializedName();
        boolean active = state.getValue(RaidCrystalBlock.ACTIVE) && raidType != RaidType.NONE;
        boolean isPlannedMax = MaxRaids.isNextBossMax(level, pos, state);
        SvRaidBossTypes.Look shape = SvRaidBossTypes.getShape(crystal);
        return new Den(level.dimension().location(), pos, state.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1, type, active,
                SvRaidBossTypes.getTypes(crystal), active ? type.equals(MaxRaids.STELLAR) : isPlannedMax, shape.species(), shape.aspects(),
                SvRaidCycle.getNextChangeTime(level, crystal, state));
    }
}
