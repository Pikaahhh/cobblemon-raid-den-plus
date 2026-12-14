package dev.raiddenplus.solo;

import net.minecraft.server.level.ServerPlayer;

/** Added to ChunkMap.TrackedEntity (TrackedEntityMixin) so SoloEntities can make it check again whether a player is sent the entity. */
public interface SoloTracked {
    void raid_den_plus$update(ServerPlayer player);
}
