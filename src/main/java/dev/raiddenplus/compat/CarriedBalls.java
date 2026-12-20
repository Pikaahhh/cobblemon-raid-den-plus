package dev.raiddenplus.compat;

import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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

/**
 * Finds the Poké Balls a player can use for the raid catch: in their inventory, their worn accessories and any storage item they can
 * open without placing it, such as a bundle, belt or backpack. Shulker boxes, the ender chest and items that only keep a placed
 * block's contents don't count. A backpack in Traveler's Backpack's own back slot is read by TravelersBackpackBalls.
 */
public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = ModList.get().isLoaded("travelersbackpack");
    private static final boolean POKEBELT = ModList.get().isLoaded("pokebelt");
    private static final ResourceLocation POKEBELT_ITEM = ResourceLocation.fromNamespaceAndPath("pokebelt", "pokebelt");

    private CarriedBalls() {
    }

    /** A slot the player can reach, in its live container. */
    private record Slot(Container container, int index) {
        ItemStack stack() {
            return container.getItem(index);
        }
    }

    private static List<Slot> slots(Player player) {
        List<Slot> slots = new ArrayList<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) slots.add(new Slot(inventory, i));
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories != null) {
            for (AccessoriesContainer container : accessories.getContainers().values()) {
                Container worn = container.getAccessories();
                for (int i = 0; i < worn.getContainerSize(); i++) slots.add(new Slot(worn, i));
            }
        }
        return slots;
    }

    private static boolean isBall(ItemStack stack) {
        return stack.getItem() instanceof PokeBallItem;
    }

    /** Shulker boxes, which have to be placed to open. */
    private static boolean shulker(ItemStack stack) {
        return stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock;
    }

    /** The storage inside this slot's item, or null if it has none or is a shulker box. Mods provide it for items whose contents can be
     *  used from the inventory, including placeable backpacks. */
    private static IItemHandler storageIn(Slot slot) {
        ItemStack stack = slot.stack();
        if (stack.isEmpty() || isBall(stack) || shulker(stack)) return null;
        return stack.getCapability(Capabilities.ItemHandler.ITEM);
    }

    /**
     * Whether they wear a Pokébelt with a ball in it. Pokébelt throws straight from the worn belt, so the catch leaves their hand as it
     * is and they throw from the belt.
     */
    public static boolean beltReady(Player player) {
        if (!POKEBELT) return false;
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories == null) return false;
        for (AccessoriesContainer container : accessories.getContainers().values()) {
            Container worn = container.getAccessories();
            for (int i = 0; i < worn.getContainerSize(); i++) {
                ItemStack stack = worn.getItem(i);
                if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(POKEBELT_ITEM)) continue;
                ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
                if (contents != null) for (ItemStack inner : contents.nonEmptyItems()) if (isBall(inner)) return true;
            }
        }
        return false;
    }

    /** Whether the player carries a Poké Ball anywhere that counts. Works on either side. */
    public static boolean any(Player player) {
        return find(player) != null;
    }

    /**
     * Whether the player carries or wears a Traveler's Backpack. The client's copy of its contents can be out of date, so
     * the client always allows the Catch with one and the server decides.
     */
    public static boolean carriesBackpack(Player player) {
        if (!TRAVELERS_BACKPACK) return false;
        for (Slot slot : slots(player)) if (BuiltInRegistries.ITEM.getKey(slot.stack().getItem()).getNamespace().equals("travelersbackpack")
                && slot.stack().getItem() instanceof BlockItem) return true;
        return TravelersBackpackBalls.wearing(player);
    }

    /** A Poké Ball the player carries anywhere that counts (read only), or null when they have none. */
    public static ItemStack find(Player player) {
        List<Slot> slots = slots(player);
        for (Slot slot : slots) if (isBall(slot.stack())) return slot.stack();
        for (Slot slot : slots) {
            IItemHandler storage = storageIn(slot);
            if (storage != null) {
                for (int i = 0; i < storage.getSlots(); i++) if (isBall(storage.getStackInSlot(i))) return storage.getStackInSlot(i);
                continue;
            }
            ItemStack stack = slot.stack();
            if (stack.isEmpty() || isBall(stack) || stack.getItem() instanceof BlockItem) continue;
            BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null) for (ItemStack inner : bundle.items()) if (isBall(inner)) return inner;
            for (TypedDataComponent<?> component : stack.getComponents()) {
                if (!(component.value() instanceof ItemContainerContents contents)) continue;
                for (ItemStack inner : contents.nonEmptyItems()) if (isBall(inner)) return inner;
            }
        }
        return TRAVELERS_BACKPACK ? TravelersBackpackBalls.find(player) : null;
    }

    /**
     * Takes one Poké Ball out of a storage item the player carries (not one lying loose in the inventory, which the caller handles).
     * Returns the ball, or an empty stack when there is none.
     */
    public static ItemStack takeFromStorage(Player player) {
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

    /** Takes a ball from an item that keeps its contents in a bundle or container component and has no item storage. */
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

    /** Dev command: moves the held item to the Accessories "back" slot, where Traveler's Backpack can keep a worn backpack. */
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
