package dev.raiddenplus.solo;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface SoloEntity {
    @Nullable UUID raid_den_plus$soloFor();

    void raid_den_plus$soloFor(@Nullable UUID player);
}
