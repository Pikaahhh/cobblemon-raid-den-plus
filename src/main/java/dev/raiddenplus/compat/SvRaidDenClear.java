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

/**
 * Clears a raid region to air just before Raid Dens places its den there (RaidDenClearMixin), so a den never shows blocks
 * left from the one before.
 * <p>Raid Dens gives each raid the lowest free point on a grid, and that grid is only kept in memory. After a restart, or
 * when a raid never closes cleanly, a used point is handed out again without being cleared. Our den templates leave out
 * air, so anything already there would stay.
 * <p>The cleared box covers every den Raid Dens could place at the region: each sv_*.nbt, its own default den and the one
 * being placed. Placement is held until the box's chunks have loaded, for LOAD_TICKS at most, and the clearing is spread
 * over ticks. Blocks are set without neighbour or shape updates or drops. Leftover wild Pokémon and dropped items go too
 * (SvRaidCleanup).
 */
public final class SvRaidDenClear {
    // The dens hold no containers, so block entity side effects don't matter here.
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** The longest wait for the box's chunks. Must stay well inside the hand-off's own limit (SvRaidHandoff.GIVE_UP). */
    private static final int LOAD_TICKS = 15 * 20;
    /** Nanoseconds of clearing in one tick, the same as Raid Dens allows its placement. */
    private static final long CLEAR_TIME = 10_000_000L;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("raid_den_plus_den", Comparator.comparingLong(ChunkPos::toLong));

    /** Regions being prepared. Server thread only. */
    private static final Map<RaidRegion, Job> JOBS = new IdentityHashMap<>();

    /** One region's box, its chunks and how far the clearing has got. */
    private static final class Job {
        final ServerLevel level;
        final BlockPos at;
        final ResourceLocation den;
        final int x0, y0, z0, x1, y1, z1;
        final List<ChunkPos> chunks = new ArrayList<>();
        final long start = System.nanoTime();
        int waited, loaded, next, cleared;
        boolean ready, done;   // ready: its chunks are loaded. done: the box is clear and the den can be placed.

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
            for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x1); cx++)
                for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z1); cz++) chunks.add(new ChunkPos(cx, cz));
        }
    }

    private SvRaidDenClear() {}

    /**
     * Called from RaidDenClearMixin at the start of RaidRegion.startPlacement. Requests the box's chunks without waiting
     * for them.
     */
    public static void beforePlace(RaidRegion region, ServerLevel level) {
        if (!RaidUtils.isRaidDimension(level)) return;
        try {
            forget(region);
            Job job = box(level, region.centre(), region.structure());
            if (job == null) return;
            JOBS.put(region, job);
            for (ChunkPos chunk : job.chunks) level.getChunkSource().addRegionTicket(TICKET, chunk, 0, chunk);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't prepare the raid region for its den", e);
            forget(region);
        }
    }

    /** Called from RaidDenClearMixin before each placement tick. True while the placement has to wait. */
    public static boolean holds(RaidRegion region) {
        Job job = JOBS.get(region);
        if (job == null || job.done) return false;
        try {
            if (!job.ready) {
                while (job.loaded < job.chunks.size() && job.level.getChunkSource().getChunkNow(job.chunks.get(job.loaded).x, job.chunks.get(job.loaded).z) != null) job.loaded++;
                if (job.loaded < job.chunks.size() && job.waited++ < LOAD_TICKS) return true;
                if (job.loaded < job.chunks.size())
                    RaidDenPlus.LOGGER.warn("The raid den's chunks didn't all load within {} s, placing the den anyway", LOAD_TICKS / 20);
                job.ready = true;
                RaidDenPlus.LOGGER.debug("Loaded the raid den's {} chunks at {},{} in {} ticks ({} ms)", job.chunks.size(), job.at.getX(), job.at.getZ(),
                        job.waited, (System.nanoTime() - job.start) / 1_000_000L);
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
        // the tickets stay until the den is placed (forget)
        job.done = true;
        return false;
    }

    /** Called from RaidDenClearMixin once a region's den is placed or its placement is cancelled. Releases the box's chunks. */
    public static void forget(RaidRegion region) {
        Job job = JOBS.remove(region);
        if (job != null) for (ChunkPos chunk : job.chunks) job.level.getChunkSource().removeRegionTicket(TICKET, chunk, 0, chunk);
    }

    /** The box to clear for a den at this spot, or null when there is none. */
    private static Job box(ServerLevel level, BlockPos at, ResourceLocation den) {
        StructureTemplateManager templates = level.getServer().getStructureManager();
        RaidDenPoolRegistry registry = CustomRaidRegistries.RAID_DEN_REGISTRY;
        Set<ResourceLocation> dens = new LinkedHashSet<>();
        templates.listTemplates()
                .filter(id -> id.getNamespace().equals("raid_den_plus") && id.getPath().startsWith("raid_den/sv_"))
                .forEach(dens::add);
        dens.add(registry.defaultKey());
        if (den != null) dens.add(den);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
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

    /** Clears the part of the box that is in this chunk. */
    private static void clear(Job job, ChunkPos at) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = job.level.getChunk(at.x, at.z);
        int bx0 = Math.max(job.x0, at.getMinBlockX()), bx1 = Math.min(job.x1, at.getMaxBlockX());
        int bz0 = Math.max(job.z0, at.getMinBlockZ()), bz1 = Math.min(job.z1, at.getMaxBlockZ());
        for (int sy = SectionPos.blockToSectionCoord(job.y0); sy <= SectionPos.blockToSectionCoord(job.y1); sy++) {
            int index = chunk.getSectionIndexFromSectionY(sy);
            if (index < 0 || index >= chunk.getSectionsCount()) continue;
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir()) continue;
            int by0 = Math.max(job.y0, sy << 4), by1 = Math.min(job.y1, (sy << 4) + 15);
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

    /** Removes leftover Pokémon and items, now and as the chunks' entities load. */
    private static void sweep(Job job) {
        ServerLevel level = job.level;
        BlockPos at = job.at;
        // earlier raids may have left their bosses: every wild Pokémon and dropped item in the box goes before the new boss comes. Only
        // what is loaded now; chunks loaded just above get their entities a few ticks later, so the box is swept again chunk by chunk
        // as they come in (SvRaidCleanup.watch)
        int gone = 0;
        AABB box = new AABB(job.x0, job.y0 - 8, job.z0, job.x1 + 1, job.y1 + 32, job.z1 + 1);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> SvRaidCleanup.stale(e, true))) {
            SvRaidCleanup.removed(e, "in the den's box at " + at.getX() + "," + at.getZ() + " as it was cleared for " + job.den);
            gone++;
        }
        SvRaidCleanup.watch(level, at, box);
        if (gone > 0) RaidDenPlus.LOGGER.debug("Region at {},{}: removed {} leftover wild Pokemon and item(s)", at.getX(), at.getZ(), gone);
        RaidDenPlus.LOGGER.debug("Cleared the raid region at {},{} ({} blocks) before placing {} (box {},{},{} to {},{},{}; ready after {} ms)",
                at.getX(), at.getZ(), job.cleared, job.den, job.x0, job.y0, job.z0, job.x1, job.y1, job.z1, (System.nanoTime() - job.start) / 1_000_000L);
    }
}
