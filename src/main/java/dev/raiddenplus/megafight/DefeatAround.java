package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** What DefeatPlace needs to know about the world. */
record DefeatAround(Level level) implements DefeatPlace.Around {
    @Override
    public boolean free(double x0, double y0, double z0, double x1, double y1, double z1) {
        AABB box = new AABB(x0, y0, z0, x1, y1, z1);
        if (!level.noCollision(box)) return false;
        for (BlockPos at : BlockPos.betweenClosed(Mth.floor(x0), Mth.floor(y0), Mth.floor(z0), Mth.floor(x1), Mth.floor(y1),
                Mth.floor(z1))) {
            if (level.getFluidState(at).is(FluidTags.LAVA)) return false;
        }
        return true;
    }

    @Override
    public double way(double[] from, double[] to) {
        Vec3 a = new Vec3(from[0], from[1], from[2]);
        Vec3 b = new Vec3(to[0], to[1], to[2]);
        double far = a.distanceTo(b);
        if (far < 1e-4) return 1;
        HitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? 1 : Mth.clamp(hit.getLocation().distanceTo(a) / far, 0, 1);
    }
}
