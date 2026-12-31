package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.compat.IntroTextures;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class PokemonRendererMixin {
    private static final String RENDER = "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    private static final String RENDER_INTERMEDIARY = "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLnet/minecraft/class_4587;Lnet/minecraft/class_4597;I)V";

    @Unique private @Nullable ModelPart raid_den_plus$hiddenPart;

    @Unique
    private static void raid_den_plus$turnAround(PoseStack pose, double pivotHeight, Quaternionf rotation) {
        pose.translate(0, -pivotHeight, 0);
        pose.mulPose(rotation);
        pose.translate(0, pivotHeight, 0);
    }

    @Inject(method = {
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/resources/ResourceLocation;",
            "getTextureLocation(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;)Lnet/minecraft/class_2960;"}, at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$hitFlash(PokemonEntity entity, CallbackInfoReturnable<ResourceLocation> info) {
        boolean flashes = MegaFightFlash.isFlashing(entity.getId());
        ResourceLocation faded = MegaFightFade.getHoledTexture(entity.getId(), info.getReturnValue(), flashes);
        if (faded != null) info.setReturnValue(faded);
        else if (flashes) info.setReturnValue(IntroTextures.getWhiteTexture(info.getReturnValue()));
    }

    @Inject(method = {RENDER, RENDER_INTERMEDIARY}, at = @At("HEAD"), require = 0)
    private void raid_den_plus$hideThrownPart(PokemonEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
            int light, CallbackInfo info) {
        ModelPart part = ActsShotClient.getHiddenPart(entity);
        if (part == null || !part.visible) return;
        part.visible = false;
        raid_den_plus$hiddenPart = part;
    }

    @Inject(method = {RENDER, RENDER_INTERMEDIARY}, at = @At("RETURN"), require = 0)
    private void raid_den_plus$showThrownPart(CallbackInfo info) {
        if (raid_den_plus$hiddenPart != null) raid_den_plus$hiddenPart.visible = true;
        raid_den_plus$hiddenPart = null;
    }

    @Inject(method = {"scale(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            "scale(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;Lnet/minecraft/class_4587;F)V"}, at = @At("HEAD"), require = 0)
    private void raid_den_plus$turnBody(PokemonEntity entity, PoseStack pose, float partial, CallbackInfo info) {
        float roll = ActsShotClient.getTurnAngle(entity);
        if (roll != 0) raid_den_plus$turnAround(pose, ActsShotClient.getTurnHeight(entity), Axis.ZP.rotation(roll));
        float sideOffset = ActsMindClient.getDodgeOffset(entity);
        if (sideOffset != 0) pose.translate(sideOffset, 0, 0);
        float pitch = RuinBeamClient.getTilt(entity);
        if (pitch != 0) raid_den_plus$turnAround(pose, RuinBeamClient.getPivotHeight(entity), Axis.XP.rotation(pitch));
    }
}
