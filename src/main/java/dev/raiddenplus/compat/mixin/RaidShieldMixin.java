package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.SvRaidShield;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Passes every hit on a raid's shared HP (RaidInstance.syncHealth) through the Tera shield first (SvRaidShield.damage). */
@Mixin(value = RaidInstance.class, remap = false)
public abstract class RaidShieldMixin {
    @ModifyVariable(method = "syncHealth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float raid_den_plus$svShield(float damage) {
        return SvRaidShield.damage((RaidInstance) (Object) this, damage);
    }
}
