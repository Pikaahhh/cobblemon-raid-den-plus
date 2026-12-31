package dev.raiddenplus.compat;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.data.raid.RaidType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class MaxDenShape {
    public static final VoxelShape SHAPE = Shapes.box(-0.5, 0, -0.5, 1.5, 0.5, 1.5);

    public static boolean isMaxCrystal(BlockState state) {
        return state.hasProperty(RaidCrystalBlock.RAID_TYPE) && state.getValue(RaidCrystalBlock.RAID_TYPE) == RaidType.STELLAR;
    }
}
