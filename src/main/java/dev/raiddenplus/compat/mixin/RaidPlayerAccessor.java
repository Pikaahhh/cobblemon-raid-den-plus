package dev.raiddenplus.compat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The cheers a player has left in a raid (Raid Dens' package-private RaidInstance.RaidPlayer). */
@Mixin(targets = "com.necro.raid.dens.common.raids.RaidInstance$RaidPlayer", remap = false)
public interface RaidPlayerAccessor {
    @Accessor("cheers")
    int raid_den_plus$getCheers();
}
