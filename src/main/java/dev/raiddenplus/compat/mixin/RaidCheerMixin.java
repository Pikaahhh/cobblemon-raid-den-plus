package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.items.item.CheerItem;
import dev.raiddenplus.compat.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CheerItem.class, remap = false)
public abstract class RaidCheerMixin {
    @Inject(method = "cheer", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noMaxCheer(ServerPlayer player, ItemStack stack,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> info) {
        if (MaxRaids.isInMaxRaid(player)) info.setReturnValue(InteractionResultHolder.fail(stack));
    }

    @Inject(method = "cheer", at = @At("RETURN"))
    private void raid_den_plus$onCheer(ServerPlayer player, ItemStack stack,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> info) {
        InteractionResultHolder<ItemStack> result = info.getReturnValue();
        if (result != null && result.getResult().consumesAction() && !StandardDens.isInStandardDen(player)) {
            String item = BuiltInRegistries.ITEM.getKey((Item) (Object) this).getPath();
            int cheer = SvRaidCheer.HEAL;
            if (item.endsWith("attack")) cheer = SvRaidCheer.ATTACK;
            else if (item.endsWith("defense")) cheer = SvRaidCheer.DEFENCE;
            SvRaidCheerAnim.showCheer(player, cheer);
        }
    }
}
