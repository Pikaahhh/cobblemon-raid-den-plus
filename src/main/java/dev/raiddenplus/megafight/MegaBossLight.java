package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Where the boss takes its light from. */
final class MegaBossLight {
    private MegaBossLight() {
    }

    static Vec3 at(Entity e, Vec3 at) {
        if (e != MegaFightClient.boss()) return at;
        Entity stands = Minecraft.getInstance().player;
        if (stands != null && at.y < stands.getY() + 1) at = new Vec3(at.x, stands.getY() + 1, at.z);
        BlockPos p = BlockPos.containing(at);
        for (int up = 0; up < 24; up++) {
            if (!e.level().getBlockState(p.above(up)).canOcclude()) return up == 0 ? at : at.add(0, up, 0);
        }
        return at;
    }
}
