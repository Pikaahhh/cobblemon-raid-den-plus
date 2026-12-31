package dev.raiddenplus.compat;

import com.tiviacz.travelersbackpack.capability.AttachmentUtils;
import com.tiviacz.travelersbackpack.capability.ITravelersBackpack;
import com.tiviacz.travelersbackpack.components.BackpackContainerContents;
import com.tiviacz.travelersbackpack.init.ModDataComponents;
import com.tiviacz.travelersbackpack.inventory.BackpackWrapper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// In its own class since Traveler's Backpack might not be installed
final class TravelersBackpackBalls {
    static boolean isWearingBackpack(Player player) { return AttachmentUtils.isWearingBackpack(player); }

    private static @Nullable BackpackContainerContents getBackpackContents(Player player) {
        if (isWearingBackpack(player)) {
            return AttachmentUtils.getWearingBackpack(player)
                .get(ModDataComponents.BACKPACK_CONTAINER.get());
        }
        return null;
    }

    static @Nullable ItemStack findBall(Player player) {
        BackpackContainerContents contents = getBackpackContents(player);
        if (contents == null) return null;
        for (ItemStack stack : contents.getItems()) if (CarriedBalls.isBall(stack)) return stack;
        return null;
    }

    static ItemStack takeBall(Player player) {
        if (!isWearingBackpack(player)) return ItemStack.EMPTY;

        BackpackWrapper wrapper = AttachmentUtils.getAttachment(player).map(ITravelersBackpack::getWrapper).orElse(null);
        // Traveler's Backpack already has this one loaded so take the ball out of there
        if (wrapper != null && wrapper != BackpackWrapper.DUMMY) {
            ItemStackHandler storage = wrapper.getStorage();
            for (int i = 0; i < storage.getSlots(); i++) {
                if (!CarriedBalls.isBall(storage.getStackInSlot(i))) continue;
                ItemStack ball = storage.extractItem(i, 1, false);
                if (!ball.isEmpty()) return ball;
            }
        }

        BackpackContainerContents contents = getBackpackContents(player);
        if (contents == null) return ItemStack.EMPTY;
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : contents.getItems()) items.add(stack.copy());
        for (ItemStack stack : items) {
            if (!CarriedBalls.isBall(stack)) continue;
            ItemStack ball = stack.split(1);
            AttachmentUtils.getWearingBackpack(player).set(ModDataComponents.BACKPACK_CONTAINER.get(),
                    BackpackContainerContents.fromItems(items.size(), items));
            AttachmentUtils.synchronise(player);
            return ball;
        }
        return ItemStack.EMPTY;
    }
}
