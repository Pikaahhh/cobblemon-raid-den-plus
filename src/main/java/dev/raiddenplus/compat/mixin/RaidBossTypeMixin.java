package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.compat.SvRaidTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes a boss report the raid's rolled Tera type while one is set (SvRaidTypes). */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossTypeMixin {
    @Inject(method = "getType", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$rolledType(CallbackInfoReturnable<RaidType> info) {
        RaidType type = SvRaidTypes.context();
        if (type != null) info.setReturnValue(type);
    }
}
