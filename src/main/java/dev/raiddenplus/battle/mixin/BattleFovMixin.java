package dev.raiddenplus.battle.mixin;

import dev.raiddenplus.battle.BattleHold;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the view from narrowing while the battle hold has the player's speed at zero. */
@Mixin(AbstractClientPlayer.class)
public class BattleFovMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$ownFov(CallbackInfoReturnable<Float> info) {
        if (BattleHold.locked((AbstractClientPlayer) (Object) this)) info.setReturnValue(1f);
    }
}
