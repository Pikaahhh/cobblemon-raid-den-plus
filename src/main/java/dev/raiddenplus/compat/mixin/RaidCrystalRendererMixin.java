package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.client.block.RaidCrystalRenderer;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megaden.RedDistortionRenderer;
import dev.raiddenplus.megaden.RedDistortions;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;

@Mixin(value = RaidCrystalRenderer.class, remap = false)
public abstract class RaidCrystalRendererMixin {
    @Inject(method = "renderBeam", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideGreyBeam(RaidCrystalBlockEntity crystal, CallbackInfo info) {
        if (SvRaidHudClient.isGrey(crystal) || RedDistortions.get(crystal) != null) info.cancel();
    }

    @Inject(method = "renderLegacyBeacon", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideGreyBeacon(RaidCrystalBlockEntity crystal, Level level, PoseStack pose, MultiBufferSource buffers,
            float partial, CallbackInfo info) {
        if (SvRaidHudClient.isGrey(crystal) || RedDistortions.get(crystal) != null) info.cancel();
    }

    @WrapOperation(method = "actuallyRender*", at = @At(value = "INVOKE", target = "Lsoftware/bernie/geckolib/renderer/GeoBlockRenderer;actuallyRender"), remap = false)
    private void raid_den_plus$maxDen(RaidCrystalRenderer renderer, PoseStack pose, BlockEntity crystal, BakedGeoModel model,
            RenderType type, MultiBufferSource buffers, VertexConsumer buffer, boolean reRender, float partial, int light, int overlay,
            int colour, Operation<Void> original) {
        if (!reRender && (RedDistortionRenderer.draw(crystal, pose, buffers, partial) || MaxDenSpot.draw(crystal, pose, buffers, light)
                || MegaDenSpot.draw(crystal, pose, buffers, light, partial))) {
            return;
        }
        original.call(renderer, pose, crystal, model, type, buffers, buffer, reRender, partial, light, overlay, colour);
    }

    @Inject(method = "renderBeam(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;)V", at = @At("HEAD"), remap = false)
    private void raid_den_plus$maxBeamOf(@Coerce BlockEntity crystal, CallbackInfo info) {
        MaxDenSpot.setBeamCrystal(crystal);
    }

    @ModifyArg(method = "renderBeam(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;)V", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/client/block/RaidCrystalBeamRenderer;render"), index = 3, remap = false)
    private int raid_den_plus$maxBeam(int colour) { return MaxDenSpot.getBeamColour(colour); }
}
