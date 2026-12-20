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

/**
 * Sends the outer glow of Cobblemon's send-out and recall beams through compat.AfterPack in a den with a shader pack. It
 * writes no depth, so the den's sky would be drawn over it.
 */
@Mixin(value = RenderHelperKt.class, remap = false)
public abstract class AfterPackBeamMixin {
    // renderBeaconBeam has a single overload and Minecraft types in its descriptor, so it is targeted by name. Its second buffer
    // is the see-through one.
    @WrapOperation(method = "renderBeaconBeam", at = @At(value = "INVOKE", ordinal = 1, remap = true,
            target = "Lnet/minecraft/client/renderer/MultiBufferSource;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), remap = false)
    private static VertexConsumer raid_den_plus$overTheSky(MultiBufferSource buffers, RenderType type, Operation<VertexConsumer> original) {
        return original.call(buffers, SvRaidDensClient.type() == null ? type : AfterPack.overlay(type, true));
    }
}
