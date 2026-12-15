package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.raids.RaidInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** Raid Dens' RaidInstance fields that have no public getter or setter: the timer, the shared HP and the per-player state. */
@Mixin(value = RaidInstance.class, remap = false)
public interface RaidInstanceAccessor {
    @Accessor("time")
    int raid_den_plus$getTime();

    @Accessor("time")
    void raid_den_plus$setTime(int time);

    @Accessor("maxTime")
    int raid_den_plus$getMaxTime();

    @Accessor("maxHealth")
    void raid_den_plus$setMaxHealth(float health);

    @Accessor("currentHealth")
    void raid_den_plus$setCurrentHealth(float health);

    /** Each player's cheers and catch rate. */
    @Accessor("playerMap")
    Map<UUID, RaidInstance.RaidPlayer> raid_den_plus$getPlayerMap();
}
