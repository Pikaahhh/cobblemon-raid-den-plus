package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.*;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.ArrayList;
import java.util.List;

public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = FabricLoader.getInstance().isModLoaded("travelersbackpack");

    private record Slot(Container container, int index, SingleSlotStorage<ItemVariant> storage) {
        ItemStack stack() { return container.getItem(index); }
    }

    private static List<Slot> getSlots(Player player) {
        List<Slot> slots = new ArrayList<>();
        add(slots, player.getInventory(), PlayerInventoryStorage.of(player.getInventory()));
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories == null) return slots;
        for (AccessoriesContainer container : accessories.getContainers().values()) {
            add(slots, container.getAccessories(), InventoryStorage.of(container.getAccessories(), null));
        }
        return slots;
    }

    private static void add(List<Slot> slots, Container container, InventoryStorage storage) {
        for (int i = 0; i < container.getContainerSize(); i++) slots.add(new Slot(container, i, storage.getSlot(i)));
    }

    static boolean isBall(ItemStack stack) { return stack.getItem() instanceof PokeBallItem; }

    private static boolean isBall(StorageView<ItemVariant> view) {
        return !view.isResourceBlank() && view.getAmount() > 0 && view.getResource().getItem() instanceof PokeBallItem;
    }

    private static Storage<ItemVariant> getStorage(Slot slot) {
        ItemStack stack = slot.stack();
        boolean shulker = stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock;
        if (stack.isEmpty() || isBall(stack) || shulker) return null;
        return ItemStorage.ITEM.find(stack, ContainerItemContext.ofSingleSlot(slot.storage()));
    }

    public static boolean any(Player player) { return find(player) != null; }

    public static boolean carriesBackpack(Player player) {
        return TRAVELERS_BACKPACK && (getSlots(player).stream().map(slot -> slot.stack().getItem())
                .anyMatch(item -> item instanceof BlockItem && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("travelersbackpack"))
                || TravelersBackpackBalls.hasBackpack(player));
    }

    public static ItemStack find(Player player) {
        List<Slot> slots = getSlots(player);
        for (Slot slot : slots) if (isBall(slot.stack())) return slot.stack();
        for (Slot slot : slots) {
            Storage<ItemVariant> storage = getStorage(slot);
            if (storage != null) {
                for (StorageView<ItemVariant> view : storage) if (isBall(view)) return view.getResource().toStack();
                continue;
            }
            for (TypedDataComponent<ItemContainerContents> component : getContents(slot.stack())) {
                for (ItemStack inner : component.value().nonEmptyItems()) if (isBall(inner)) return inner;
            }
        }
        if (TRAVELERS_BACKPACK) return TravelersBackpackBalls.findBall(player);
        return null;
    }

    static ItemStack take(Player player, boolean copy) {
        ItemStack from = isBall(player.getMainHandItem()) ? player.getMainHandItem() : player.getOffhandItem();
        if (!isBall(from)) {
            List<ItemStack> balls = player.getInventory().items.stream().filter(CarriedBalls::isBall).toList();
            ItemStack fallback = null;
            if (!balls.isEmpty()) fallback = balls.getFirst();
            else if (copy) fallback = find(player);
            from = balls.stream().filter(ball -> !ball.is(CobblemonItems.MASTER_BALL)).findFirst()
                    .orElse(fallback);
        }

        if (copy) {
            if (from == null) return ItemStack.EMPTY;
            return from.copyWithCount(1);
        }
        if (from == null) return takeFromStorage(player);
        return from.split(1);
    }

    private static ItemStack takeFromStorage(Player player) {
        for (Slot slot : getSlots(player)) {
            Storage<ItemVariant> storage = getStorage(slot);
            if (storage != null) {
                for (StorageView<ItemVariant> view : storage) {
                    if (!isBall(view)) continue;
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
            for (TypedDataComponent<ItemContainerContents> component : getContents(slot.stack())) {
                List<ItemStack> items = component.value().stream().map(ItemStack::copy).toList();
                for (ItemStack inner : items) {
                    if (!isBall(inner)) continue;
                    ItemStack ball = inner.split(1);
                    slot.stack().set(component.type(), ItemContainerContents.fromItems(items));
                    slot.container().setChanged();
                    return ball;
                }
            }
        }
        if (TRAVELERS_BACKPACK) return TravelersBackpackBalls.takeBall(player);
        return ItemStack.EMPTY;
    }

    // Some bags keep their items in a component of their own
    @SuppressWarnings("unchecked")
    private static List<TypedDataComponent<ItemContainerContents>> getContents(ItemStack stack) {
        List<TypedDataComponent<ItemContainerContents>> all = new ArrayList<>();
        if (isBall(stack) || stack.getItem() instanceof BlockItem) return all;
        for (TypedDataComponent<?> component : stack.getComponents()) {
            if (component.value() instanceof ItemContainerContents) all.add((TypedDataComponent<ItemContainerContents>) component);
        }
        return all;
    }
}
