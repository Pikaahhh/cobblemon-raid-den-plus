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

@Mixin(value = RaidDenPoolReloadImpl.class, remap = false)
public abstract class RaidDenPoolReadMixin {
    @Inject(method = "preLoad", at = @At("HEAD"))
    private void raid_den_plus$clearPools(CallbackInfo info) { DenPools.clear(); }

    @WrapOperation(method = "onLoad", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/registry/custom/RaidDenPoolRegistry;register"))
    private void raid_den_plus$rememberPool(RaidDenPoolRegistry registry, ResourceLocation id, RaidDenPool pool, Operation<Void> register) {
        DenPools.remember(id, pool);
        register.call(registry, id, pool);
    }
}
