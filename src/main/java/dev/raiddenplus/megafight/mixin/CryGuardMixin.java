package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import dev.raiddenplus.megafight.MegaActs;
import dev.raiddenplus.megafight.MegaFightAnims;
import kotlin.jvm.functions.Function1;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps a cry and an attack from playing at once in a Mega fight. */
@Mixin(value = PosableState.class, remap = false)
public abstract class CryGuardMixin {
    @Inject(method = "addPrimaryAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$primary(PrimaryAnimation next, CallbackInfo ci) {
        if (MegaFightAnims.cryGuard((PosableState) (Object) this, next)) ci.cancel();
    }

    @Inject(method = "addPrimaryAnimation", at = @At("RETURN"))
    private void raid_den_plus$begun(PrimaryAnimation next, CallbackInfo ci) {
        MegaActs.begun((PosableState) (Object) this, next);
    }

    @Inject(method = "addActiveAnimation", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$active(ActiveAnimation next, Function1<? super PosableState, ?> whenComplete, CallbackInfo ci) {
        if (MegaFightAnims.cryGuard((PosableState) (Object) this, next)) ci.cancel();
    }
}
