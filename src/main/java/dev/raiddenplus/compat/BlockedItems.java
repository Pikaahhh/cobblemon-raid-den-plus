package dev.raiddenplus.compat;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

public final class BlockedItems {
    private static final Set<String> BLOCKED_ITEMS = Set.of("cobblemon:light_ball", "cobblemon:exp_candy_xs", "cobblemon:exp_candy_s",
            "cobblemon:exp_candy_m", "cobblemon:exp_candy_l", "cobblemon:exp_candy_xl");
    private static final ResourceLocation MEGA_TYPE_COMPONENT = ResourceLocation.fromNamespaceAndPath("mega_showdown",
            "registry_type_component");
    private static final TagKey<Item> MEGA_STONES = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("mega_showdown", "mega_stone"));

    public static boolean isBlocked(ItemStack stack) {
        return stack != null && !stack.isEmpty() && BLOCKED_ITEMS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    public static boolean isBlockedOrMegaStone(ItemStack stack) {
        return isBlocked(stack) || isMegaStone(stack);
    }

    private static boolean isMegaStone(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MEGA_TYPE_COMPONENT);
        return stack.is(MEGA_STONES) || type != null && "mega".equals(stack.get(type));
    }
}
