package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.item.PokeBallItem;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class CarriedBalls {
    private static final boolean TRAVELERS_BACKPACK = ModList.get().isLoaded("travelersbackpack");

    private record Slot(Container container, int index) {
        ItemStack stack() { return container.getItem(index); }
    }

    private static List<Slot> getSlots(Player player) {
        List<Slot> slots = new ArrayList<>();
        add(slots, player.getInventory());
        AccessoriesCapability accessories = AccessoriesCapability.get(player);
        if (accessories == null) return slots;
        for (AccessoriesContainer container : accessories.getContainers().values()) add(slots, container.getAccessories());
        return slots;
    }

    private static void add(List<Slot> slots, Container container) {
        for (int i = 0; i < container.getContainerSize(); i++) slots.add(new Slot(container, i));
    }

    static boolean isBall(ItemStack stack) { return stack.getItem() instanceof PokeBallItem; }

    private static @Nullable IItemHandler getStorage(Slot slot) {
        ItemStack stack = slot.stack();
        boolean shulker = stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock;
        if (stack.isEmpty() || isBall(stack) || shulker) return null;
        return stack.getCapability(Capabilities.ItemHandler.ITEM);
    }

    public static boolean any(Player player) { return find(player) != null; }

    public static boolean carriesBackpack(Player player) {
        return TRAVELERS_BACKPACK && (getSlots(player).stream().map(slot -> slot.stack().getItem())
                .anyMatch(item -> item instanceof BlockItem && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("travelersbackpack"))
                || TravelersBackpackBalls.isWearingBackpack(player));
    }

    public static ItemStack find(Player player) {
        List<Slot> slots = getSlots(player);
        for (Slot slot : slots) if (isBall(slot.stack())) return slot.stack();
        for (Slot slot : slots) {
            IItemHandler storage = getStorage(slot);
            if (storage != null) {
                for (int i = 0; i < storage.getSlots(); i++) if (isBall(storage.getStackInSlot(i))) return storage.getStackInSlot(i);
                continue;
            }
            for (ItemStack inner : getBundle(slot.stack()).items()) if (isBall(inner)) return inner;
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
            IItemHandler storage = getStorage(slot);
            if (storage != null) {
                for (int i = 0; i < storage.getSlots(); i++) {
                    ItemStack ball = ItemStack.EMPTY;
                    if (isBall(storage.getStackInSlot(i))) ball = storage.extractItem(i, 1, false);
                    if (ball.isEmpty()) continue;
                    slot.container().setChanged();
                    return ball;
                }
                continue;
            }
            List<ItemStack> bundled = new ArrayList<>();
            getBundle(slot.stack()).itemsCopy().forEach(bundled::add);
            for (ItemStack inner : bundled) {
                if (!isBall(inner)) continue;
                ItemStack ball = inner.split(1);
                bundled.removeIf(ItemStack::isEmpty);
                slot.stack().set(DataComponents.BUNDLE_CONTENTS, new BundleContents(bundled));
                slot.container().setChanged();
                return ball;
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

    private static BundleContents getBundle(ItemStack stack) {
        boolean closed = isBall(stack) || stack.getItem() instanceof BlockItem;
        if (closed) return BundleContents.EMPTY;
        return stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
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

    static int devWearHeld(ServerPlayer player) {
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
