package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.ArrayList;
import java.util.List;

/** The Poké Balls a player carries for the raid catch. */
public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = FabricLoader.getInstance().isModLoaded("travelersbackpack");

    private CarriedBalls() {
    }

    private record Slot(Container container, int index, SingleSlotStorage<ItemVariant> storage) {
        ItemStack stack() {
            return container.getItem(index);
        }
    }

    private static List<Slot> slots(Player player) {
        List<Slot> slots = new ArrayList<>();
        Inventory inventory = player.getInventory();
        PlayerInventoryStorage inventoryStorage = PlayerInventoryStorage.of(inventory);
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            slots.add(new Slot(inventory, i, inventoryStorage.getSlot(i)));
        }
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories != null) {
            for (AccessoriesContainer container : accessories.getContainers().values()) {
                Container worn = container.getAccessories();
                var wornStorage = InventoryStorage.of(worn, null);
                for (int i = 0; i < worn.getContainerSize(); i++) {
                    slots.add(new Slot(worn, i, wornStorage.getSlot(i)));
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

    private static Storage<ItemVariant> storageIn(Slot slot) {
        ItemStack stack = slot.stack();
        if (stack.isEmpty() || isBall(stack) || shulker(stack)) return null;
        return ItemStorage.ITEM.find(stack, ContainerItemContext.ofSingleSlot(slot.storage()));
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
        return TravelersBackpackBalls.carries(player);
    }

    public static ItemStack find(Player player) {
        List<Slot> slots = slots(player);
        for (Slot slot : slots) {
            if (isBall(slot.stack())) return slot.stack();
        }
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
            Storage<ItemVariant> storage = storageIn(slot);
            if (storage != null) {
                for (StorageView<ItemVariant> view : storage) {
                    if (view.isResourceBlank() || view.getAmount() <= 0 || !(view.getResource().getItem() instanceof PokeBallItem))
                        continue;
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
