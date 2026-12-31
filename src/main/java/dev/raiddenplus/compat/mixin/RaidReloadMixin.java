package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.reloaders.AbstractReloadImpl;
import dev.raiddenplus.megaden.MissingMegas;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractReloadImpl.class, remap = false)
public abstract class RaidReloadMixin {
    @Inject(method = "load", at = @At("HEAD"))
    private void raid_den_plus$beforeLoad(ResourceManager resources, CallbackInfo info) {
        MissingMegas.setResources(resources);
    }

    @Inject(method = "load", at = @At("TAIL"))
    private void raid_den_plus$afterLoad(CallbackInfo info) { MissingMegas.setResources(null); }
}
