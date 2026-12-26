package dev.raiddenplus.compat;

import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Keeps the raids' cameras inside a den from a datapack, which can have less room than ours. */
public final class DenCameraClient {
    private static final double OFF = 0.5;

    private DenCameraClient() {
    }

    public static Vec3 inside(Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        MegaArena mega = mc.level == null ? null : MegaArena.here(mc.level);
        if (mc.player == null || !RaidUtils.isRaidDimension(mc.level) || OtherDens.here() == null && (mega == null || mega.centre == null))
            return want;
        Vec3 from = mc.player.position().add(0, 1.8, 0);
        Vec3 way = want.subtract(from);
        if (way.lengthSqr() < 0.01) return want;
        HitResult wall = mc.level.clip(
                new ClipContext(from, want.add(way.normalize().scale(OFF)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return wall.getType() == HitResult.Type.MISS ? want : wall.getLocation().subtract(way.normalize().scale(OFF));
    }
}
