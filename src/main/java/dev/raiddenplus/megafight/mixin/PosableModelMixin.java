package dev.raiddenplus.megafight.mixin;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.PoseType;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.bodyacts.*;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PosableModel.class, remap = false)
public abstract class PosableModelMixin {
    @Unique
    private PosableModel raid_den_plus$self() { return (PosableModel) (Object) this; }

    @Unique
    private @Nullable Entity raid_den_plus$getEntity() {
        PosableState state = raid_den_plus$self().getCurrentState();
        if (state == null) return null;
        return state.getEntity();
    }

    @Inject(method = "getAnimation", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$swapAnimation(PosableState state, String name, MoLangRuntime runtime,
            CallbackInfoReturnable<ActiveAnimation> info) {
        if (ModelCheck.isForOtherModel(raid_den_plus$self(), info.getReturnValue())) info.setReturnValue(null);
        String standAnimation = MegaActs.getStandIn(state, name);
        if (standAnimation != null) info.setReturnValue(raid_den_plus$self().getAnimation(state, standAnimation, runtime));
        ActiveAnimation cry = MegaCries.getReplacement(raid_den_plus$self(), state, name, info.getReturnValue());
        if (cry != null) info.setReturnValue(cry);
        String ourAnimation = MegaActs.getBattleAnimation(state, name);
        boolean replacesOwn = info.getReturnValue() != null && MegaStands.getMatchingIdle(raid_den_plus$self(), state) != null;
        if (replacesOwn && name.equals("faint")) ourAnimation = MegaFightAnims.getFaint(state);
        if (info.getReturnValue() != null && (!replacesOwn || ourAnimation == null)) {
            info.setReturnValue(BodyActs.delayToHit(raid_den_plus$self(), state, name, info.getReturnValue()));
            return;
        }
        ActiveAnimation bodyAnimation;
        if (ourAnimation == null) bodyAnimation = BodyActs.findAnimation(raid_den_plus$self(), state, name);
        else bodyAnimation = raid_den_plus$self().getAnimation(state, ourAnimation, runtime);
        if (ourAnimation != null && bodyAnimation != null && MegaActs.isStrike(ourAnimation)) {
            bodyAnimation = BodyActs.delayAttack(bodyAnimation, state, MegaActs.STRIKE_START);
        }
        if (bodyAnimation != null) info.setReturnValue(bodyAnimation);
    }

    @WrapOperation(method = "applyAnimations", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/animation/PrimaryAnimation;run(Lcom/cobblemon/mod/common/client/render/models/blockbench/repository/RenderContext;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableModel;Lcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFFF)Z"), require = 0)
    private boolean raid_den_plus$keepSwaying(PrimaryAnimation primary, RenderContext context, PosableModel model, PosableState state,
            float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch, float strength,
            Operation<Boolean> original) {
        return IdleSway.draw(primary, model, state, () -> {
            Pose pose = model.getPoses().get(state.getCurrentPose());
            if (pose != null) pose.apply(context, model, state, limbSwing, limbSwingAmount, age, headYaw, headPitch);
        }, () -> original.call(primary, context, model, state, limbSwing, limbSwingAmount, age, headYaw, headPitch, 1f))
                .orElseGet(() -> original.call(primary, context, model, state, limbSwing, limbSwingAmount, age, headYaw, headPitch,
                        strength));
    }

    @Inject(method = "validatePose", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$inTheAir(PosableEntity entity, PosableState state, CallbackInfoReturnable<Pose> info) {
        MegaStands.update(raid_den_plus$self(), state);
        Pose airPose = AirPose.findPose(raid_den_plus$self(), entity, state);
        if (airPose != null) info.setReturnValue(airPose);
    }

    @ModifyExpressionValue(method = "validatePose", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/PosableEntity;getCurrentPoseType()Lcom/cobblemon/mod/common/entity/PoseType;"))
    private PoseType raid_den_plus$noWings(PoseType type, @Local(argsOnly = true) PosableEntity entity) {
        return AirPose.adjustPoseType(raid_den_plus$self(), entity, type);
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/ModelTextureSupplier;invoke"), require = 0)
    private ResourceLocation raid_den_plus$useFadedTexture(ResourceLocation texture) {
        Entity entity = null;
        if (texture != null) entity = raid_den_plus$getEntity();
        ResourceLocation faded = null;
        if (entity != null) faded = MegaFightFade.getHoledTexture(entity.getId(), texture, false);
        if (faded == null) return texture;
        return faded;
    }

    @Inject(method = "getLayer", at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$fadeLayer(ResourceLocation texture, boolean emissive, boolean translucent, boolean cull,
            CallbackInfoReturnable<RenderType> info) {
        Entity entity = raid_den_plus$getEntity();
        RenderType thinned = null;
        if (entity != null) thinned = MegaFightFade.getRenderType(entity.getId(), texture, info.getReturnValue(), emissive);
        if (thinned != null) info.setReturnValue(thinned);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void raid_den_plus$drawHeldParts(RenderContext context, PoseStack stack, VertexConsumer buffer, int light, int overlay,
            int color, CallbackInfo info) {
        IvyCudgel.draw(raid_den_plus$self(), stack, light, overlay, color);
        Chain.draw(raid_den_plus$self(), stack, light, overlay, color);
        FireWheel.draw(raid_den_plus$self(), context, stack, light, overlay, color);
        GlowingParts.draw(raid_den_plus$self(), context, stack, color);
        BodyShine.draw(raid_den_plus$self(), context, stack, color);
        HeartTail.draw(raid_den_plus$self(), stack, light, overlay, color);
    }

    @Inject(method = "updateLocators", at = @At("HEAD"))
    private void raid_den_plus$resetSizes(CallbackInfo info, @Local(argsOnly = true) PosableState state) {
        MegaActs.resetHandSizes(raid_den_plus$self());
        MegaStands.scaleHead(raid_den_plus$self(), state);
    }

    @Inject(method = "updateLocators", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/LocatorAccess;update"), require = 0)
    private void raid_den_plus$updateLocators(CallbackInfo info, @Local(argsOnly = true) PosableState state, @Local PoseStack stack) {
        MoveLocator.updateLocators(raid_den_plus$self(), state, stack);
        Cannons.markCannons(raid_den_plus$self(), state, stack);
    }

    @Inject(method = "setDefault", at = @At("HEAD"))
    private void raid_den_plus$resetRoot(CallbackInfo info) { BodyActs.resetRoot(raid_den_plus$self()); }
}
