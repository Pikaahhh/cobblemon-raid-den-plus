package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.registry.RaidDenRegistry;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidRegionAccessor;
import dev.raiddenplus.solo.SoloEntities;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Clears a raid region to air just before Raid Dens places its den there (RaidDenClearMixin), so a den never shows blocks left
 * from the one fought there before.
 * <p>
 * Raid Dens puts every raid on a 2000-block grid in its raid dimension and gives the next raid the lowest free grid point
 * (RaidRegionHelper, an in-memory map). RaidRegion.placeStructure only places the den template, and our dens leave out air, so
 * anything already there stays wherever the new den has no block. Raid Dens' own RaidRegion.clearRegion only runs when a raid
 * closes, and the region map isn't saved, so after a restart, or when a raid never closes cleanly, a used grid point is handed
 * out again without being cleared. A Max den placed over a Tera dome kept the dome's rim and gem blocks, for example.
 * <p>
 * The cleared box covers every den Raid Dens could place at the region, as placed (origin is
 * BlockPos.containing(centre bottom-centre + raid_pois offset), no rotation): every sv_*.nbt the template manager lists, Raid
 * Dens' default den and the den being placed. For our dens that is the Max den's box, centre + (-116, -3, -131) to
 * (116, 16, 101), with the Tera domes inside it; Raid Dens' basic den reaches y 19. That is up to 15 x 15 chunks, which the Max
 * den's placement loads anyway. Only non-air blocks are set, section by section, skipping all-air sections, with flags that skip
 * neighbour and shape updates and drops. Wild Pokémon and dropped items left in the box go too (bosses of earlier raids stay standing
 * at their wins, and Raid Dens' clearRegion doesn't always run); players and their Pokémon are left alone. Light stays correct: each
 * cleared block goes through the normal setBlock light check, so the old den's light blocks take their light with them, at the
 * same cost per block as placeInWorld already pays for the new den.
 * <p>
 * A boss whose raid is gone is dropped as it loads (register). Raid Dens saves its bosses and only removes them when a raid closes,
 * so after a crash or a server stop mid-raid the old boss stays in the raid dimension and turns up beside the next boss fought at
 * that grid point.
 */
public final class SvRaidDenClear {
    // The dens hold no containers, so block entity side effects don't matter here.
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private SvRaidDenClear() {}

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            // a player's own copy of a beaten boss (SoloEntities) still reads as a boss of the closed raid, and is meant to stay
            if (!(entity instanceof PokemonEntity) || !RaidUtils.isRaidDimension(level) || entity.getTags().contains(SoloEntities.TAG)) return;
            IRaidAccessor raid = (IRaidAccessor) entity;
            if (!raid.crd_isRaidBoss()) return;
            UUID id = raid.crd_getRaidId();
            if (id != null && RaidHelper.ACTIVE_RAIDS.containsKey(id)) return;
            RaidDenPlus.LOGGER.debug("Dropped a raid boss left from a raid that's gone ({} at {})", entity.getName().getString(), entity.blockPosition());
            entity.discard();
        });
    }

    /** Called from RaidDenClearMixin at the start of RaidRegion.placeStructure(ServerLevel). */
    public static void beforePlace(RaidRegion region, ServerLevel level) {
        if (!RaidUtils.isRaidDimension(level)) return;
        try {
            clear(level, region.centre(), ((RaidRegionAccessor) region).raid_den_plus$getStructure());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't clear the raid region before its den was placed", e);
        }
    }

    private static void clear(ServerLevel level, BlockPos at, ResourceLocation den) {
        long start = System.nanoTime();
        StructureTemplateManager templates = level.getServer().getStructureManager();
        Set<ResourceLocation> dens = new LinkedHashSet<>();
        templates.listTemplates()
                .filter(id -> id.getNamespace().equals("raid_den_plus") && id.getPath().startsWith("raid_den/sv_"))
                .forEach(dens::add);
        dens.add(RaidDenRegistry.DEFAULT);
        if (den != null) dens.add(den);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        Vec3 bottom = Vec3.atBottomCenterOf(at);
        for (ResourceLocation id : dens) {
            if (RaidDenRegistry.isNotValidStructure(id)) continue;
            Optional<StructureTemplate> template = templates.get(id);
            if (template.isEmpty()) continue;
            Vec3i size = template.get().getSize();
            if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) continue;
            BlockPos origin = BlockPos.containing(bottom.add(RaidDenRegistry.getOffset(id)));
            x0 = Math.min(x0, origin.getX());
            y0 = Math.min(y0, origin.getY());
            z0 = Math.min(z0, origin.getZ());
            x1 = Math.max(x1, origin.getX() + size.getX() - 1);
            y1 = Math.max(y1, origin.getY() + size.getY() - 1);
            z1 = Math.max(z1, origin.getZ() + size.getZ() - 1);
        }
        if (x0 > x1) return;
        y0 = Math.max(y0, level.getMinBuildHeight());
        y1 = Math.min(y1, (level.getMaxBuildHeight() - 1));
        if (y0 > y1) return;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int cleared = 0;
        for (int cx = SectionPos.blockToSectionCoord(x0); cx <= SectionPos.blockToSectionCoord(x1); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(z0); cz <= SectionPos.blockToSectionCoord(z1); cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                int bx0 = Math.max(x0, cx << 4), bx1 = Math.min(x1, (cx << 4) + 15);
                int bz0 = Math.max(z0, cz << 4), bz1 = Math.min(z1, (cz << 4) + 15);
                for (int sy = SectionPos.blockToSectionCoord(y0); sy <= SectionPos.blockToSectionCoord(y1); sy++) {
                    int index = chunk.getSectionIndexFromSectionY(sy);
                    if (index < 0 || index >= chunk.getSectionsCount()) continue;
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.hasOnlyAir()) continue;
                    int by0 = Math.max(y0, sy << 4), by1 = Math.min(y1, (sy << 4) + 15);
                    for (int y = by0; y <= by1; y++) {
                        for (int z = bz0; z <= bz1; z++) {
                            for (int x = bx0; x <= bx1; x++) {
                                if (section.getBlockState(x & 15, y & 15, z & 15).isAir()) continue;
                                level.setBlock(pos.set(x, y, z), air, FLAGS);
                                cleared++;
                            }
                        }
                    }
                }
            }
        }
        // earlier raids' bosses stay standing at their wins (SvRaidWin), so they and any dropped items go before the new boss comes
        int gone = 0;
        AABB box = new AABB(x0, y0 - 8, z0, x1 + 1, y1 + 32, z1 + 1);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box,
                e -> e instanceof ItemEntity || e instanceof PokemonEntity p && p.getOwnerUUID() == null)) {
            e.discard();
            gone++;
        }
        if (gone > 0) RaidDenPlus.LOGGER.debug("region at {},{}: {} leftover wild Pokemon and item(s) removed", at.getX(), at.getZ(), gone);
        RaidDenPlus.LOGGER.debug("cleared region at {},{} ({} blocks) before placing {} (box {},{},{} to {},{},{}; {} ms)",
                at.getX(), at.getZ(), cleared, den, x0, y0, z0, x1, y1, z1, (System.nanoTime() - start) / 1_000_000L);
    }
}
