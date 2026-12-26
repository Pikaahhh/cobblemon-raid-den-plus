package dev.raiddenplus.battleextras.mixin;

import dev.raiddenplus.battleextras.BattleExtrasLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides Battle Extras' floating name and HP bars in our raids. */
@Pseudo
@Mixin(targets = "name.modid.client.BattleEntityOverlayRenderer", remap = false)
public class ExtrasOverheadBarMixin {
    @Inject(method = "renderBattleOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private static void raid_den_plus$notInRaids(CallbackInfo ci) {
        if (BattleExtrasLayout.boss()) ci.cancel();
    }
}
