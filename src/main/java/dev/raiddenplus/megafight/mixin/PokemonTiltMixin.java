package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.megafight.ActsMindClient;
import dev.raiddenplus.megafight.ActsShotClient;
import dev.raiddenplus.megafight.RuinBeamClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tilts and moves a boss's model during its acts. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class PokemonTiltMixin {
    @Inject(method = {"scale(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            "scale(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;Lnet/minecraft/class_4587;F)V"}, at = @At("HEAD"), require = 0)
    private void raid_den_plus$tilt(PokemonEntity entity, PoseStack pose, float partial, CallbackInfo ci) {
        float over = ActsShotClient.turned(entity);
        if (over != 0) {
            double mid = ActsShotClient.turnsAt(entity);
            pose.translate(0, -mid, 0);
            pose.mulPose(Axis.ZP.rotation(over));
            pose.translate(0, mid, 0);
        }
        float aside = ActsMindClient.aside(entity);
        if (aside != 0) pose.translate(aside, 0, 0);
        float down = RuinBeamClient.tilt(entity);
        if (down == 0) return;
        double high = RuinBeamClient.turnsAt(entity);
        pose.translate(0, -high, 0);
        pose.mulPose(Axis.XP.rotation(down));
        pose.translate(0, high, 0);
    }
}
