package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

final class BossWard {
    final UUID id = UUID.randomUUID();
    final AABB box;
    final Vec3 base;
    final double halfWidth;
    double hp;
    final double maxHp;
    final int wallId;
    final int shotId;

    BossWard(AABB box, Vec3 base, double halfWidth, double hp, int wallId, int shotId) {
        this.box = box;
        this.base = base;
        this.halfWidth = halfWidth;
        this.hp = maxHp = hp;
        this.wallId = wallId;
        this.shotId = shotId;
    }

    Vec3 centre() { return new Vec3(base.x, box.getCenter().y, base.z); }
}
