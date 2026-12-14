package dev.raiddenplus.compat.mixin;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Raid Dens' own start of a raid at a crystal, with all its checks (used by SvRaidLobby once everyone is ready). */
@Mixin(value = RaidCrystalBlock.class, remap = false)
public interface RaidCrystalBlockInvoker {
    @Invoker("startOrJoinRaid")
    boolean raid_den_plus$startOrJoinRaid(Player player, BlockState state, RaidCrystalBlockEntity crystal, ItemStack key);
}
