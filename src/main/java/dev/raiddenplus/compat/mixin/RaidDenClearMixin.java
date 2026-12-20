package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import dev.raiddenplus.compat.SvRaidDenClear;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clears a raid region to air before Raid Dens starts placing its den there (RaidRegion.startPlacement, SvRaidDenClear), so blocks
 * left from an earlier den don't show up inside the new one.
 */
@Mixin(value = RaidRegion.class, remap = false)
public abstract class RaidDenClearMixin {
    @Shadow
    public abstract boolean isPlacing();

    // There is only one overload, so no descriptor (it would name Minecraft types, which aren't remapped here).
    @Inject(method = "startPlacement", at = @At("HEAD"))
    private void raid_den_plus$clearFirst(ServerLevel level, Runnable finish, CallbackInfo info) {
        SvRaidDenClear.beforePlace((RaidRegion) (Object) this, level);
    }

    /** Holds the placement until the region's chunks are loaded and cleared. */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$waitForBox(ServerLevel level, CallbackInfoReturnable<Boolean> info) {
        if (isPlacing() && SvRaidDenClear.holds((RaidRegion) (Object) this)) info.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void raid_den_plus$placed(ServerLevel level, CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValue()) SvRaidDenClear.forget((RaidRegion) (Object) this);
    }

    @Inject(method = "cancelPlacement", at = @At("HEAD"))
    private void raid_den_plus$calledOff(CallbackInfo info) {
        SvRaidDenClear.forget((RaidRegion) (Object) this);
    }
}
