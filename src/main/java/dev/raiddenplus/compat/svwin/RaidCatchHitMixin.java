package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Handles the catch after a won raid. */
@Mixin(value = EmptyPokeBallEntity.class, remap = false)
public abstract class RaidCatchHitMixin {
    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true, remap = true)
    private void raid_den_plus$raidCatch(HitResult hit, CallbackInfo info) {
        EmptyPokeBallEntity ball = (EmptyPokeBallEntity) (Object) this;
        if (!ball.level().isClientSide() && SvRaidWin.ballHit(ball, hit)) info.cancel();
    }
}
