package dev.raiddenplus.solo;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.mixin.ChunkMapAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player entities. An entity added for one player (spawnFor, such as each player's copy of the boss after a won raid in
 * compat.SvRaidWin) is marked with that player before it enters the world (SoloTag, in memory). Vanilla entity tracking
 * (TrackedEntityMixin) then never sends it to anybody else, so nobody else sees or clicks it, and its own sounds reach that player
 * alone (SoloEntityMixin).
 *
 * <p>Copies are never saved (one that ends up in a save anyway is dropped on load, by TAG) and are dropped when their player logs out
 * and when the server stops; one whose chunk unloads is forgotten. They can be kept under a key (spawnFor with a key, get, remove) so
 * the code that made one can find it again. refresh makes tracking decide again at once who is sent an entity (SvRaidWin hides the
 * real boss from a player who sees their copy).
 */
public final class SoloEntities {
    public static final String TAG = "raid_den_plus.solo";

    private static final Map<UUID, Map<String, Entity>> KEYED = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<Entity>> OWNED = new ConcurrentHashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> SoloEntities.stopping(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> clear());
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> cleanup(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && owner(entity) == null) {
                RaidDenPlus.LOGGER.debug("Dropped a saved per-player {} as it loaded", entity.getType().toShortString());
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> {
            if (event.getLevel().isClientSide()) return;
            UUID player = owner(event.getEntity());
            if (player != null) forget(player, event.getEntity());
        });
    }

    /** Adds entity to this level for this player alone, kept under key for them (a copy already under it is dropped first). The player
     *  needn't be online. Returns null if the entity couldn't be added. */
    public static <E extends Entity> @Nullable E spawnFor(UUID player, ServerLevel level, @Nullable String key, E entity) {
        mark(entity, player);
        if (key != null) remove(player, key);
        if (!level.addFreshEntity(entity)) {
            RaidDenPlus.LOGGER.warn("Couldn't add per-player {} for {} to the world", entity.getType().toShortString(), player);
            return null;
        }
        OWNED.computeIfAbsent(player, id -> Collections.newSetFromMap(new ConcurrentHashMap<>())).add(entity);
        if (key != null) KEYED.computeIfAbsent(player, id -> new ConcurrentHashMap<>()).put(key, entity);
        return entity;
    }

    /** Marks an entity as this player's alone without adding it, for code that adds it itself. It is never saved from then on. */
    public static void mark(Entity entity, UUID player) {
        ((SoloTag) entity).raid_den_plus$soloFor(player);
        entity.addTag(TAG);
    }

    /** This player's copy under key, or null if it was never made or has been removed. */
    public static @Nullable Entity get(UUID player, String key) {
        Map<String, Entity> mine = KEYED.get(player);
        Entity entity = mine == null ? null : mine.get(key);
        if (entity != null && entity.isRemoved()) {
            mine.remove(key);
            return null;
        }
        return entity;
    }

    /** Discards this player's copy under key. */
    public static void remove(UUID player, String key) {
        Map<String, Entity> mine = KEYED.get(player);
        Entity entity = mine == null ? null : mine.remove(key);
        if (entity != null) drop(player, entity);
    }

    private static void drop(UUID player, Entity entity) {
        Set<Entity> owned = OWNED.get(player);
        if (owned != null) owned.remove(entity);
        if (!entity.isRemoved()) entity.discard();
    }

    /** A copy left the world (discarded, or its chunk unloaded): it is no longer kept for its player. */
    private static void forget(UUID player, Entity entity) {
        OWNED.computeIfPresent(player, (id, owned) -> {
            owned.remove(entity);
            return owned.isEmpty() ? null : owned;
        });
        KEYED.computeIfPresent(player, (id, mine) -> {
            mine.values().remove(entity);
            return mine.isEmpty() ? null : mine;
        });
    }

    /** The player this entity is a copy for, or null for everyone's. */
    public static @Nullable UUID owner(Entity entity) {
        return ((SoloTag) entity).raid_den_plus$soloFor();
    }

    /** Discards every copy for this player (on logout and server stop). */
    public static void cleanup(UUID player) {
        KEYED.remove(player);
        Set<Entity> owned = OWNED.remove(player);
        if (owned == null) return;
        for (Entity each : owned) if (!each.isRemoved()) each.discard();
    }

    /** Whether this viewer is sent this entity, checked by TrackedEntityMixin on top of broadcastToPlayer. A copy goes to its player
     *  alone. */
    public static boolean sentTo(Entity entity, ServerPlayer viewer) {
        if (entity == viewer) return true;
        UUID owner = owner(entity);
        return owner == null || owner.equals(viewer.getUUID());
    }

    /** Decides again, for every player in its level, who is sent this entity: it is sent to those who may see it and removed for the
     *  rest. */
    public static void refresh(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || entity.isRemoved()) return;
        Object tracked = ((ChunkMapAccessor) level.getChunkSource().chunkMap).raid_den_plus$entityMap().get(entity.getId());
        if (!(tracked instanceof SoloTracked each)) return;
        for (ServerPlayer player : level.players()) if (player != entity) each.raid_den_plus$update(player);
    }

    private static void stopping(MinecraftServer server) {
        int n = 0;
        for (UUID id : new HashSet<>(OWNED.keySet())) {
            Set<Entity> owned = OWNED.get(id);
            if (owned != null) for (Entity each : owned) if (!each.isRemoved()) n++;
            cleanup(id);
        }
        if (n > 0) RaidDenPlus.LOGGER.debug("Dropped {} per-player copies as the server stopped", n);
        clear();
    }

    private static void clear() {
        KEYED.clear();
        OWNED.clear();
    }
}
