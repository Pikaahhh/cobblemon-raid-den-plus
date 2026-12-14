package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.necro.raid.dens.common.client.block.RaidCrystalRenderer;
import dev.raiddenplus.compat.MaxDenSpot;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;

/**
 * Draws a Max den's crystal as a Power Spot with a red beam (compat.MaxDenSpot).
 * <p>RaidCrystalRenderer.actuallyRender queues the beam, then draws the crystal through GeckoLib's super.actuallyRender; that super
 * call is what gets replaced. Raid Dens ships intermediary names, so no selector here names a Minecraft type: "actuallyRender*"
 * also matches its two bridge methods, but only the real one makes the call.
 */
@Mixin(value = RaidCrystalRenderer.class, remap = false)
public abstract class MaxDenSpotMixin {
    @WrapOperation(method = "actuallyRender*",
            at = @At(value = "INVOKE", target = "Lsoftware/bernie/geckolib/renderer/GeoBlockRenderer;actuallyRender"),
            remap = false)
    private void raid_den_plus$maxDen(RaidCrystalRenderer renderer, PoseStack pose, BlockEntity crystal, BakedGeoModel model, RenderType type,
                                      MultiBufferSource buffers, VertexConsumer buffer, boolean reRender, float partial, int light, int overlay,
                                      int colour, Operation<Void> original) {
        if (!reRender && MaxDenSpot.draw(crystal, pose, buffers, light)) return;
        original.call(renderer, pose, crystal, model, type, buffers, buffer, reRender, partial, light, overlay, colour);
    }

    @Inject(method = "renderBeam(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;F)V", at = @At("HEAD"), remap = false)
    private void raid_den_plus$maxBeamOf(@Coerce BlockEntity crystal, float partial, CallbackInfo info) {
        MaxDenSpot.beaming(crystal);
    }

    @ModifyArg(method = "renderBeam(Lcom/necro/raid/dens/common/blocks/entity/RaidCrystalBlockEntity;F)V",
            at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/client/block/RaidCrystalBeamRenderer;render"),
            index = 3, remap = false)
    private int raid_den_plus$maxBeam(int colour) {
        return MaxDenSpot.beam(colour);
    }
}
