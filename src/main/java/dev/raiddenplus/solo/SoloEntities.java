package dev.raiddenplus.solo;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.mixin.ChunkMapAccessor;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class SoloEntities {
    public static final String TAG = "raid_den_plus.solo";
    private static final Map<UUID, Map<String, Entity>> ENTITIES_BY_KEY = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<Entity>> ENTITIES_BY_PLAYER = new ConcurrentHashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            List.copyOf(ENTITIES_BY_PLAYER.keySet()).forEach(SoloEntities::removeAll);
            clear();
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> clear());
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> removeAll(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            // Solo entities shouldn't get saved but one without an owner is left over from before a restart
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && getOwner(entity) == null) event.setCanceled(true);
        });

        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> {
            UUID player = null;
            if (!event.getLevel().isClientSide()) player = getOwner(event.getEntity());
            if (player != null) forget(player, event.getEntity());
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
