package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.SvRaidTiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes each boss's species and star as Raid Dens registers it from its file (SvRaidTiers.indexed), since afterwards it only keeps
 * the boss on disk until something asks for it. The notes are dropped with the rest of the registry on a reload.
 */
@Mixin(value = RaidRegistry.class, remap = false)
public abstract class RaidBossIndexMixin {
    @Inject(method = "register", at = @At("HEAD"))
    private void raid_den_plus$index(RaidBoss boss, CallbackInfo info) {
        SvRaidTiers.indexed(boss);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void raid_den_plus$forget(CallbackInfo info) {
        SvRaidTiers.forget();
    }
}
