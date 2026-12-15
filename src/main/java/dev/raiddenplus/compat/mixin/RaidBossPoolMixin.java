package dev.raiddenplus.compat.mixin;

import com.google.gson.JsonObject;
import com.necro.raid.dens.common.reloaders.RaidBossReloadImpl;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips Raid Dens' built-in boss files (one star each, typed to match the species) so our own boss pool, which covers every
 * non-legendary species at 1 to 6 stars and the legendary and mythical ones at 7, is the only one loaded.
 */
@Mixin(value = RaidBossReloadImpl.class, remap = false)
public abstract class RaidBossPoolMixin {
    @Inject(method = "onLoad", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ownPool(ResourceLocation key, JsonObject object, CallbackInfo info) {
        if (key.getNamespace().equals("cobblemonraiddens")) info.cancel();
    }
}
