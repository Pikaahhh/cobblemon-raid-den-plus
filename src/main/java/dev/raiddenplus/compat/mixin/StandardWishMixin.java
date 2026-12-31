package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.items.item.WishingPieceItem;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WishingPieceItem.class, remap = false)
public abstract class StandardWishMixin {
    @Inject(method = {"useOn", "method_7884"}, at = @At("HEAD"))
    private void raid_den_plus$beforeWish(UseOnContext context, CallbackInfoReturnable<InteractionResult> info) {
        if (context.getLevel().isClientSide()) return;
        StandardDens.onWish(context.getLevel().getBlockEntity(context.getClickedPos()));
        MegaDens.beforeWishPick(context.getLevel().getBlockEntity(context.getClickedPos()));
    }

    @Inject(method = {"useOn", "method_7884"}, at = @At("RETURN"))
    private void raid_den_plus$afterWish(UseOnContext context, CallbackInfoReturnable<InteractionResult> info) {
        if (context.getLevel().isClientSide()) return;
        StandardDens.stopPicking();
        MegaDens.afterBossPick();
    }
}
