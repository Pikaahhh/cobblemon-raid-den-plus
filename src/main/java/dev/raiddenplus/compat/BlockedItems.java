package dev.raiddenplus.compat;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * Items a raid boss's drops never give: the Light Ball, Exp. Candy XS to XL, and Mega Stones (any stack Mega Showdown treats as one
 * through its mega_showdown:registry_type_component "mega", or anything tagged mega_showdown:mega_stone). compat.SvRaidRewards keeps
 * them out of the boss drops it hands out; Exp. Candy still comes from the reward table itself.
 */
public final class BlockedItems {
    public static final Set<ResourceLocation> EXP_CANDY = Set.of(candy("xs"), candy("s"), candy("m"), candy("l"), candy("xl"));
    private static final ResourceLocation LIGHT_BALL = ResourceLocation.fromNamespaceAndPath("cobblemon", "light_ball");
    private static final ResourceLocation MEGA_TYPE = ResourceLocation.fromNamespaceAndPath("mega_showdown", "registry_type_component");
    private static final TagKey<Item> MEGA_TAG = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("mega_showdown", "mega_stone"));

    private BlockedItems() {
    }

    private static ResourceLocation candy(String size) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "exp_candy_" + size);
    }

    /** Whether this is one of the items blocked (a Light Ball or an Exp. Candy). */
    public static boolean isBlocked(ItemStack stack) {
        return stack != null && !stack.isEmpty() && (LIGHT_BALL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())) || isExpCandy(stack));
    }

    /** A Mega Stone (Mega Showdown's "mega" registry type on the stack, or the tag mega_showdown:mega_stone). */
    public static boolean isMegaStone(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(MEGA_TAG)) return true;
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MEGA_TYPE);
        return type != null && "mega".equals(stack.get(type));
    }

    /** A blocked item or a Mega Stone. */
    public static boolean isStopped(ItemStack stack) {
        return isBlocked(stack) || isMegaStone(stack);
    }

    public static boolean isExpCandy(ItemStack stack) {
        return stack != null && !stack.isEmpty() && EXP_CANDY.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
