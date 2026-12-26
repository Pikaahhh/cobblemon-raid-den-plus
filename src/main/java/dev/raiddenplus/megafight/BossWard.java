package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** The walls and winds a Rogue Mega shelters behind. */
final class BossWard {
    final UUID id = UUID.randomUUID();
    final AABB box;
    final Vec3 foot;
    final double half;
    double hp;
    final double most;
    final int wall, shot;

    BossWard(AABB box, Vec3 foot, double half, double hp, int wall, int shot) {
        this.box = box;
        this.foot = foot;
        this.half = half;
        this.hp = most = hp;
        this.wall = wall;
        this.shot = shot;
    }

    Vec3 centre() {
        return new Vec3(foot.x, box.getCenter().y, foot.z);
    }
}
