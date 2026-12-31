package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.megafight.MegaFightTags;
import dev.raiddenplus.solo.SoloEntities;
import kotlin.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SvRaidCleanup {
    private record LoadedPokemon(PokemonEntity entity, long checkAt) {}

    // Entities load after blocks do so each chunk of a cleared den has to wait for them before it's checked
    private record WatchedDen(ServerLevel level, BlockPos pos, AABB box, long endsAt, List<ChunkPos> chunksLeft) {}

    private static final Deque<LoadedPokemon> JUST_LOADED = new ArrayDeque<>();
    private static final Set<PokemonEntity> KEPT_BOSSES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<WatchedDen> WATCHED_DENS = new ArrayList<>();
    private static long currentTick;

    static void register() {
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            // New bosses spawn before their raid knows about them, give it a second
            if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof PokemonEntity pokemon
                    && RaidUtils.isRaidDimension(level)) {
                JUST_LOADED.add(new LoadedPokemon(pokemon, currentTick + 20));
            }
        });

        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            JUST_LOADED.clear();
            KEPT_BOSSES.clear();
            WATCHED_DENS.clear();
        });

        CobblemonEvents.POKEMON_ENTITY_SAVE_TO_WORLD.subscribe(Priority.NORMAL, event -> {
            if (shouldSkipSaving(event.getPokemonEntity())) event.cancel();
            return Unit.INSTANCE;
        });
    }

    static void keepBoss(@Nullable PokemonEntity boss) {
        if (boss != null && !boss.isRemoved()) KEPT_BOSSES.add(boss);
    }

    static void watchDen(ServerLevel level, BlockPos pos, AABB box) {
        WATCHED_DENS.removeIf(watch -> watch.level == level && watch.pos.equals(pos));
        WATCHED_DENS.add(new WatchedDen(level, pos, box, currentTick + 1200, getChunks(box.minX, box.minZ, box.maxX - 1, box.maxZ - 1)));
    }

    static List<ChunkPos> getChunks(double x0, double z0, double x1, double z1) {
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(x0); x <= SectionPos.blockToSectionCoord(x1); x++) {
            for (int z = SectionPos.blockToSectionCoord(z0); z <= SectionPos.blockToSectionCoord(z1); z++) chunks.add(new ChunkPos(x, z));
        }
        return chunks;
    }

    static boolean isLeftover(Entity entity, boolean includeItems) {
        if (entity.isRemoved()) return false;
        if (entity instanceof ItemEntity) return includeItems;
        if (!(entity instanceof PokemonEntity pokemon) || !isUnowned(pokemon) || isSoloEntity(pokemon)
                || pokemon.getTags().contains(SvRaidHelpers.TAG) || pokemon.getTags().contains(MegaFightTags.IN_FIGHT)
                || pokemon.getBattleId() != null) {
            return false;
        }
        return !isRaidRunning(pokemon);
    }

    private static void tick() {
        currentTick++;
        while (!JUST_LOADED.isEmpty() && JUST_LOADED.getFirst().checkAt <= currentTick) {
            PokemonEntity pokemon = JUST_LOADED.removeFirst().entity;
            if (!pokemon.isRemoved() && isUnowned(pokemon) && !isSoloEntity(pokemon) && hasRaidId(pokemon) && !isRaidRunning(pokemon)) {
                pokemon.discard();
            }
        }
        if (currentTick % 20 == 0) {
            for (PokemonEntity boss : List.copyOf(KEPT_BOSSES)) {
                if (!boss.isRemoved() && SvRaidWin.isBossOfWin(boss)) continue;
                KEPT_BOSSES.remove(boss);
                if (!boss.isRemoved() && isUnowned(boss)) boss.discard();
            }
        }
        if (currentTick % 10 == 0) List.copyOf(WATCHED_DENS).forEach(SvRaidCleanup::removeLeftovers);
    }

    private static void removeLeftovers(WatchedDen watch) {
        AABB box = watch.box;
        // Leave the items if a player's still here since they might've dropped them
        boolean includeItems = watch.level.getEntitiesOfClass(ServerPlayer.class, box).isEmpty();
        for (ChunkPos chunk : List.copyOf(watch.chunksLeft)) {
            if (!watch.level.hasChunk(chunk.x, chunk.z) || !watch.level.areEntitiesLoaded(chunk.toLong())) continue;
            watch.chunksLeft.remove(chunk);
            AABB chunkBox = new AABB(Math.max(box.minX, chunk.getMinBlockX()), box.minY, Math.max(box.minZ, chunk.getMinBlockZ()),
                    Math.min(box.maxX, chunk.getMaxBlockX() + 1), box.maxY, Math.min(box.maxZ, chunk.getMaxBlockZ() + 1));
            watch.level.getEntitiesOfClass(Entity.class, chunkBox, entity -> isLeftover(entity, includeItems)).forEach(Entity::discard);
        }
        if (watch.chunksLeft.isEmpty() || currentTick >= watch.endsAt) WATCHED_DENS.remove(watch);
    }

    private static boolean shouldSkipSaving(@Nullable PokemonEntity pokemon) {
        if (pokemon == null || pokemon.level().isClientSide() || !RaidUtils.isRaidDimension(pokemon.level())
                || StandardDens.isInStandardDen(pokemon)) {
            return false;
        }
        return isSoloEntity(pokemon) || isUnowned(pokemon) && hasRaidId(pokemon);
    }

    // Says it's running if anything goes wrong, or we could remove a boss that's still being fought
    private static boolean isRaidRunning(PokemonEntity pokemon) {
        if (KEPT_BOSSES.contains(pokemon) || SvRaidWin.isBossOfWin(pokemon)) return true;
        try {
            return SvRaidAccess.isRaidBoss(pokemon);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean hasRaidId(PokemonEntity pokemon) {
        return ((IRaidAccessor) pokemon).crd_getRaidId() != null;
    }

    private static boolean isSoloEntity(Entity entity) { return entity.getTags().contains(SoloEntities.TAG); }

    private static boolean isUnowned(PokemonEntity pokemon) {
        try {
            return pokemon.getOwnerUUID() == null && (pokemon.getPokemon() == null || pokemon.getPokemon().getOwnerUUID() == null);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
