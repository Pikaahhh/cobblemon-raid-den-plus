package dev.raiddenplus.solo;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** The one player an entity is sent to, or null for everyone. */
public interface SoloTag {
    @Nullable
    UUID raid_den_plus$soloFor();

    void raid_den_plus$soloFor(@Nullable UUID player);
}
