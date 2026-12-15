package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.dimension.RaidRegion;
import dev.raiddenplus.compat.SvRaidDenClear;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears a raid region to air before Raid Dens starts placing its den there (RaidRegion.startPlacement, SvRaidDenClear), so blocks
 * left from an earlier den don't show up inside the new one.
 */
@Mixin(value = RaidRegion.class, remap = false)
public abstract class RaidDenClearMixin {
    // There is only one overload, so no descriptor (it would name Minecraft types, which aren't remapped here).
    @Inject(method = "startPlacement", at = @At("HEAD"))
    private void raid_den_plus$clearFirst(ServerLevel level, Runnable finish, CallbackInfo info) {
        SvRaidDenClear.beforePlace((RaidRegion) (Object) this, level);
    }
}
