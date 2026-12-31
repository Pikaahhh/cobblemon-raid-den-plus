package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.SvRaidShieldSize;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PosableEntityModel.class, remap = false)
public abstract class RaidShieldModelMixin {
    @Inject(method = {"renderToBuffer",
            "method_2828"}, at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;render"), remap = false)
    private void raid_den_plus$shieldModel(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo info) {
        PosableEntityModel<?> self = (PosableEntityModel<?>) (Object) this;
        SvRaidShieldSize.measureModel(self.getContext().request(RenderContext.Companion.getENTITY()), self.getPosableModel(), stack);
    }
}
