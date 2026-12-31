package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class MegaBossLight {
    private MegaBossLight() {}

    // On huge bosses this spot can be inside the ground and that makes them black
    static Vec3 getLightPos(Entity entity, Vec3 lightPos) {
        if (entity != MegaFightClient.getBoss()) return lightPos;
        Entity player = Minecraft.getInstance().player;
        if (player != null && lightPos.y < player.getY() + 1) lightPos = new Vec3(lightPos.x, player.getY() + 1, lightPos.z);
        BlockPos blockPos = BlockPos.containing(lightPos);
        for (int up = 0; up < 24; up++) if (!entity.level().getBlockState(blockPos.above(up)).canOcclude()) return lightPos.add(0, up, 0);
        return lightPos;
    }
}
