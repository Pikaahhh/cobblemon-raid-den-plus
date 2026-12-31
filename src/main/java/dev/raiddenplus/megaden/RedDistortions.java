package dev.raiddenplus.megaden;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import dev.raiddenplus.compat.DenBlocks;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidLobby;
import dev.raiddenplus.compat.SvRaidTypes;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Raid Dens' own crystal, moved onto a wall and drawn differently
public final class RedDistortions {
    private static final String KEY = "raid_den_plus_distortion";
    private static final int SEARCH_INTERVAL = 20;
    private static final Set<BlockEntity> WITHOUT_WALL = Collections.newSetFromMap(new WeakHashMap<>());

    // A den that's been moved onto a wall as a red distortion. facing is away from the wall
    public record Distortion(Direction facing, long openedAt, boolean wallBroken) {
        private static final Codec<Distortion> CODEC = RecordCodecBuilder.create(distortion -> distortion.group(
                Direction.CODEC.fieldOf("facing").forGetter(Distortion::facing),
                Codec.LONG.fieldOf("opened").forGetter(Distortion::openedAt),
                Codec.BOOL.optionalFieldOf("wall_broken", false).forGetter(Distortion::wallBroken)).apply(distortion, Distortion::new));

        public VoxelShape getShape() {
            return switch (facing) {
                case NORTH -> Block.box(1, 1, 14, 15, 15, 16);
                case SOUTH -> Block.box(1, 1, 0, 15, 15, 2);
                case WEST -> Block.box(14, 1, 1, 16, 15, 15);
                default -> Block.box(0, 1, 1, 2, 15, 15);
            };
        }
    }

    public interface Marked {
        @Nullable Distortion raid_den_plus$distortion();
        void raid_den_plus$setDistortion(@Nullable Distortion distortion);
    }

    private RedDistortions() {}

    public static void register() {
        if (DevBuild.isDevBuild()) RedDistortionsDev.register();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
    }

    public static @Nullable Distortion get(@Nullable BlockEntity crystal) {
        return crystal instanceof Marked marked ? marked.raid_den_plus$distortion() : null;
    }

    public static void write(@Nullable Distortion distortion, CompoundTag tag) {
        if (distortion != null) tag.put(KEY, Distortion.CODEC.encodeStart(NbtOps.INSTANCE, distortion).getOrThrow());
    }

    public static @Nullable Distortion read(CompoundTag tag) {
        return tag.contains(KEY) ? Distortion.CODEC.parse(NbtOps.INSTANCE, tag.get(KEY)).result().orElse(null) : null;
    }

    private static void tick(MinecraftServer server) {
        boolean isSearchTick = server.getTickCount() % SEARCH_INTERVAL == 0;
        if (isSearchTick) RaidsConfig.reloadIfChanged();
        for (ServerLevel level : server.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            // Wins are recorded once a second so going back waits for that
            for (BlockPos pos : List.copyOf(records.getMovedDens())) checkMovedDen(level, records, pos, isSearchTick);
            if (isSearchTick && RaidsConfig.useRedDistortions()) moveNextDen(level, records);
        }
    }

    private static void checkMovedDen(ServerLevel level, DenRecords records, BlockPos pos, boolean mayMoveBack) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        if (!(chunk.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) {
            records.forgetFirstSpot(pos);
            return;
        }
        Distortion distortion = get(crystal);
        if (distortion == null) return;

        if (!distortion.wallBroken && level.hasChunksAt(pos.offset(-2, 0, -2), pos.offset(2, 0, 2))
                && !DenWalls.isWhole(level, pos, distortion.facing)) {
            distortion = new Distortion(distortion.facing, distortion.openedAt, true);
            setDistortion(level, crystal, distortion);
        }
        // A raid that's already going gets to finish first
        if (distortion.wallBroken) {
            if (!isInUse(crystal)) remove(level, records, pos);
        } else if (mayMoveBack && (!RaidsConfig.useRedDistortions() || !MegaDens.isMega(crystal)) && canMove(records, crystal)) {
            moveBack(level, crystal);
        }
    }

