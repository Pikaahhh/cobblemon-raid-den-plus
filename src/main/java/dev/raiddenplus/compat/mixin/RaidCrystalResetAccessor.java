package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidResetContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A crystal's last reset, so a swapped boss keeps the den's clock (SvRaidCycle.fitSix). */
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public interface RaidCrystalResetAccessor {
    @Accessor("lastReset")
    RaidResetContext raid_den_plus$getLastReset();

    @Accessor("lastReset")
    void raid_den_plus$setLastReset(RaidResetContext reset);
}
