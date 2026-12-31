package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import dev.raiddenplus.megafight.MegaActs;
import dev.raiddenplus.megafight.MegaFightAnims;
import kotlin.jvm.functions.Function1;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PosableState.class, remap = false)
public abstract class CryGuardMixin {
    @Unique
    private PosableState raid_den_plus$self() { return (PosableState) (Object) this; }

    @Inject(method = "addPrimaryAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$blockPrimary(PrimaryAnimation next, CallbackInfo info) {
        if (MegaFightAnims.shouldBlock(raid_den_plus$self(), next)) info.cancel();
    }

    @Inject(method = "addPrimaryAnimation", at = @At("RETURN"))
    private void raid_den_plus$onAnimationStart(PrimaryAnimation next, CallbackInfo info) {
        MegaActs.onAnimationStart(raid_den_plus$self(), next);
    }

    @Inject(method = "addActiveAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$blockActive(ActiveAnimation next, Function1<? super PosableState, ?> whenComplete, CallbackInfo info) {
        if (MegaFightAnims.shouldBlock(raid_den_plus$self(), next)) info.cancel();
    }
}
