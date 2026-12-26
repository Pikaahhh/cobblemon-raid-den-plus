package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.megafight.ActsShotClient;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides Mega Greninja's shuriken once it's thrown. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class PokemonPartMixin {
    @Unique
    private @Nullable ModelPart raid_den_plus$gone;

    @Inject(method = {
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLnet/minecraft/class_4587;Lnet/minecraft/class_4597;I)V"}, at = @At("HEAD"), require = 0)
    private void raid_den_plus$without(PokemonEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
            CallbackInfo ci) {
        ModelPart part = ActsShotClient.gone(entity);
        if (part == null || !part.visible) return;
        part.visible = false;
        raid_den_plus$gone = part;
    }

    @Inject(method = {
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLnet/minecraft/class_4587;Lnet/minecraft/class_4597;I)V"}, at = @At("RETURN"), require = 0)
    private void raid_den_plus$with(PokemonEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
            CallbackInfo ci) {
        if (raid_den_plus$gone != null) raid_den_plus$gone.visible = true;
        raid_den_plus$gone = null;
    }
}
