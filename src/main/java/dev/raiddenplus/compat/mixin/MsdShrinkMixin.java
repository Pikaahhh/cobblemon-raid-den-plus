package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.gimmick.MaxGimmick;
import dev.raiddenplus.arena.DynamaxShrink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MaxGimmick.class, remap = false)
public abstract class MsdShrinkMixin {
    @Inject(method = "startGradualScalingDown", at = @At("HEAD"), remap = false)
    private static void raid_den_plus$shrinkShown(Pokemon pokemon, CallbackInfo info) {
        DynamaxShrink.onShrinkStart(pokemon);
    }

    @ModifyConstant(method = "startGradualScalingDown", constant = @Constant(intValue = 60), remap = false)
    private static int raid_den_plus$shrinkTicks(int ticks) { return DynamaxShrink.getShrinkTicks(ticks); }
}
