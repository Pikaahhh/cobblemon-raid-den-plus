package dev.raiddenplus.battle.mixin;

import dev.raiddenplus.battle.BattleHold;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player held for a battle (BattleHold.locked) isn't carried by flowing water. */
@Mixin(Player.class)
public class BattlePlayerMixin {
    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noCurrent(CallbackInfoReturnable<Boolean> info) {
        if (BattleHold.locked((Player) (Object) this)) info.setReturnValue(false);
    }
}
