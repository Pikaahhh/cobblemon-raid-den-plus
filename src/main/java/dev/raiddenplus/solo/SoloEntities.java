package dev.raiddenplus.solo;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.mixin.ChunkMapAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class SoloEntities {
    public static final String TAG = "raid_den_plus.solo";
    private static final Map<UUID, Map<String, Entity>> ENTITIES_BY_KEY = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<Entity>> ENTITIES_BY_PLAYER = new ConcurrentHashMap<>();

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            List.copyOf(ENTITIES_BY_PLAYER.keySet()).forEach(SoloEntities::removeAll);
            clear();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> removeAll(handler.getPlayer().getUUID()));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            // Solo entities shouldn't get saved but one without an owner is left over from before a restart
            if (entity.getTags().contains(TAG) && getOwner(entity) == null) entity.discard();
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            UUID player = getOwner(entity);
            if (player != null) forget(player, entity);
        });
    }

    public static <E extends Entity> @Nullable E spawnFor(UUID player, ServerLevel level, @Nullable String key, E entity) {
        assignTo(entity, player);
        if (key != null) remove(player, key);
        if (!level.addFreshEntity(entity)) {
            RaidDenPlus.LOGGER.warn("Couldn't add per-player {} for {} to the world", entity.getType().toShortString(), player);
            return null;
        }
        ENTITIES_BY_PLAYER.computeIfAbsent(player, id -> ConcurrentHashMap.newKeySet()).add(entity);
        if (key != null) ENTITIES_BY_KEY.computeIfAbsent(player, id -> new ConcurrentHashMap<>()).put(key, entity);
        return entity;
    }

    public static void assignTo(Entity entity, UUID player) {
        ((SoloEntity) entity).raid_den_plus$soloFor(player);
        entity.addTag(TAG);
    }

    public static @Nullable Entity get(UUID player, String key) {
        Map<String, Entity> byKey = ENTITIES_BY_KEY.get(player);
        Entity entity = byKey == null ? null : byKey.get(key);
        if (entity == null || !entity.isRemoved()) return entity;
        byKey.remove(key);
        return null;
    }

    public static void remove(UUID player, String key) {
        Map<String, Entity> byKey = ENTITIES_BY_KEY.get(player);
        Entity entity = byKey == null ? null : byKey.remove(key);
        if (entity == null) return;
        Set<Entity> owned = ENTITIES_BY_PLAYER.get(player);
        if (owned != null) owned.remove(entity);
        if (!entity.isRemoved()) entity.discard();
    }

    private static void forget(UUID player, Entity entity) {
        ENTITIES_BY_PLAYER.computeIfPresent(player, (id, owned) -> {
            owned.remove(entity);
            if (owned.isEmpty()) return null;
            return owned;
        });
        ENTITIES_BY_KEY.computeIfPresent(player, (id, byKey) -> {
            byKey.values().remove(entity);
            if (byKey.isEmpty()) return null;
            return byKey;
        });
    }

    public static @Nullable UUID getOwner(Entity entity) {
        return ((SoloEntity) entity).raid_den_plus$soloFor();
    }

    public static void removeAll(UUID player) {
        ENTITIES_BY_KEY.remove(player);
        Set<Entity> owned = ENTITIES_BY_PLAYER.remove(player);
        if (owned == null) return;
        for (Entity entity : owned) if (!entity.isRemoved()) entity.discard();
    }

    public static boolean isSentTo(Entity entity, ServerPlayer viewer) {
        UUID owner = entity != viewer ? getOwner(entity) : null;
        return owner == null || owner.equals(viewer.getUUID());
    }

    public static void refreshViewers(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || entity.isRemoved()) return;
        Object trackedEntity = ((ChunkMapAccessor) level.getChunkSource().chunkMap).raid_den_plus$entityMap().get(entity.getId());
        if (!(trackedEntity instanceof SoloTrackedEntity soloTracked)) return;
        for (ServerPlayer player : level.players()) if (player != entity) soloTracked.raid_den_plus$update(player);
    }

    private static void clear() {
        ENTITIES_BY_KEY.clear();
        ENTITIES_BY_PLAYER.clear();
    }
}
