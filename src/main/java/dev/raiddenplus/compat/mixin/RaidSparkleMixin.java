package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.client.block.RaidCrystalSparkleRenderer;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.megaden.RedDistortions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RaidCrystalSparkleRenderer.class, remap = false)
public abstract class RaidSparkleMixin {
    @Inject(method = "sparkle", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$hideSparkle(RaidCrystalBlockEntity crystal, CallbackInfo info) {
        if (SvRaidHudClient.isCleared(crystal.getBlockPos()) || RedDistortions.get(crystal) != null) info.cancel();
    }
}
