package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.client.block.RaidCrystalSparkleRenderer;
import dev.raiddenplus.compat.SvRaidHudClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No sparkles off a crystal this player has beaten (SvRaidHudClient.cleared). */
@Mixin(value = RaidCrystalSparkleRenderer.class, remap = false)
public abstract class RaidSparkleMixin {
    @Inject(method = "sparkle", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$svNoSparkle(RaidCrystalBlockEntity crystal, CallbackInfo info) {
        if (SvRaidHudClient.cleared(crystal.getBlockPos())) info.cancel();
    }
}
