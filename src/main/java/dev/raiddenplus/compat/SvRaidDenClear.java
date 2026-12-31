package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Raid Dens leaves blocks from the last den around the new one
public final class SvRaidDenClear {
    private static final int SET_BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int MAX_LOAD_TICKS = 15 * 20;
    private static final long CLEAR_NANOS_PER_TICK = 10_000_000L; // A tick is only 50 ms and the server needs most of it
    private static final TicketType<ChunkPos> TICKET = TicketType.create("raid_den_plus_den", Comparator.comparingLong(ChunkPos::toLong));
    private static final Map<RaidRegion, ClearJob> JOBS = new IdentityHashMap<>();

    private static final class ClearJob {
        final ServerLevel level;
        final BlockPos centre;
        final BoundingBox box;
        final List<ChunkPos> chunks;
        int waitedTicks;
        int loadedChunks;
        int nextChunk;
        boolean chunksReady;
        boolean done;
        boolean warned;

        ClearJob(ServerLevel level, BlockPos pos, BoundingBox box) {
            this.level = level;
            this.centre = pos;
            this.box = box;
            chunks = SvRaidCleanup.getChunks(box.minX(), box.minZ(), box.maxX(), box.maxZ());
        }
    }

    public static void startClearing(RaidRegion region, ServerLevel level) {
        if (!RaidUtils.isRaidDimension(level)) return;
        try {
            removeJob(region);
            BoundingBox box = findClearBox(level, region.centre(), region.structure());
            if (box == null) return;
            ClearJob job = new ClearJob(level, region.centre(), box);
            JOBS.put(region, job);
            for (ChunkPos chunk : job.chunks) level.getChunkSource().addRegionTicket(TICKET, chunk, 0, chunk);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't prepare the raid region for its den", e);
            removeJob(region);
        }
    }

    public static boolean isStillClearing(RaidRegion region) {
        ClearJob job = JOBS.get(region);
        if (job == null || job.done) return false;

        List<ChunkPos> chunks = job.chunks;
        try {
            if (!job.chunksReady) {
                while (job.loadedChunks < chunks.size()
                        && job.level.getChunkSource().getChunkNow(chunks.get(job.loadedChunks).x, chunks.get(job.loadedChunks).z) != null) {
                    job.loadedChunks++;
                }
                if (job.loadedChunks < chunks.size()) {
                    if (job.waitedTicks++ < MAX_LOAD_TICKS) return true;
                    RaidDenPlus.LOGGER.warn("The raid den's chunks didn't all load within {} s, placing the den anyway",
                            MAX_LOAD_TICKS / 20);
                }
                job.chunksReady = true;
            }
            long until = System.nanoTime() + CLEAR_NANOS_PER_TICK;
            while (job.nextChunk < chunks.size()) {
                clearChunk(job, chunks.get(job.nextChunk++));
                if (job.nextChunk < chunks.size() && System.nanoTime() >= until) return true;
            }
            AABB entityBox = new AABB(job.box.minX(), job.box.minY() - 8, job.box.minZ(), job.box.maxX() + 1, job.box.maxY() + 32,
                    job.box.maxZ() + 1);
            job.level.getEntitiesOfClass(Entity.class, entityBox, entity -> SvRaidCleanup.isLeftover(entity, true))
                    .forEach(Entity::discard);
            SvRaidCleanup.watchDen(job.level, job.centre, entityBox);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't clear the raid region before its den was placed", e);
        }
        job.done = true;
        return false;
    }

    public static void removeJob(RaidRegion region) {
        ClearJob job = JOBS.remove(region);
        if (job == null) return;
        for (ChunkPos chunk : job.chunks) job.level.getChunkSource().removeRegionTicket(TICKET, chunk, 0, chunk);
    }

    // The last den here could've been bigger so make room for any of them
    private static @Nullable BoundingBox findClearBox(ServerLevel level, BlockPos pos, @Nullable ResourceLocation den) {
        StructureTemplateManager templates = level.getServer().getStructureManager();
        RaidDenPoolRegistry registry = CustomRaidRegistries.RAID_DEN_REGISTRY;
        Set<ResourceLocation> dens = new LinkedHashSet<>();
        templates.listTemplates().filter(id -> id.getNamespace().equals(RaidDenPlus.NAMESPACE)
                && (id.getPath().startsWith("raid_den/sv_") || id.getPath().startsWith("raid_den/mega_"))).forEach(dens::add);
        dens.add(registry.defaultKey());
        if (den != null) dens.add(den);
        List<BoundingBox> boxes = new ArrayList<>();
        for (ResourceLocation id : dens) {
            if (registry.isNotValidStructure(id)) continue;
            Vec3i size = templates.get(id).map(StructureTemplate::getSize).orElse(Vec3i.ZERO);
            if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) continue;
            BlockPos corner = BlockPos.containing(Vec3.atBottomCenterOf(pos).add(registry.getOffset(id)));
            boxes.add(BoundingBox.fromCorners(corner, corner.offset(size).offset(-1, -1, -1)));
        }

        BoundingBox all = BoundingBox.encapsulatingBoxes(boxes).orElse(null);
        if (all == null) return null;
        int bottom = Math.max(all.minY(), level.getMinBuildHeight());
        int top = Math.min(all.maxY(), level.getMaxBuildHeight() - 1);
        if (bottom > top) return null;
        return new BoundingBox(all.minX(), bottom, all.minZ(), all.maxX(), top, all.maxZ());
    }

    private static void clearChunk(ClearJob job, ChunkPos chunkPos) {
        BoundingBox box = job.box;
        LevelChunk chunk = job.level.getChunk(chunkPos.x, chunkPos.z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int sectionY = box.minY() >> 4; sectionY <= box.maxY() >> 4; sectionY++) {
            int index = chunk.getSectionIndexFromSectionY(sectionY);
            if (index < 0 || index >= chunk.getSectionsCount()) continue;
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir()) continue;
            for (int y = Math.max(box.minY(), sectionY << 4); y <= Math.min(box.maxY(), (sectionY << 4) + 15); y++) {
                for (int z = Math.max(box.minZ(), chunkPos.getMinBlockZ()); z <= Math.min(box.maxZ(), chunkPos.getMaxBlockZ()); z++) {
                    for (int x = Math.max(box.minX(), chunkPos.getMinBlockX()); x <= Math.min(box.maxX(), chunkPos.getMaxBlockX()); x++) {
                        if (section.getBlockState(x & 15, y & 15, z & 15).isAir()) continue;
                        try {
                            job.level.setBlock(pos.set(x, y, z), Blocks.AIR.defaultBlockState(), SET_BLOCK_FLAGS);
                        } catch (RuntimeException e) {
                            // One of another mod's blocks broke, but the rest can still be cleared
                            if (!job.warned) {
                                RaidDenPlus.LOGGER.warn("Couldn't clear {} before a raid den was placed", pos.toShortString(), e);
                            }
                            job.warned = true;
                        }
                    }
                }
            }
        }
    }
}
