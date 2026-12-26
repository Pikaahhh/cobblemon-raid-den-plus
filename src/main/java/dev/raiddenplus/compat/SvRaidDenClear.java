package dev.raiddenplus.compat;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Clears a raid region to air just before Raid Dens places its den there, so a den never shows blocks left from the one before. */
public final class SvRaidDenClear {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final int LOAD_TICKS = 15 * 20;
    private static final long CLEAR_TIME = 10_000_000L;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("raid_den_plus_den", Comparator.comparingLong(ChunkPos::toLong));

    private static final Map<RaidRegion, Job> JOBS = new IdentityHashMap<>();

    private static final class Job {
        final ServerLevel level;
        final BlockPos at;
        final ResourceLocation den;
        final int x0, y0, z0, x1, y1, z1;
        final List<ChunkPos> chunks = new ArrayList<>();
        final long start = System.nanoTime();
        int waited, loaded, next, cleared, placing;
        long clear;
        boolean ready, done;

        Job(ServerLevel level, BlockPos at, ResourceLocation den, int x0, int y0, int z0, int x1, int y1, int z1) {
            this.level = level;
            this.at = at;
            this.den = den;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.x1 = x1;
            this.y1 = y1;
            this.z1 = z1;
            for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x1); cx++) {
                for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z1); cz++) {
                    chunks.add(new ChunkPos(cx, cz));
                }
            }
        }
    }

    private SvRaidDenClear() {
    }

    public static void beforePlace(RaidRegion region, ServerLevel level) {
        if (!RaidUtils.isRaidDimension(level)) return;
        try {
            forget(region);
            Job job = box(level, region.centre(), region.structure());
            if (job == null) return;
            JOBS.put(region, job);
            for (ChunkPos chunk : job.chunks) {
                level.getChunkSource().addRegionTicket(TICKET, chunk, 0, chunk);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't prepare the raid region for its den", e);
            forget(region);
        }
    }

    public static boolean holds(RaidRegion region) {
        Job job = JOBS.get(region);
        if (job == null) return false;
        if (job.done) {
            job.placing++;
            return false;
        }
        try {
            if (!job.ready) {
                while (job.loaded < job.chunks.size()
                        && job.level.getChunkSource().getChunkNow(job.chunks.get(job.loaded).x, job.chunks.get(job.loaded).z) != null) {
                    job.loaded++;
                }
                if (job.loaded < job.chunks.size() && job.waited++ < LOAD_TICKS) return true;
                if (job.loaded < job.chunks.size()) {
                    RaidDenPlus.LOGGER.warn("The raid den's chunks didn't all load within {} s, placing the den anyway", LOAD_TICKS / 20);
                }
                job.ready = true;
                RaidDenPlus.LOGGER.debug("Loaded the raid den's {} chunks at {},{} in {} ticks ({} ms)", job.chunks.size(), job.at.getX(),
                        job.at.getZ(), job.waited, (System.nanoTime() - job.start) / 1_000_000L);
            }
            long until = System.nanoTime() + CLEAR_TIME;
            while (job.next < job.chunks.size()) {
                clear(job, job.chunks.get(job.next++));
                if (job.next < job.chunks.size() && System.nanoTime() >= until) return true;
            }
            sweep(job);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't clear the raid region before its den was placed", e);
        }
        job.done = true;
        job.clear = System.nanoTime();
        return false;
    }

    public static void placed(RaidRegion region) {
        Job job = JOBS.get(region);
        if (job != null) {
            RaidDenPlus.LOGGER.debug("Placed {} at {},{} over {} ticks ({} ms)", job.den, job.at.getX(), job.at.getZ(), job.placing + 1,
                    (System.nanoTime() - job.clear) / 1_000_000L);
        }
        forget(region);
    }

    public static void forget(RaidRegion region) {
        Job job = JOBS.remove(region);
        if (job != null) {
            for (ChunkPos chunk : job.chunks) {
                job.level.getChunkSource().removeRegionTicket(TICKET, chunk, 0, chunk);
            }
        }
    }

    private static Job box(ServerLevel level, BlockPos at, ResourceLocation den) {
        StructureTemplateManager templates = level.getServer().getStructureManager();
        RaidDenPoolRegistry registry = CustomRaidRegistries.RAID_DEN_REGISTRY;
        Set<ResourceLocation> dens = new LinkedHashSet<>();
        templates.listTemplates()
                .filter(id -> id.getNamespace().equals("raid_den_plus")
                        && (id.getPath().startsWith("raid_den/sv_") || id.getPath().startsWith("raid_den/mega_")))
                .forEach(dens::add);
        dens.add(registry.defaultKey());
        if (den != null) dens.add(den);
        int x0 = Integer.MAX_VALUE;
        int y0 = Integer.MAX_VALUE;
        int z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        int y1 = Integer.MIN_VALUE;
        int z1 = Integer.MIN_VALUE;
        Vec3 bottom = Vec3.atBottomCenterOf(at);
        for (ResourceLocation id : dens) {
            if (registry.isNotValidStructure(id)) continue;
            Optional<StructureTemplate> template = templates.get(id);
            if (template.isEmpty()) continue;
            Vec3i size = template.get().getSize();
            if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) continue;
            BlockPos origin = BlockPos.containing(bottom.add(registry.getOffset(id)));
            x0 = Math.min(x0, origin.getX());
            y0 = Math.min(y0, origin.getY());
            z0 = Math.min(z0, origin.getZ());
            x1 = Math.max(x1, origin.getX() + size.getX() - 1);
            y1 = Math.max(y1, origin.getY() + size.getY() - 1);
            z1 = Math.max(z1, origin.getZ() + size.getZ() - 1);
        }
        if (x0 > x1) return null;
        y0 = Math.max(y0, level.getMinBuildHeight());
        y1 = Math.min(y1, (level.getMaxBuildHeight() - 1));
        return y0 > y1 ? null : new Job(level, at, den, x0, y0, z0, x1, y1, z1);
    }

    private static void clear(Job job, ChunkPos at) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = job.level.getChunk(at.x, at.z);
        int bx0 = Math.max(job.x0, at.getMinBlockX());
        int bx1 = Math.min(job.x1, at.getMaxBlockX());
        int bz0 = Math.max(job.z0, at.getMinBlockZ());
        int bz1 = Math.min(job.z1, at.getMaxBlockZ());
        for (int sy = SectionPos.blockToSectionCoord(job.y0); sy <= SectionPos.blockToSectionCoord(job.y1); sy++) {
            int index = chunk.getSectionIndexFromSectionY(sy);
            if (index < 0 || index >= chunk.getSectionsCount()) continue;
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir()) continue;
            int by0 = Math.max(job.y0, sy << 4);
            int by1 = Math.min(job.y1, (sy << 4) + 15);
            for (int y = by0; y <= by1; y++) {
                for (int z = bz0; z <= bz1; z++) {
                    for (int x = bx0; x <= bx1; x++) {
                        if (section.getBlockState(x & 15, y & 15, z & 15).isAir()) continue;
                        job.level.setBlock(pos.set(x, y, z), air, FLAGS);
                        job.cleared++;
                    }
                }
            }
        }
    }

    private static void sweep(Job job) {
        ServerLevel level = job.level;
        BlockPos at = job.at;
        int gone = 0;
        AABB box = new AABB(job.x0, job.y0 - 8, job.z0, job.x1 + 1, job.y1 + 32, job.z1 + 1);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> SvRaidCleanup.stale(e, true))) {
            SvRaidCleanup.removed(e, "in the den's box at " + at.getX() + "," + at.getZ() + " as it was cleared for " + job.den);
            gone++;
        }
        SvRaidCleanup.watch(level, at, box);
        if (gone > 0) {
            RaidDenPlus.LOGGER.debug("Region at {},{}: removed {} leftover wild Pokemon and item(s)", at.getX(), at.getZ(), gone);
        }
        RaidDenPlus.LOGGER.debug(
                "Cleared the raid region at {},{} ({} blocks) before placing {} (box {},{},{} to {},{},{}; ready after {} ms)", at.getX(),
                at.getZ(), job.cleared, job.den, job.x0, job.y0, job.z0, job.x1, job.y1, job.z1,
                (System.nanoTime() - job.start) / 1_000_000L);
    }
}
