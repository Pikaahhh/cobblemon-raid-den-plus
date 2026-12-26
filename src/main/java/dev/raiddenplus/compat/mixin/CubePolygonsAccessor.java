package dev.raiddenplus.compat.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads a model cube's faces. */
@Mixin(ModelPart.Cube.class)
public interface CubePolygonsAccessor {
    @Accessor("polygons")
    ModelPart.Polygon[] raid_den_plus$polygons();
}
