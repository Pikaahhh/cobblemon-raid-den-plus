package dev.raiddenplus.compat;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A Max den's outline, click box and collision: the 2 x 2 blocks round its crystal, as low as the den model's columns. */
public final class MaxDenShape {
    public static final VoxelShape SHAPE = Shapes.box(-0.5, 0, -0.5, 1.5, 0.5, 1.5);

    private MaxDenShape() {
    }

    public static boolean isMax(BlockState state) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty("raid_type");
        return p != null && name(state, p).equals(MaxRaids.STELLAR);
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }
}
