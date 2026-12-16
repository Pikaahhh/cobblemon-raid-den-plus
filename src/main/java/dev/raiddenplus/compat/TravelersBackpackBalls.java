package dev.raiddenplus.compat;

import com.cobblemon.mod.common.item.PokeBallItem;
import com.tiviacz.travelersbackpack.capability.AttachmentUtils;
import com.tiviacz.travelersbackpack.capability.ITravelersBackpack;
import com.tiviacz.travelersbackpack.components.BackpackContainerContents;
import com.tiviacz.travelersbackpack.init.ModDataComponents;
import com.tiviacz.travelersbackpack.inventory.BackpackWrapper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/** Poké Balls in the Traveler's Backpack worn on the back (opened with its key). Backpacks carried in the inventory offer an item
 *  storage, which CarriedBalls reads. Only loaded when the mod is installed (CarriedBalls). */
final class TravelersBackpackBalls {
    private TravelersBackpackBalls() {
    }

    private static ItemStack worn(Player player) {
        return AttachmentUtils.isWearingBackpack(player) ? AttachmentUtils.getWearingBackpack(player) : ItemStack.EMPTY;
    }

    /** Whether a Traveler's Backpack is worn on the back. */
    static boolean wearing(Player player) {
        return AttachmentUtils.isWearingBackpack(player);
    }

    /** A ball in the worn backpack (read only), or null. Works on either side. */
    static ItemStack find(Player player) {
        ItemStack backpack = worn(player);
        if (backpack.isEmpty()) return null;
        BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER.get());
        if (contents == null) return null;
        for (ItemStack stack : contents.getItems()) if (stack.getItem() instanceof PokeBallItem) return stack;
        return null;
    }

    /** Takes one ball out of the worn backpack, through the mod's own live storage so it saves and syncs it; the item's contents are
     *  changed directly when the mod holds no live copy. */
    static ItemStack take(Player player) {
        ItemStack backpack = worn(player);
        if (backpack.isEmpty()) return ItemStack.EMPTY;
        BackpackWrapper wrapper = AttachmentUtils.getAttachment(player).map(ITravelersBackpack::getWrapper).orElse(null);
        if (wrapper != null && wrapper != BackpackWrapper.DUMMY) {
            ItemStackHandler storage = wrapper.getStorage();
            for (int i = 0; i < storage.getSlots(); i++) {
                if (!(storage.getStackInSlot(i).getItem() instanceof PokeBallItem)) continue;
                ItemStack ball = storage.extractItem(i, 1, false);
                if (!ball.isEmpty()) return ball;
            }
        }
        BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER.get());
        if (contents == null) return ItemStack.EMPTY;
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : contents.getItems()) items.add(stack.copy());
        for (ItemStack stack : items) {
            if (!(stack.getItem() instanceof PokeBallItem)) continue;
            ItemStack ball = stack.split(1);
            backpack.set(ModDataComponents.BACKPACK_CONTAINER.get(), BackpackContainerContents.fromItems(items.size(), items));
            AttachmentUtils.synchronise(player);
            return ball;
        }
        return ItemStack.EMPTY;
    }
}
