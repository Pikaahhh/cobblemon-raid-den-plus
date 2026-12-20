package dev.raiddenplus.compat;

import com.cobblemon.mod.common.item.PokeBallItem;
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

/** Poké Balls in Traveler's Backpack backpacks: the one worn on the back (opened with its key) and any carried in the inventory. Only
 *  loaded when the mod is installed (CarriedBalls). */
final class TravelersBackpackBalls {
    private TravelersBackpackBalls() {
    }

    /** The worn backpack first, then backpacks in the inventory. */
    private static List<ItemStack> backpacks(Player player) {
        List<ItemStack> backpacks = new ArrayList<>();
        if (ComponentUtils.isWearingBackpack(player)) backpacks.add(ComponentUtils.getWearingBackpack(player));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof TravelersBackpackItem) backpacks.add(stack);
        }
        return backpacks;
    }

    static boolean carries(Player player) {
        return !backpacks(player).isEmpty();
    }

    /** A ball in any of their backpacks (read only), or null. Works on either side. */
    static ItemStack find(Player player) {
        for (ItemStack backpack : backpacks(player)) {
            BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER);
            if (contents == null) continue;
            for (ItemStack stack : contents.getItems()) if (stack.getItem() instanceof PokeBallItem) return stack;
        }
        return null;
    }

    /** Takes one ball out of their backpacks. The worn backpack goes through the mod's own live storage, so it saves and syncs it;
     *  a carried one (not open, so the mod holds no live copy) has its contents changed on the item. */
    static ItemStack take(Player player) {
        ItemStack worn = ComponentUtils.isWearingBackpack(player) ? ComponentUtils.getWearingBackpack(player) : ItemStack.EMPTY;
        for (ItemStack backpack : backpacks(player)) {
            if (backpack == worn) {
                BackpackWrapper wrapper = ComponentUtils.getBackpackWrapper(player);
                if (wrapper != null) {
                    ItemStackHandler storage = wrapper.getStorage();
                    for (int i = 0; i < storage.getSlots(); i++) {
                        if (!(storage.getStackInSlot(i).getItem() instanceof PokeBallItem)) continue;
                        ItemStack ball = storage.extractItem(i, 1, false);
                        if (!ball.isEmpty()) return ball;
                    }
                }
            }
            ItemStack ball = takeFromContents(backpack);
            if (!ball.isEmpty()) return ball;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack takeFromContents(ItemStack backpack) {
        BackpackContainerContents contents = backpack.get(ModDataComponents.BACKPACK_CONTAINER);
        if (contents == null) return ItemStack.EMPTY;
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : contents.getItems()) items.add(stack.copy());
        for (ItemStack stack : items) {
            if (!(stack.getItem() instanceof PokeBallItem)) continue;
            ItemStack ball = stack.split(1);
            backpack.set(ModDataComponents.BACKPACK_CONTAINER, BackpackContainerContents.fromItems(items.size(), items));
            return ball;
        }
        return ItemStack.EMPTY;
    }
}
