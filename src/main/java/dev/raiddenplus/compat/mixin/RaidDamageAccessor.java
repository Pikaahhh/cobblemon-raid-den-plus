package dev.raiddenplus.compat.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The damage a player has dealt in a raid, as Raid Dens counts it towards required_damage (RaidSession.DamageRecord). */
@Mixin(targets = "com.necro.raid.dens.common.raids.RaidSession$DamageRecord", remap = false)
public interface RaidDamageAccessor {
    @Accessor("damage")
    float raid_den_plus$getDamage();

    @Accessor("damage")
    void raid_den_plus$setDamage(float damage);
}
