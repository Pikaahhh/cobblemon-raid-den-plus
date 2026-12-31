package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.raids.scripts.RaidScriptDecoder;
import com.necro.raid.dens.common.showdown.events.AbstractEvent;
import dev.raiddenplus.compat.RaidScripts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Lets a boss script say swordsdance instead of USE_MOVE_swordsdance_1
@Mixin(value = RaidScriptDecoder.class, remap = false)
public abstract class RaidScriptDecoderMixin {
    @Inject(method = "decode", at = @At("HEAD"), cancellable = true)
    private static void raid_den_plus$plainMove(String action, CallbackInfoReturnable<AbstractEvent> info) {
        AbstractEvent move = RaidScripts.toMoveEvent(action);
        if (move != null) info.setReturnValue(move);
    }
}
