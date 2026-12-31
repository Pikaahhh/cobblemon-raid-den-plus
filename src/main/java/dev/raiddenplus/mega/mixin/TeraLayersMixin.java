package dev.raiddenplus.mega.mixin;

import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.mega.TeraLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PosableModel.class, remap = false)
public abstract class TeraLayersMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;", remap = true), remap = false)
    private VertexConsumer raid_den_plus$crystalLayer(MultiBufferSource provider, RenderType type, Operation<VertexConsumer> original,
            @Local ModelLayer layer, @Local(argsOnly = true) PoseStack pose) {
        RenderType crystal = TeraLayers.getCrystalLayer((PosableModel) (Object) this, layer);
        return TeraLayers.addRim(pose, original.call(provider, crystal != null ? crystal : type));
    }
}
