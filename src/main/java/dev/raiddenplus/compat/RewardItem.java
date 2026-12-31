package dev.raiddenplus.compat;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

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

    public boolean isSameItem(ItemStack other) { return ItemStack.isSameItemSameComponents(stack, other); }
}
