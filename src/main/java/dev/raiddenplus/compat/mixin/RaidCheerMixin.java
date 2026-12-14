package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.items.item.CheerItem;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidCheer;
import dev.raiddenplus.compat.SvRaidCheerAnim;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks Raid Dens' CheerItem.cheer, which both its overlay buttons (through UseCheerPacket) and the cheer items go through. A
 * successful cheer plays the Scarlet and Violet cheer animation on the player (SvRaidCheerAnim). Cheers from our own raid menu
 * call CheerItem.handleInteraction instead and don't pass through here. Cheers are refused in Max raids.
 */
@Mixin(value = CheerItem.class, remap = false)
public abstract class RaidCheerMixin {
    @Inject(method = "cheer", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noMaxCheer(ServerPlayer player, ItemStack stack, CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (MaxRaids.noCheer(player, "a Raid Dens cheer")) cir.setReturnValue(InteractionResultHolder.fail(stack));
    }

    @Inject(method = "cheer", at = @At("RETURN"))
    private void raid_den_plus$svCheer(ServerPlayer player, ItemStack stack, CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        InteractionResultHolder<ItemStack> result = cir.getReturnValue();
        if (result != null && result.getResult().consumesAction()) {
            // the item itself rather than the stack's, which Raid Dens may have used up by now
            String item = BuiltInRegistries.ITEM.getKey((Item) (Object) this).getPath();
            SvRaidCheerAnim.play(player, "Raid Dens cheer", item.endsWith("attack") ? SvRaidCheer.ATTACK : item.endsWith("defense") ? SvRaidCheer.DEFENCE : SvRaidCheer.HEAL);
        }
    }
}
