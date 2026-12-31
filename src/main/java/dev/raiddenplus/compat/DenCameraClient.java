package dev.raiddenplus.compat;

import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class DenCameraClient {
    private static final double WALL_DISTANCE = 0.5;

    public static Vec3 keepInsideDen(Vec3 wanted) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !RaidUtils.isRaidDimension(mc.level)) return wanted;
        MegaArena mega = MegaArena.getCurrent(mc.level);
        if (OtherDens.getCurrentDen() == null && (mega == null || mega.centre == null)) return wanted;
        Vec3 playerPos = mc.player.position().add(0, 1.8, 0);
        Vec3 direction = wanted.subtract(playerPos);
        if (direction.lengthSqr() < 0.01) return wanted;
        Vec3 wallOffset = direction.normalize().scale(WALL_DISTANCE);
        HitResult hit = mc.level.clip(new ClipContext(playerPos, wanted.add(wallOffset), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                mc.player));
        if (hit.getType() == HitResult.Type.MISS) return wanted;
        return hit.getLocation().subtract(wallOffset);
    }
}
