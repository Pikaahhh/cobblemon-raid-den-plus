package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import dev.raiddenplus.compat.SvRaidDenClear;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Without this blocks from the last den get left inside the new one
@Mixin(value = RaidRegion.class, remap = false)
public abstract class RaidDenClearMixin {
    @Unique
    private RaidRegion raid_den_plus$self() { return (RaidRegion) (Object) this; }

    @Inject(method = "startPlacement", at = @At("HEAD"))
    private void raid_den_plus$clearFirst(ServerLevel level, Runnable finish, CallbackInfo info) {
        SvRaidDenClear.startClearing(raid_den_plus$self(), level);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$waitForBox(CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$self().isPlacing() && SvRaidDenClear.isStillClearing(raid_den_plus$self())) info.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void raid_den_plus$onPlaced(CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValue()) SvRaidDenClear.removeJob(raid_den_plus$self());
    }

    @Inject(method = "cancelPlacement", at = @At("HEAD"))
    private void raid_den_plus$calledOff(CallbackInfo info) {
        SvRaidDenClear.removeJob(raid_den_plus$self());
    }
}
