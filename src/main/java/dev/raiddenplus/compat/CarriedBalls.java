package dev.raiddenplus.compat;

import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.ArrayList;
import java.util.List;

/**
 * The Poké Balls a player carries for the raid catch: in their inventory and worn accessories, and inside any storage item they can
 * open without placing it (bundles, belts, backpacks opened with a key). Shulker boxes don't count, since they have to be placed to
 * open, and neither does the ender chest. Items that only keep a placed block's contents (a chest picked up with its items) don't count
 * either. Traveler's Backpack keeps its own storage, so it has its own lookup (TravelersBackpackBalls).
 */
public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = FabricLoader.getInstance().isModLoaded("travelersbackpack");
    private static final boolean POKEBELT = FabricLoader.getInstance().isModLoaded("pokebelt");
    private static final ResourceLocation POKEBELT_ITEM = ResourceLocation.fromNamespaceAndPath("pokebelt", "pokebelt");

    private CarriedBalls() {
    }

    /** One slot the player can reach: the live container and index, and the same slot as a transfer storage. */
    private record Slot(Container container, int index, SingleSlotStorage<ItemVariant> storage) {
        ItemStack stack() {
            return container.getItem(index);
        }
    }

    private static List<Slot> slots(Player player) {
        List<Slot> slots = new ArrayList<>();
        Inventory inventory = player.getInventory();
        PlayerInventoryStorage inventoryStorage = PlayerInventoryStorage.of(inventory);
        for (int i = 0; i < inventory.getContainerSize(); i++) slots.add(new Slot(inventory, i, inventoryStorage.getSlot(i)));
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories != null) {
            for (AccessoriesContainer container : accessories.getContainers().values()) {
                Container worn = container.getAccessories();
                var wornStorage = InventoryStorage.of(worn, null);
                for (int i = 0; i < worn.getContainerSize(); i++) slots.add(new Slot(worn, i, wornStorage.getSlot(i)));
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

    /** The storage inside the item in this slot, or null for an empty slot, a ball, or a shulker box. Mods offer this storage for
     *  items whose contents can be used from the inventory, including placeable backpacks. */
    private static Storage<ItemVariant> storageIn(Slot slot) {
        ItemStack stack = slot.stack();
        if (stack.isEmpty() || isBall(stack) || shulker(stack)) return null;
        return ItemStorage.ITEM.find(stack, ContainerItemContext.ofSingleSlot(slot.storage()));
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
        return TravelersBackpackBalls.carries(player);
    }

    /** A Poké Ball the player carries anywhere that counts (read only), or null when they have none. */
    public static ItemStack find(Player player) {
        List<Slot> slots = slots(player);
        for (Slot slot : slots) if (isBall(slot.stack())) return slot.stack();
        for (Slot slot : slots) {
            Storage<ItemVariant> storage = storageIn(slot);
            if (storage != null) {
                for (StorageView<ItemVariant> view : storage) {
                    if (!view.isResourceBlank() && view.getAmount() > 0 && view.getResource().getItem() instanceof PokeBallItem)
                        return view.getResource().toStack();
                }
                continue;
            }
            ItemStack stack = slot.stack();
            if (stack.isEmpty() || isBall(stack) || stack.getItem() instanceof BlockItem) continue;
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
            Storage<ItemVariant> storage = storageIn(slot);
            if (storage != null) {
                for (StorageView<ItemVariant> view : storage) {
                    if (view.isResourceBlank() || view.getAmount() <= 0 || !(view.getResource().getItem() instanceof PokeBallItem)) continue;
                    ItemVariant ball = view.getResource();
                    try (Transaction transaction = Transaction.openOuter()) {
                        if (view.extract(ball, 1, transaction) == 1) {
                            transaction.commit();
                            return ball.toStack();
                        }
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

    /** For items that keep their items in an item-container component without offering a transfer storage. */
    @SuppressWarnings("unchecked")
    private static ItemStack takeFromContents(ItemStack stack) {
        if (stack.isEmpty() || isBall(stack) || stack.getItem() instanceof BlockItem) return ItemStack.EMPTY;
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
}
