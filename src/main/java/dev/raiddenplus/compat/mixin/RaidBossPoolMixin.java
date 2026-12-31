package dev.raiddenplus.compat.mixin;

import com.google.gson.JsonObject;
import com.necro.raid.dens.common.reloaders.RaidBossReloadImpl;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MissingMegas;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Raid Dens' own bosses only go in standard dens and Megas need their Mega Stone to exist
@Mixin(value = RaidBossReloadImpl.class, remap = false)
public abstract class RaidBossPoolMixin {
    @Inject(method = "onLoad", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ownPool(ResourceLocation key, JsonObject object, CallbackInfo info) {
        if (StandardDens.holdBossFile(key, object) || MissingMegas.isMegaMissing(key, object)) info.cancel();
    }
}
