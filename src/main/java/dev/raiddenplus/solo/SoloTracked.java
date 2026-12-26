package dev.raiddenplus.solo;

import net.minecraft.server.level.ServerPlayer;

/** Lets SoloEntities check again whether a player is sent an entity. */
public interface SoloTracked {
    void raid_den_plus$update(ServerPlayer player);
}
