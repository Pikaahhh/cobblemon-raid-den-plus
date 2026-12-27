package dev.raiddenplus.megafight.mixin;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.PoseType;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.bodyacts.Cannons;
import dev.raiddenplus.bodyacts.Chain;
import dev.raiddenplus.bodyacts.Cudgel;
import dev.raiddenplus.bodyacts.FireWheel;
import dev.raiddenplus.bodyacts.HeartTail;
import dev.raiddenplus.bodyacts.LitSkin;
import dev.raiddenplus.bodyacts.OtherModel;
import dev.raiddenplus.bodyacts.OwnPoint;
import dev.raiddenplus.bodyacts.Shine;
import dev.raiddenplus.megafight.AirPose;
import dev.raiddenplus.megafight.MegaActs;
import dev.raiddenplus.megafight.MegaCries;
import dev.raiddenplus.megafight.MegaFightFade;
import dev.raiddenplus.megafight.MegaStands;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Plays our attack, flinch and faint animations on models without their own. */
@Mixin(value = PosableModel.class, remap = false)
public abstract class PosableModelMixin {
    @Shadow
    public abstract ActiveAnimation getAnimation(PosableState state, String name, MoLangRuntime runtime);

    @Inject(method = "getAnimation", at = @At("RETURN"), cancellable = true)
    private void raid_den_plus$ours(PosableState state, String name, MoLangRuntime runtime, CallbackInfoReturnable<ActiveAnimation> cir) {
        if (OtherModel.madeFor((PosableModel) (Object) this, cir.getReturnValue())) cir.setReturnValue(null);
        String stands = MegaActs.stands(state, name);
        if (stands != null) cir.setReturnValue(getAnimation(state, stands, runtime));
        ActiveAnimation cry = MegaCries.instead((PosableModel) (Object) this, state, name, cir.getReturnValue());
        if (cry != null) cir.setReturnValue(cry);
        if (cir.getReturnValue() != null) {
            cir.setReturnValue(BodyActs.timedToHit((PosableModel) (Object) this, state, name, cir.getReturnValue()));
            return;
        }
        String ours = MegaActs.battle(state, name);
        ActiveAnimation body = ours == null ? BodyActs.missing((PosableModel) (Object) this, state, name)
                : getAnimation(state, ours, runtime);
        if (ours != null && body != null && MegaActs.strikes(ours)) body = BodyActs.timed(body, state, MegaActs.STRIKES);
        if (body != null) cir.setReturnValue(body);
    }

    @Inject(method = "validatePose", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$inTheAir(PosableEntity entity, PosableState state, CallbackInfoReturnable<Pose> cir) {
        MegaStands.ready((PosableModel) (Object) this, state);
        Pose air = AirPose.of((PosableModel) (Object) this, entity, state);
        if (air != null) cir.setReturnValue(air);
    }

    @ModifyExpressionValue(method = "validatePose", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/entity/PosableEntity;getCurrentPoseType()Lcom/cobblemon/mod/common/entity/PoseType;"))
    private PoseType raid_den_plus$noWings(PoseType type, @Local(argsOnly = true) PosableEntity entity) {
        return AirPose.type((PosableModel) (Object) this, entity, type);
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/ModelTextureSupplier;invoke"), require = 0)
    private ResourceLocation raid_den_plus$faded(ResourceLocation own) {
        PosableState state = ((PosableModel) (Object) this).getCurrentState();
        Entity e = own == null || state == null ? null : state.getEntity();
        ResourceLocation faded = e == null ? null : MegaFightFade.texture(e.getId(), own, false);
        return faded == null ? own : faded;
    }

    @Inject(method = "getLayer", at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$thinned(ResourceLocation texture, boolean emissive, boolean translucent, boolean cull,
            CallbackInfoReturnable<RenderType> cir) {
        PosableState state = ((PosableModel) (Object) this).getCurrentState();
        Entity e = state == null ? null : state.getEntity();
        RenderType thinned = e == null ? null : MegaFightFade.drawn(e.getId(), texture, cir.getReturnValue(), emissive);
        if (thinned != null) cir.setReturnValue(thinned);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void raid_den_plus$holds(RenderContext context, PoseStack stack, VertexConsumer buffer, int light, int overlay, int color,
            CallbackInfo ci) {
        Cudgel.draw((PosableModel) (Object) this, stack, light, overlay, color);
        Chain.draw((PosableModel) (Object) this, stack, light, overlay, color);
        FireWheel.draw((PosableModel) (Object) this, context, stack, light, overlay, color);
        LitSkin.draw((PosableModel) (Object) this, context, stack, color);
        Shine.draw((PosableModel) (Object) this, context, stack, color);
        HeartTail.draw((PosableModel) (Object) this, stack, light, overlay, color);
    }

    @Inject(method = "updateLocators", at = @At("HEAD"))
    private void raid_den_plus$sizes(CallbackInfo ci, @Local(argsOnly = true) PosableState state) {
        MegaActs.sizes((PosableModel) (Object) this);
        MegaStands.sizes((PosableModel) (Object) this, state);
    }

    @Inject(method = "updateLocators", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/LocatorAccess;update"), require = 0)
    private void raid_den_plus$chest(CallbackInfo ci, @Local(argsOnly = true) PosableState state, @Local PoseStack stack) {
        OwnPoint.posed((PosableModel) (Object) this, state, stack);
        Cannons.posed((PosableModel) (Object) this, state, stack);
    }

    @Inject(method = "setDefault", at = @At("HEAD"))
    private void raid_den_plus$back(CallbackInfo ci) {
        BodyActs.back((PosableModel) (Object) this);
    }
}
