package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.reloaders.RaidTemplateReloadImpl;
import dev.raiddenplus.compat.DenPools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Puts the den pools back after Raid Dens has emptied their registry. */
@Mixin(value = RaidTemplateReloadImpl.class, remap = false)
public abstract class RaidDenPoolsMixin {
    @WrapOperation(method = "preLoad", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/registry/custom/RaidDenPoolRegistry;clear()V"))
    private void raid_den_plus$keepPools(RaidDenPoolRegistry registry, Operation<Void> clear) {
        clear.call(registry);
        DenPools.putBack(registry);
    }
}
