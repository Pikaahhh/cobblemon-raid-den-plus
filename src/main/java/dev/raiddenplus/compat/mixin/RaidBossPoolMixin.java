package dev.raiddenplus.compat.mixin;

import com.google.gson.JsonObject;
import com.necro.raid.dens.common.reloaders.RaidBossReloadImpl;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MegaNeeds;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips Raid Dens' built-in boss files so only our own boss pool is loaded. */
@Mixin(value = RaidBossReloadImpl.class, remap = false)
public abstract class RaidBossPoolMixin {
    @Inject(method = "onLoad", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ownPool(ResourceLocation key, JsonObject object, CallbackInfo info) {
        if (StandardDens.hold(key, object) || MegaNeeds.missing(key, object)) info.cancel();
    }
}
