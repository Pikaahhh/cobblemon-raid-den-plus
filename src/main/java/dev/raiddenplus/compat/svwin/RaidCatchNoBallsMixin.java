package dev.raiddenplus.compat.svwin;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.necro.raid.dens.common.client.ClientHud;
import dev.raiddenplus.compat.CarriedBalls;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Raid Dens only lets you press Catch with the ball in your hand. With ours it can be anywhere in the inventory
@Mixin(value = ClientHud.class, remap = false)
public abstract class RaidCatchNoBallsMixin {
    @WrapOperation(method = "lambda$init$3", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;", remap = true), remap = false)
    private static ItemStack raid_den_plus$anyBall(LocalPlayer player, Operation<ItemStack> original) {
        ItemStack held = original.call(player);
        if (held.getItem() instanceof PokeBallItem || StandardDens.isInStandardDen(player)) return held;
        ItemStack carried = CarriedBalls.find(player);
        if (carried != null) return carried;
        return CarriedBalls.carriesBackpack(player) ? new ItemStack(CobblemonItems.POKE_BALL) : held;
    }

    @WrapOperation(method = "lambda$init$3", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;sendSystemMessage(Lnet/minecraft/network/chat/Component;)V", remap = true), remap = false)
    private static void raid_den_plus$noBalls(LocalPlayer player, Component message, Operation<Void> original) {
        if (StandardDens.isInStandardDen(player)) original.call(player, message);
        else player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
    }
}
