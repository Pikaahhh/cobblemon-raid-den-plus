package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.SvRaidIntroClient;
import net.minecraft.world.phys.Vec3;

import static dev.raiddenplus.megafight.EntranceScene.*;

record SceneCamera(Vec3 pos, double yaw, double pitch, double fov) {
    static SceneCamera lookAt(Vec3 pos, Vec3 target, double fov) {
        double x = target.x - pos.x, y = target.y - pos.y, z = target.z - pos.z;
        double yaw = Math.toDegrees(Math.atan2(-x, z));
        double pitch = -Math.toDegrees(Math.atan2(y, Math.max(1e-6, Math.hypot(x, z))));
        return new SceneCamera(pos, yaw, pitch, fov);
    }

    SceneCamera moveTo(SceneCamera other, double progress) {
        double turn = Math.IEEEremainder(other.yaw - yaw, 360);
        return new SceneCamera(pos.lerp(other.pos, progress), yaw + turn * progress, mix(pitch, other.pitch, progress),
                mix(fov, other.fov, progress));
    }

    SceneCamera shake(double frame, double strength) {
        if (strength <= 0) return this;
        double ticks = frame / FPS * 20;
        double angle = Math.toRadians(yaw);
        double sideways = noise(ticks, 1) * strength;
        return new SceneCamera(pos.add(Math.cos(angle) * sideways, noise(ticks, 2) * strength, Math.sin(angle) * sideways), yaw,
                pitch, fov);
    }

    SvRaidIntroClient.View toView() {
        return new SvRaidIntroClient.View(pos, (float) yaw, (float) pitch);
    }
}
