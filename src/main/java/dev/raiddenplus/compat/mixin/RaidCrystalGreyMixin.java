package dev.raiddenplus.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.client.block.RaidCrystalRenderer;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A crystal this player has beaten is drawn like an inactive one, with no beam (SvRaidHudClient.grey). The grey texture is
 * RaidCrystalGreyTextureMixin. Both targets are private and not overloaded, so the selectors are by name.
 */
@Mixin(value = RaidCrystalRenderer.class, remap = false)
public abstract class RaidCrystalGreyMixin {
    @Inject(method = "renderBeam", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svGreyNoBeam(RaidCrystalBlockEntity crystal, float partial, CallbackInfo info) {
        if (SvRaidHudClient.grey(crystal)) info.cancel();
    }

    @Inject(method = "renderLegacyBeacon", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$svGreyNoBeacon(RaidCrystalBlockEntity crystal, Level level, PoseStack pose, MultiBufferSource buffers, float partial,
                                              CallbackInfo info) {
        if (SvRaidHudClient.grey(crystal)) info.cancel();
    }
}
