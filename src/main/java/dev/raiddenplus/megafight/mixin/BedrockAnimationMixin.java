package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import dev.raiddenplus.megafight.ActsShotClient;
import dev.raiddenplus.megafight.MegaActs;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shows the parts of a model that an attack needs while it plays. */
@Mixin(value = BedrockAnimation.class, remap = false)
public abstract class BedrockAnimationMixin {
    @Shadow
    public abstract String getName();

    @Inject(method = "run(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFF)Z", at = @At("HEAD"), require = 0)
    private void raid_den_plus$shows(PosableModel model, PosableState state, float seconds, float limbSwing, float limbSwingAmount,
            float age, float intensity, CallbackInfoReturnable<Boolean> cir) {
        MegaActs.shows(getName(), model, intensity);
        ActsShotClient.hides(state);
        raid_den_plus$body = MegaActs.roams(getName(), model);
        if (raid_den_plus$body == null) return;
        raid_den_plus$x = raid_den_plus$body.x;
        raid_den_plus$y = raid_den_plus$body.y;
        raid_den_plus$z = raid_den_plus$body.z;
    }

    @Unique
    private @Nullable ModelPart raid_den_plus$body;
    @Unique
    private float raid_den_plus$x, raid_den_plus$y, raid_den_plus$z;

    @Inject(method = "run(Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFF)Z", at = @At("RETURN"), require = 0)
    private void raid_den_plus$stays(PosableModel model, PosableState state, float seconds, float limbSwing, float limbSwingAmount,
            float age, float intensity, CallbackInfoReturnable<Boolean> cir) {
        if (raid_den_plus$body != null) MegaActs.stays(raid_den_plus$body, raid_den_plus$x, raid_den_plus$y, raid_den_plus$z);
        raid_den_plus$body = null;
    }
}
