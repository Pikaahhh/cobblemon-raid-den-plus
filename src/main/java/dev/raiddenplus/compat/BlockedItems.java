package dev.raiddenplus.compat;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/** Items a raid boss's drops never give. */
public final class BlockedItems {
    public static final Set<ResourceLocation> EXP_CANDY = Set.of(candy("xs"), candy("s"), candy("m"), candy("l"), candy("xl"));
    private static final ResourceLocation LIGHT_BALL = ResourceLocation.fromNamespaceAndPath("cobblemon", "light_ball");
    private static final ResourceLocation MEGA_TYPE = ResourceLocation.fromNamespaceAndPath("mega_showdown", "registry_type_component");
    private static final TagKey<Item> MEGA_TAG = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("mega_showdown", "mega_stone"));

    private BlockedItems() {
    }

    private static ResourceLocation candy(String size) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "exp_candy_" + size);
    }

    public static boolean isBlocked(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && (LIGHT_BALL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())) || isExpCandy(stack));
    }

    public static boolean isMegaStone(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(MEGA_TAG)) return true;
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MEGA_TYPE);
        return type != null && "mega".equals(stack.get(type));
    }

    public static boolean isStopped(ItemStack stack) {
        return isBlocked(stack) || isMegaStone(stack);
    }

    public static boolean isExpCandy(ItemStack stack) {
        return stack != null && !stack.isEmpty() && EXP_CANDY.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
