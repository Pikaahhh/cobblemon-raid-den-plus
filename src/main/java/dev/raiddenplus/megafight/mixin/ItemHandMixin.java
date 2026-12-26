package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaItemUse;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Uses a healing item in hand on the party during a Mega fight. */
@Mixin(Minecraft.class)
public abstract class ItemHandMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$use(CallbackInfo ci) {
        if (MegaItemUse.hand((Minecraft) (Object) this)) ci.cancel();
    }
}
