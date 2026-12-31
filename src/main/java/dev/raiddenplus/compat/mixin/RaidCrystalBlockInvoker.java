package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = RaidCrystalBlock.class, remap = false)
public interface RaidCrystalBlockInvoker {
    @Invoker("startOrJoinRaid") boolean raid_den_plus$startOrJoinRaid(Player player, BlockState state, RaidCrystalBlockEntity crystal,
            ItemStack key);
}
