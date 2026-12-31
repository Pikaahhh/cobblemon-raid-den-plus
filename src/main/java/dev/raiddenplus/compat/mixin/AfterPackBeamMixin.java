package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.AfterPack;
import dev.raiddenplus.compat.SvRaidDensClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// With a shader pack on the den's sky covers the glow unless it's drawn after
@Mixin(value = RenderHelperKt.class, remap = false)
public abstract class AfterPackBeamMixin {
    @WrapOperation(method = "renderBeaconBeam", at = @At(value = "INVOKE", ordinal = 1, remap = true, target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), remap = false)
    private static VertexConsumer raid_den_plus$overTheSky(MultiBufferSource buffers, RenderType type, Operation<VertexConsumer> original) {
        return original.call(buffers, SvRaidDensClient.getDenType() == null ? type : AfterPack.wrapOverlay(type, true));
    }
}
