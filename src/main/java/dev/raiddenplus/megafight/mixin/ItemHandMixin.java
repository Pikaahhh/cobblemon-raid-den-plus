package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaItemUse;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ItemHandMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$useHeldItem(CallbackInfo info) {
        if (MegaItemUse.useHeldItem((Minecraft) (Object) this)) info.cancel();
    }
}