    private static void remove(ServerLevel level, DenRecords records, BlockPos pos) {
        DenBlocks.setBlock(level, pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        MapDens.removeDen(level, pos);
        records.setStandardUntil(pos, null);
        records.forgetFirstSpot(pos);
    }

    // Finding a wall is slow so only one den at a time
    private static void moveNextDen(ServerLevel level, DenRecords records) {
        for (MapDens.Den den : records.getDens()) {
            if (!den.type().equals(MegaDens.MAP_CARD) || !den.active()) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(den.pos().getX() >> 4, den.pos().getZ() >> 4);
            if (chunk == null || !(chunk.getBlockEntity(den.pos()) instanceof RaidCrystalBlockEntity crystal) || get(crystal) != null
                    || !MegaDens.isMega(crystal) || WITHOUT_WALL.contains(crystal) || !canMove(records, crystal)
                    || StandardDens.isResetDue(level, crystal, crystal.getBlockState()) || !DenWalls.isAreaLoaded(level, den.pos())) {
                continue;
            }
            DenWalls.Wall wall = DenWalls.findNearest(level, den.pos());
            if (wall == null) WITHOUT_WALL.add(crystal);
            else move(level, crystal, wall.pos(), new Distortion(wall.facing(), level.getGameTime(), false));
            return;
        }
    }

    private static boolean isInUse(RaidCrystalBlockEntity crystal) {
        return crystal.isInProgress() || !crystal.isIdle();
    }

    // Moving it forgets who already beat it
    private static boolean canMove(DenRecords records, RaidCrystalBlockEntity crystal) {
        return !isInUse(crystal) && !SvRaidLobby.hasLobby(crystal) && !SvRaidTypes.isRollPending(crystal)
                && !records.isBeatenByAnyone(crystal.getBlockPos());
    }

    // Only dens that stay Mega can stay on the wall
    public static boolean leaveWall(Level level, BlockPos pos, RaidCrystalBlockEntity crystal) {
        if (!(level instanceof ServerLevel serverLevel) || get(crystal) == null || isInUse(crystal)) return false;
        // Raid Dens can ask twice in one tick
        if (crystal.isRemoved()) return true;
        DenRecords records = DenRecords.get(serverLevel);
        DenRecords.NextBoss next = records.getNextBoss(pos);
        boolean staysMega;
        if (next != null) staysMega = MegaDens.isMega(next.boss());
        else if (StandardDens.keepsBoss(crystal, crystal.getBlockState())) staysMega = MegaDens.isMega(crystal);
        else staysMega = MegaDens.isMegaNext(records, pos, StandardDens.isNatural(crystal.getBlockState()));
        if (staysMega && RaidsConfig.useRedDistortions()) return false;
        moveBack(serverLevel, crystal);
        return true;
    }

    private static void moveBack(ServerLevel level, RaidCrystalBlockEntity crystal) {
        BlockPos pos = crystal.getBlockPos();
        BlockPos firstSpot = DenRecords.get(level).getFirstSpot(pos);
        if (!level.hasChunkAt(firstSpot)) return;
        if (level.getBlockState(firstSpot).canBeReplaced()) {
            move(level, crystal, firstSpot, null);
            return;
        }
        // Someone built over its first spot
        setDistortion(level, crystal, null);
    }

    private static void setDistortion(ServerLevel level, RaidCrystalBlockEntity crystal, @Nullable Distortion distortion) {
        ((Marked) crystal).raid_den_plus$setDistortion(distortion);
        crystal.setChanged();
        level.sendBlockUpdated(crystal.getBlockPos(), crystal.getBlockState(), crystal.getBlockState(), Block.UPDATE_ALL);
    }

    private static void move(ServerLevel level, RaidCrystalBlockEntity crystal, BlockPos to, @Nullable Distortion distortion) {
        BlockPos from = crystal.getBlockPos();
        BlockState state = crystal.getBlockState();
        CompoundTag saved = crystal.saveCustomOnly(level.registryAccess());
        DenRecords.get(level).moveDen(from, to);
        DenBlocks.setBlock(level, from, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        DenBlocks.setBlock(level, to, state, Block.UPDATE_ALL);
        if (!(level.getBlockEntity(to) instanceof RaidCrystalBlockEntity moved)) return;
        moved.loadCustomOnly(saved, level.registryAccess());
        setDistortion(level, moved, distortion);
    }
}
