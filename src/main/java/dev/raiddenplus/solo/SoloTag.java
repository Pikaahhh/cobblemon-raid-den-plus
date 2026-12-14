package dev.raiddenplus.solo;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Added to every Entity by SoloEntityMixin for SoloEntities (server side only, never saved): the one player the entity is sent to, or
 *  null for everyone. */
public interface SoloTag {
    @Nullable UUID raid_den_plus$soloFor();

    void raid_den_plus$soloFor(@Nullable UUID player);
}
