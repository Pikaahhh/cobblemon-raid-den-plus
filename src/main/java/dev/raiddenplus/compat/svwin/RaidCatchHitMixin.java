package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import dev.raiddenplus.compat.SvRaidWin;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles the catch after a won raid (SvRaidWin.ballHit). A ball thrown by a player who is due to catch their copy of the boss
 * only hits that copy, and the hit starts Cobblemon's catch straight away; it passes through walls and other entities. Other
 * balls behave as normal.
 */
@Mixin(value = EmptyPokeBallEntity.class, remap = false)
public abstract class RaidCatchHitMixin {
    // onHit overrides Minecraft's Projectile.onHit, so this selector is remapped
    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true, remap = true)
    private void raid_den_plus$raidCatch(HitResult hit, CallbackInfo info) {
        EmptyPokeBallEntity ball = (EmptyPokeBallEntity) (Object) this;
        if (!ball.level().isClientSide() && SvRaidWin.ballHit(ball, hit)) info.cancel();
    }
}
