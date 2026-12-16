package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import kotlin.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Raid bosses never outlive their raid in the raid dimension.
 * <p>
 * A won raid in one of our dens keeps its boss standing (SvRaidWin: no faint, no closeInstance explosion or discard), and Raid Dens saves
 * its bosses like any wild Pokémon. Region clears (Raid Dens' clearRegion, SvRaidDenClear) look for entities straight away, but a
 * chunk's entities load from entity storage a few ticks after its blocks. Once a region's chunks have unloaded, a clear finds
 * nothing, and the old boss would load back in beside the next one fought there.
 * <ul>
 * <li>Won bosses: SvRaidWin.stopped hands over every boss it keeps standing. Once no player of its win is still in the den (each
 *     pressed Next, logged out or left) the boss is discarded.</li>
 * <li>Not saved: a raid boss nobody owns, or a player's copy, in the raid dimension is never written to the save
 *     (POKEMON_ENTITY_SAVE_TO_WORLD, cancelled), so a chunk unloading or a server stopping mid-raid leaves nothing behind. Raid Dens
 *     keeps a running raid's region loaded and keeps no raid over a restart, so nothing is lost.</li>
 * <li>Load guard: a raid boss loaded from a save in the raid dimension is looked at LOAD_CHECK ticks later, and goes
 *     unless it is the boss of a raid running now (the very entity) or of a win still going on.</li>
 * <li>After a den's clear (SvRaidDenClear) its box is watched for WATCH_TICKS, and each of its chunks is swept again once its entities
 *     have loaded, for the same leftovers the clear takes.</li>
 * </ul>
 * Never touched: anything owned, helpers and their Pokémon, the players' copies, anything in a battle, the boss of a running raid or of
 * a win still going on.
 */
public final class SvRaidCleanup {
    /** Ticks: from an entity loading to its check; between passes over won bosses and over watches; how long a den's box is watched. */
    private static final int LOAD_CHECK = 20, KEPT_EVERY = 20, WATCH_EVERY = 10, WATCH_TICKS = 1200;

    private record Loaded(PokemonEntity entity, long due) {}

    private static final class Watch {
        final ServerLevel level;
        final BlockPos at;
        final AABB box;
        final int cx0, cz0, cx1, cz1;
        final long until;
        final Set<Long> done = new HashSet<>();
        int removed;

        Watch(ServerLevel level, BlockPos at, AABB box, long until) {
            this.level = level;
            this.at = at;
            this.box = box;
            this.cx0 = SectionPos.blockToSectionCoord(box.minX);
            this.cz0 = SectionPos.blockToSectionCoord(box.minZ);
            this.cx1 = SectionPos.blockToSectionCoord(box.maxX - 1);
            this.cz1 = SectionPos.blockToSectionCoord(box.maxZ - 1);
            this.until = until;
        }

        int chunks() {
            return (cx1 - cx0 + 1) * (cz1 - cz0 + 1);
        }
    }

    private static final List<Loaded> LOADED = new ArrayList<>();
    private static final Set<PokemonEntity> KEPT = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<Watch> WATCHES = new ArrayList<>();
    private static final Set<Entity> UNSAVED_LOGGED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static long tick;

    private SvRaidCleanup() {}

    /** Called from SvRaidWin.register. */
    static void init() {
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof PokemonEntity pokemon && RaidUtils.isRaidDimension(level)) {
                LOADED.add(new Loaded(pokemon, tick + LOAD_CHECK));
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> SvRaidCleanup.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            LOADED.clear();
            KEPT.clear();
            WATCHES.clear();
        });
        CobblemonEvents.POKEMON_ENTITY_SAVE_TO_WORLD.subscribe(Priority.NORMAL, event -> {
            PokemonEntity entity = event.getPokemonEntity();
            if (unsaved(entity)) {
                event.cancel();
                if (UNSAVED_LOGGED.add(entity)) RaidDenPlus.LOGGER.debug("{} (entity {}) at {} isn't saved: a raid {} only lasts as long as its raid",
                        name(entity), entity.getId(), entity.blockPosition().toShortString(), solo(entity) ? "boss's copy" : "boss");
            }
            return Unit.INSTANCE;
        });
    }

    /** Called from SvRaidWin.stopped: a won raid's boss, kept standing for the win; it goes once nobody of its win is left in the den. */
    static void kept(@Nullable PokemonEntity boss) {
        if (boss != null && !boss.isRemoved()) KEPT.add(boss);
    }

    /** Called from SvRaidDenClear right after it has cleared a den's box: the box's chunks are swept again as their entities load. */
    static void watch(ServerLevel level, BlockPos at, AABB box) {
        WATCHES.removeIf(w -> w.level == level && w.at.equals(at));
        WATCHES.add(new Watch(level, at, box, tick + WATCH_TICKS));
    }

    /** What a den's clear takes: a dropped item (when items is true), or a wild Pokémon nobody owns that isn't a helper's, a player's
     *  copy, in a battle, or the boss of a running raid or of a win still going on. */
    static boolean stale(Entity e, boolean items) {
        if (e.isRemoved()) return false;
        if (e instanceof ItemEntity) return items;
        if (!(e instanceof PokemonEntity p) || !unowned(p) || solo(p) || p.getTags().contains(SvRaidHelpers.TAG) || p.getBattleId() != null) return false;
        return !running(p);
    }

    /** Discards an entity, with one log line giving the reason. */
    static void removed(Entity e, String why) {
        UUID id = e instanceof PokemonEntity p ? raidId(p) : null;
        RaidDenPlus.LOGGER.debug("{} (entity {}{}) at {} removed: {}", name(e), e.getId(),
                id == null ? "" : ", raid " + id.toString().substring(0, 8), e.blockPosition().toShortString(), why);
        e.discard();
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!LOADED.isEmpty()) {
            List<Loaded> due = new ArrayList<>();
            LOADED.removeIf(l -> {
                if (l.due > tick) return false;
                due.add(l);
                return true;
            });
            for (Loaded l : due) {
                PokemonEntity p = l.entity;
                if (p.isRemoved() || !unowned(p) || solo(p) || raidId(p) == null || running(p)) continue;
                removed(p, "a raid boss loaded in the raid dimension, but its raid isn't running and no win of it is going on");
            }
        }
        if (tick % KEPT_EVERY == 0 && !KEPT.isEmpty()) {
            for (PokemonEntity boss : List.copyOf(KEPT)) {
                if (boss.isRemoved()) {
                    KEPT.remove(boss);
                    continue;
                }
                if (SvRaidWin.inWin(boss)) continue;
                KEPT.remove(boss);
                removed(boss, "the boss of a won raid, kept standing for the win; nobody of its win is in the den any more");
            }
        }
        if (tick % WATCH_EVERY == 0 && !WATCHES.isEmpty()) {
            for (Watch w : List.copyOf(WATCHES)) sweep(w);
        }
    }

    private static void sweep(Watch w) {
        boolean items = w.level.getEntitiesOfClass(ServerPlayer.class, w.box).isEmpty();
        for (int cx = w.cx0; cx <= w.cx1; cx++) {
            for (int cz = w.cz0; cz <= w.cz1; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                if (w.done.contains(key) || !w.level.hasChunk(cx, cz) || !w.level.areEntitiesLoaded(key)) continue;
                w.done.add(key);
                AABB slice = new AABB(Math.max(w.box.minX, cx << 4), w.box.minY, Math.max(w.box.minZ, cz << 4),
                        Math.min(w.box.maxX, (cx << 4) + 16), w.box.maxY, Math.min(w.box.maxZ, (cz << 4) + 16));
                for (Entity e : w.level.getEntitiesOfClass(Entity.class, slice, e -> stale(e, items))) {
                    removed(e, "loaded into the den's box at " + w.at.getX() + "," + w.at.getZ() + " after it was cleared");
                    w.removed++;
                }
            }
        }
        boolean all = w.done.size() >= w.chunks();
        if (all || tick >= w.until) {
            WATCHES.remove(w);
            RaidDenPlus.LOGGER.debug("region at {},{}: {} of {} chunk(s) swept once their entities loaded{}, {} leftover(s) removed",
                    w.at.getX(), w.at.getZ(), w.done.size(), w.chunks(), all ? "" : " (the rest never loaded in time)", w.removed);
        }
    }

    /** In the raid dimension, a raid boss nobody owns or a player's copy: never saved. */
    private static boolean unsaved(@Nullable PokemonEntity entity) {
        if (entity == null || entity.level().isClientSide() || !RaidUtils.isRaidDimension(entity.level())) return false;
        return solo(entity) || unowned(entity) && raidId(entity) != null;
    }

    /** The boss of a raid running now (the very entity Raid Dens' RaidInstance holds), or of a win still going on (SvRaidWin). */
    private static boolean running(PokemonEntity p) {
        if (KEPT.contains(p) || SvRaidWin.inWin(p)) return true;
        try {
            for (RaidInstance raid : SvRaidAccess.raids()) if (raid.getBossEntity() == p) return true;
            return false;
        } catch (RuntimeException e) {
            return true;   // can't tell, so leave it
        }
    }

    private static @Nullable UUID raidId(PokemonEntity p) {
        return ((IRaidAccessor) p).crd_getRaidId();
    }

    private static boolean solo(Entity e) {
        return e.getTags().contains(SoloEntities.TAG);
    }

    private static boolean unowned(PokemonEntity p) {
        try {
            return p.getOwnerUUID() == null && (p.getPokemon() == null || p.getPokemon().getOwnerUUID() == null);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String name(Entity e) {
        try {
            if (e instanceof PokemonEntity p && p.getPokemon() != null) return p.getPokemon().getSpecies().getName();
        } catch (RuntimeException ignored) {
            // falls back to the entity's own name
        }
        return e.getName().getString();
    }
}
