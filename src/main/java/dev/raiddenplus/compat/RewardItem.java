package dev.raiddenplus.compat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * One kind of item and how many of it, used for the raids' reward rows (compat.SvRaidRewards, SvRaidWin.Rewards and the rewards
 * screen). The item is kept as a stack of one with its components; the count can be more than a stack holds.
 */
public final class RewardItem {
    public static final StreamCodec<RegistryFriendlyByteBuf, RewardItem> STREAM_CODEC = StreamCodec.composite(
            ItemStack.STREAM_CODEC, entry -> entry.stack,
            ByteBufCodecs.VAR_INT, entry -> entry.count,
            RewardItem::new);

    public final ItemStack stack;
    public int count;

    public RewardItem(ItemStack stack, int count) {
        this.stack = stack.copyWithCount(1);
        this.count = count;
    }

    public boolean is(ItemStack other) {
        return ItemStack.isSameItemSameComponents(stack, other);
    }
}
