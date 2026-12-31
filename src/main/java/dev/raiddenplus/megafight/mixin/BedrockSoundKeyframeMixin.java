package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockSoundKeyframe;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.megafight.MegaActs;
import dev.raiddenplus.megafight.MegaCries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BedrockSoundKeyframe.class, remap = false)
public abstract class BedrockSoundKeyframeMixin {
    // Quick Attack's sound is in its animation and would play over ours
    @Inject(method = "run", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$skipMoveSound(CallbackInfo info) {
        String sound = ((BedrockSoundKeyframe) (Object) this).getSound().getPath();
        if (MegaActs.isFighting() && sound.startsWith("move.")) info.cancel();
    }

    // Some Mega animations ask for a cry that doesn't exist
    @ModifyExpressionValue(method = "run", at = @At(value = "FIELD", target = "Lcom/cobblemon/mod/common/client/render/models/blockbench/bedrock/animation/BedrockSoundKeyframe;sound:Lnet/minecraft/resources/ResourceLocation;", remap = true), require = 0)
    private ResourceLocation raid_den_plus$swapCry(ResourceLocation sound, @Local(argsOnly = true) Entity entity,
            @Local(argsOnly = true) PosableState state) {
        return MegaCries.getCrySound(sound, entity, state);
    }
}
