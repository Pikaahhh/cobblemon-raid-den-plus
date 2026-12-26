package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.registry.custom.RaidDenPoolRegistry;
import com.necro.raid.dens.common.reloaders.RaidDenPoolReloadImpl;
import com.necro.raid.dens.common.structure.RaidDenPool;
import dev.raiddenplus.compat.DenPools;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the den pools as Raid Dens reads them. */
@Mixin(value = RaidDenPoolReloadImpl.class, remap = false)
public abstract class RaidDenPoolReadMixin {
    @Inject(method = "preLoad", at = @At("HEAD"))
    private void raid_den_plus$again(CallbackInfo info) {
        DenPools.forget();
    }

    @WrapOperation(method = "onLoad", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/registry/custom/RaidDenPoolRegistry;register"))
    private void raid_den_plus$read(RaidDenPoolRegistry registry, ResourceLocation id, RaidDenPool pool, Operation<Void> register) {
        DenPools.read(id, pool);
        register.call(registry, id, pool);
    }
}
