package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

/** The Poké Balls a player carries for the raid catch. */
public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = ModList.get().isLoaded("travelersbackpack");

    private CarriedBalls() {
    }

    private record Slot(Container container, int index) {
        ItemStack stack() {
            return container.getItem(index);
        }
    }

    private static List<Slot> slots(Player player) {
        List<Slot> slots = new ArrayList<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            slots.add(new Slot(inventory, i));
        }
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories != null) {
            for (AccessoriesContainer container : accessories.getContainers().values()) {
                Container worn = container.getAccessories();
                for (int i = 0; i < worn.getContainerSize(); i++) {
                    slots.add(new Slot(worn, i));
                }
            }
        }
        return slots;
    }

    private static boolean isBall(ItemStack stack) {
        return stack.getItem() instanceof PokeBallItem;
    }

    private static boolean shulker(ItemStack stack) {
        return stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock;
    }

    private static IItemHandler storageIn(Slot slot) {
        ItemStack stack = slot.stack();
        if (stack.isEmpty() || isBall(stack) || shulker(stack)) return null;
        return stack.getCapability(Capabilities.ItemHandler.ITEM);
    }

    public static boolean any(Player player) {
        return find(player) != null;
    }

    public static boolean carriesBackpack(Player player) {
        if (!TRAVELERS_BACKPACK) return false;
        for (Slot slot : slots(player)) {
            if (BuiltInRegistries.ITEM.getKey(slot.stack().getItem()).getNamespace().equals("travelersbackpack")
                    && slot.stack().getItem() instanceof BlockItem)
                return true;
        }
        return TravelersBackpackBalls.wearing(player);
    }

    public static ItemStack find(Player player) {
        List<Slot> slots = slots(player);
        for (Slot slot : slots) {
            if (isBall(slot.stack())) return slot.stack();
        }
        for (Slot slot : slots) {
            IItemHandler storage = storageIn(slot);
            if (storage != null) {
                for (int i = 0; i < storage.getSlots(); i++) {
                    if (isBall(storage.getStackInSlot(i))) return storage.getStackInSlot(i);
                }
                continue;
            }
            ItemStack stack = slot.stack();
            if (stack.isEmpty() || isBall(stack) || stack.getItem() instanceof BlockItem) continue;
            BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null) {
                for (ItemStack inner : bundle.items()) {
                    if (isBall(inner)) return inner;
                }
            }
            for (TypedDataComponent<?> component : stack.getComponents()) {
                if (!(component.value() instanceof ItemContainerContents contents)) continue;
                for (ItemStack inner : contents.nonEmptyItems()) {
                    if (isBall(inner)) return inner;
                }
            }
        }
        return TRAVELERS_BACKPACK ? TravelersBackpackBalls.find(player) : null;
    }

    public static ItemStack take(Player player, boolean copy) {
        ItemStack from = isBall(player.getMainHandItem()) ? player.getMainHandItem() : player.getOffhandItem();
        if (!isBall(from)) {
            from = ItemStack.EMPTY;
            for (ItemStack each : player.getInventory().items) {
                if (!isBall(each) || !from.isEmpty() && each.is(CobblemonItems.MASTER_BALL)) continue;
                from = each;
                if (!each.is(CobblemonItems.MASTER_BALL)) break;
            }
        }
        if (from.isEmpty() && copy) from = find(player);
        if (from == null || from.isEmpty()) return copy ? ItemStack.EMPTY : takeFromStorage(player);
        return copy ? from.copyWithCount(1) : from.split(1);
    }

    private static ItemStack takeFromStorage(Player player) {
        for (Slot slot : slots(player)) {
            IItemHandler storage = storageIn(slot);
            if (storage != null) {
                for (int i = 0; i < storage.getSlots(); i++) {
                    if (!isBall(storage.getStackInSlot(i))) continue;
                    ItemStack ball = storage.extractItem(i, 1, false);
                    if (!ball.isEmpty()) {
                        slot.container().setChanged();
                        return ball;
                    }
                }
                continue;
            }
            ItemStack taken = takeFromContents(slot.stack());
            if (!taken.isEmpty()) {
                slot.container().setChanged();
                return taken;
            }
        }
        return TRAVELERS_BACKPACK ? TravelersBackpackBalls.take(player) : ItemStack.EMPTY;
    }

    @SuppressWarnings("unchecked")
    private static ItemStack takeFromContents(ItemStack stack) {
        if (stack.isEmpty() || isBall(stack) || stack.getItem() instanceof BlockItem) return ItemStack.EMPTY;
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            List<ItemStack> items = new ArrayList<>();
            bundle.itemsCopy().forEach(items::add);
            for (int i = 0; i < items.size(); i++) {
                if (!isBall(items.get(i))) continue;
                ItemStack ball = items.get(i).split(1);
                if (items.get(i).isEmpty()) items.remove(i);
                stack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(items));
                return ball;
            }
        }
        for (TypedDataComponent<?> component : stack.getComponents()) {
            if (!(component.value() instanceof ItemContainerContents contents)) continue;
            List<ItemStack> items = new ArrayList<>();
            contents.stream().forEach(item -> items.add(item.copy()));
            for (ItemStack inner : items) {
                if (!isBall(inner)) continue;
                ItemStack ball = inner.split(1);
                stack.set((DataComponentType<ItemContainerContents>) component.type(), ItemContainerContents.fromItems(items));
                return ball;
            }
        }
        return ItemStack.EMPTY;
    }

    public static int devWearHeld(ServerPlayer player) {
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories == null) return 0;
        for (var entry : accessories.getContainers().entrySet()) {
            if (!entry.getKey().contains("back")) continue;
            entry.getValue().getAccessories().setItem(0, player.getMainHandItem().copy());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return 1;
        }
        return 0;
    }
}
