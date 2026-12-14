package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.gimmick.MaxGimmick;
import dev.raiddenplus.arena.DynamaxShrink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Plays Mega Showdown's Dynamax shrink (MaxGimmick.startGradualScalingDown, static: its ScalingData from the Dynamax size to
 *  "orignal_size" over 60 ticks, a bipush 60) as Sword's end in a Max den: everyone near is told as it starts (arena.DynamaxShrink
 *  .starts), and it takes arena.DynamaxShrink.TICKS. Elsewhere it keeps Mega Showdown's 60. */
@Mixin(value = MaxGimmick.class, remap = false)
public abstract class MsdShrinkMixin {
    @Inject(method = "startGradualScalingDown", at = @At("HEAD"), remap = false)
    private static void raid_den_plus$shrinkShown(Pokemon pokemon, CallbackInfo info) {
        DynamaxShrink.starts(pokemon);
    }

    @ModifyConstant(method = "startGradualScalingDown", constant = @Constant(intValue = 60), remap = false)
    private static int raid_den_plus$shrinkTicks(int ticks) {
        return DynamaxShrink.ticks(ticks);
    }
}
