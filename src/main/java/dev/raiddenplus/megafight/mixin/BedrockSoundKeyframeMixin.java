package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockSoundKeyframe;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.megafight.MegaCries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Plays a Mega's cry when its animation asks for a sound that doesn't exist. */
@Mixin(value = BedrockSoundKeyframe.class, remap = false)
public abstract class BedrockSoundKeyframeMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "FIELD", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/bedrock/animation/BedrockSoundKeyframe;sound:Lnet/minecraft/resources/ResourceLocation;", remap = true), require = 0)
    private ResourceLocation raid_den_plus$heard(ResourceLocation sound, @Local(argsOnly = true) Entity entity,
            @Local(argsOnly = true) PosableState state) {
        return MegaCries.heard(sound, entity, state);
    }
}
