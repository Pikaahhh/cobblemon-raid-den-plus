package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/** Keeps a won raid's arena until everyone has left it. */
@Mixin(value = RaidRegionHelper.class, remap = false)
public abstract class RaidRegionMixin {
    @Inject(method = "clearRegion", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$megaWin(UUID raid, ServerLevel level, CallbackInfo info) {
        if (MegaRaids.keeps(raid)) info.cancel();
    }
}
