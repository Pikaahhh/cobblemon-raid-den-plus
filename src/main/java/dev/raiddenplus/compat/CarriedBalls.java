package dev.raiddenplus.compat;

import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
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
 * The Poké Balls a player carries for the raid catch: in their inventory and worn accessories, and inside any storage item they can
 * open without placing it (bundles, belts, backpacks opened with a key). Shulker boxes don't count, since they have to be placed to
 * open, and neither does the ender chest. Items that only keep a placed block's contents (a chest picked up with its items) don't count
 * either. A backpack worn in Traveler's Backpack's own back slot has its own lookup (TravelersBackpackBalls).
 */
public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = ModList.get().isLoaded("travelersbackpack");
    private static final boolean POKEBELT = ModList.get().isLoaded("pokebelt");
    private static final ResourceLocation POKEBELT_ITEM = ResourceLocation.fromNamespaceAndPath("pokebelt", "pokebelt");

    private CarriedBalls() {
    }

    /** One slot the player can reach: the live container and its index. */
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

    /** The item storage inside the item in this slot, or null for an empty slot, a ball, or a shulker box. Mods offer this storage for
     *  items whose contents can be used from the inventory, including placeable backpacks. */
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
     * Whether the player carries or wears a Traveler's Backpack. The client's copy of a backpack's contents can be out of date (a ball
     * right-clicked onto it in the creative inventory shows up only once the backpack is opened), so the client lets the Catch through
     * for these and the server, which always has the real contents, decides.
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

    /** For items that keep their items in a bundle or an item-container component without offering an item storage. */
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

    /** Dev command (/crd dev wearheld): puts the held item in the Accessories "back" slot, the way a player wears a Traveler's Backpack
     *  when its back slot integration is on. */
    public static int devWearHeld(net.minecraft.server.level.ServerPlayer player) {
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories == null) return 0;
        for (var entry : accessories.getContainers().entrySet()) {
            if (!entry.getKey().contains("back")) continue;
            entry.getValue().getAccessories().setItem(0, player.getMainHandItem().copy());
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return 1;
        }
        return 0;
    }
}
