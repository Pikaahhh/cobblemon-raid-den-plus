package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.reloaders.AbstractReloadImpl;
import dev.raiddenplus.megaden.MegaNeeds;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells MegaNeeds where Raid Dens' files are being read from. */
@Mixin(value = AbstractReloadImpl.class, remap = false)
public abstract class RaidReloadMixin {
    @Inject(method = "load", at = @At("HEAD"))
    private void raid_den_plus$reading(ResourceManager resources, CallbackInfo info) {
        MegaNeeds.reading(resources);
    }

    @Inject(method = "load", at = @At("TAIL"))
    private void raid_den_plus$read(ResourceManager resources, CallbackInfo info) {
        MegaNeeds.reading(null);
    }
}
