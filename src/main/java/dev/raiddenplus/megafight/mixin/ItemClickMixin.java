package dev.raiddenplus.megafight.mixin;

import dev.raiddenplus.megafight.MegaItemUse;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class ItemClickMixin {
    @Shadow @Final protected AbstractContainerMenu menu;
    @Shadow @Nullable protected abstract Slot findSlot(double x, double y);

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$useClickedItem(double x, double y, int button, CallbackInfoReturnable<Boolean> info) {
        if (button > 1 || !menu.getCarried().isEmpty()) return;
        Slot slot = findSlot(x, y);
        if (slot != null && slot.container instanceof Inventory && MegaItemUse.useItem(slot.getItem())) info.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$closeOnItemsKey(int key, int scan, int modifiers, CallbackInfoReturnable<Boolean> info) {
        if (!MegaItemUse.closeOnItemsKey(key, scan)) return;
        ((AbstractContainerScreen<?>) (Object) this).onClose();
        info.setReturnValue(true);
    }
}
