package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.item.PokeBallItem;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.client.ClientHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Raid Dens' Catch button (and its accept key) checks for a Poké Ball in the main hand. Any Poké Ball in the inventory counts instead
 *  (the server puts it in the hand for the throw), and with none at all the player is told so on the action bar. */
@Mixin(value = ClientHud.class, remap = false)
public abstract class RaidCatchNoBallsMixin {
    @WrapOperation(method = "lambda$init$3", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;", remap = true), remap = false)
    private static ItemStack raid_den_plus$anyBall(LocalPlayer player, Operation<ItemStack> original) {
        ItemStack held = original.call(player);
        if (held.getItem() instanceof PokeBallItem) return held;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof PokeBallItem) return stack;
        }
        return held;
    }

    @WrapOperation(method = "lambda$init$3", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;sendSystemMessage(Lnet/minecraft/network/chat/Component;)V", remap = true), remap = false)
    private static void raid_den_plus$noBalls(LocalPlayer player, Component message, Operation<Void> original) {
        player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
    }
}
