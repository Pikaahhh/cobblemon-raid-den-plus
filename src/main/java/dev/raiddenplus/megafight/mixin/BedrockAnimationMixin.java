package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import dev.raiddenplus.megafight.ActsShotClient;
import dev.raiddenplus.megafight.MegaActs;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BedrockAnimation.class, remap = false)
public abstract class BedrockAnimationMixin {
    @Shadow public abstract String getName();
    @Unique private @Nullable ModelPart raid_den_plus$body;
    @Unique private float raid_den_plus$x, raid_den_plus$y, raid_den_plus$z;

    @Inject(method = "run(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFF)Z", at = @At("HEAD"), require = 0)
    private void raid_den_plus$beforeRun(PosableModel model, PosableState state, float seconds, float limbSwing, float limbSwingAmount,
            float age, float intensity, CallbackInfoReturnable<Boolean> info) {
        MegaActs.showOpenWings(getName(), model, intensity);
        ActsShotClient.hideThrownPart(state);
        raid_den_plus$body = MegaActs.findRoamingBody(getName(), model);
        if (raid_den_plus$body == null) return;
        raid_den_plus$x = raid_den_plus$body.x;
        raid_den_plus$y = raid_den_plus$body.y;
        raid_den_plus$z = raid_den_plus$body.z;
    }

    @Inject(method = "run(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFF)Z", at = @At("RETURN"), require = 0)
    private void raid_den_plus$limitRoaming(CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$body != null) MegaActs.limitRoaming(raid_den_plus$body, raid_den_plus$x, raid_den_plus$y, raid_den_plus$z);
        raid_den_plus$body = null;
    }
}
