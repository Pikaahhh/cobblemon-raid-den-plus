package dev.raiddenplus.compat;

import com.tiviacz.travelersbackpack.component.ComponentUtils;
import com.tiviacz.travelersbackpack.components.BackpackContainerContents;
import com.tiviacz.travelersbackpack.init.ModDataComponents;
import com.tiviacz.travelersbackpack.inventory.BackpackWrapper;
import com.tiviacz.travelersbackpack.inventory.handler.ItemStackHandler;
import com.tiviacz.travelersbackpack.item.TravelersBackpackItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

// In its own class since Traveler's Backpack might not be installed
final class TravelersBackpackBalls {
    private static List<ItemStack> getBackpacks(Player player) {
        List<ItemStack> backpacks = new ArrayList<>();
        if (ComponentUtils.isWearingBackpack(player)) backpacks.add(ComponentUtils.getWearingBackpack(player));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof TravelersBackpackItem) backpacks.add(stack);
        }
        return backpacks;
    }

    static boolean hasBackpack(Player player) { return !getBackpacks(player).isEmpty(); }

    static ItemStack findBall(Player player) {
        for (ItemStack backpack : getBackpacks(player)) {
            BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER);
            if (contents == null) continue;
            for (ItemStack stack : contents.getItems()) if (CarriedBalls.isBall(stack)) return stack;
        }
        return null;
    }

    static ItemStack takeBall(Player player) {
        ItemStack wornBackpack = ItemStack.EMPTY;
        if (ComponentUtils.isWearingBackpack(player)) wornBackpack = ComponentUtils.getWearingBackpack(player);
        for (ItemStack backpack : getBackpacks(player)) {
            BackpackWrapper wrapper = backpack == wornBackpack ? ComponentUtils.getBackpackWrapper(player) : null;
            // Traveler's Backpack already has this one loaded so take the ball out of there
            if (wrapper != null) {
                ItemStackHandler storage = wrapper.getStorage();
                for (int i = 0; i < storage.getSlots(); i++) {
                    if (!CarriedBalls.isBall(storage.getStackInSlot(i))) continue;
                    ItemStack ball = storage.extractItem(i, 1, false);
                    if (!ball.isEmpty()) return ball;
                }
            }
            BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER);
            if (contents == null) continue;
            List<ItemStack> items = new ArrayList<>();
            for (ItemStack stack : contents.getItems()) items.add(stack.copy());
            for (ItemStack stack : items) {
                if (!CarriedBalls.isBall(stack)) continue;
                ItemStack ball = stack.split(1);
                backpack.set(ModDataComponents.BACKPACK_CONTAINER, BackpackContainerContents.fromItems(items.size(), items));
                return ball;
            }
        }
        return ItemStack.EMPTY;
    }
}
