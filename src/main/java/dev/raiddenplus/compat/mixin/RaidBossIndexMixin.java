package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidTiers;
import dev.raiddenplus.megaden.MegaDens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes each boss's species and stars as Raid Dens registers it. */
@Mixin(value = RaidRegistry.class, remap = false)
public abstract class RaidBossIndexMixin {
    @Inject(method = "register", at = @At("HEAD"))
    private void raid_den_plus$index(RaidBoss boss, CallbackInfo info) {
        SvRaidTiers.indexed(boss);
        MegaDens.indexed(boss);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void raid_den_plus$forget(CallbackInfo info) {
        SvRaidTiers.forget();
        StandardDens.forget();
    }

    @Inject(method = "registerAll", at = @At("TAIL"))
    private void raid_den_plus$registered(CallbackInfo info) {
        StandardDens.registered();
        MegaDens.registered();
    }
}
