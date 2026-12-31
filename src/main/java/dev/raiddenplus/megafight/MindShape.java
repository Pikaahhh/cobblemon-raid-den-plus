package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;

import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

// Shared so the server and the client agree on who gets hit
final class MindShape {
    private MindShape() {}

    static boolean isInGaze(double x, double z, double wayX, double wayZ) {
        double distance = Math.hypot(x, z);
        return distance <= HypnosisAct.GAZE_RANGE && (distance < 0.5
                || (x * wayX + z * wayZ) / distance >= Math.cos(Math.toRadians(HypnosisAct.GAZE_HALF_ANGLE)));
    }

    static double getLiftHeight(double ticks) {
        double slamProgress = Mth.clamp((ticks - LiftAct.LIFT_TICKS - LiftAct.HANG_TICKS) / LiftAct.SLAM_TICKS, 0, 1);
        return LiftAct.LIFT_HEIGHT * smooth(ticks / LiftAct.LIFT_TICKS) * (1 - slamProgress * slamProgress);
    }

    static boolean isInFreezeLane(double x, double z, double wayX, double wayZ, double length, double halfWidth) {
        double along = x * wayX + z * wayZ;
        return along >= -halfWidth && along <= length + halfWidth
                && Math.abs(x * wayZ - z * wayX) <= FreezeDryAct.BREATH_RADIUS + halfWidth;
    }

    static final class Drift {
        final double speed;
        final double turnDegrees;
        double x, z;
        double wayX, wayZ;
        int age;
        int lifetime;
        boolean hasPassed;
        private final int fadeTicks;

        Drift(double x, double z, double wayX, double wayZ, double speed, double turnDegrees, int lifetime, int fadeTicks) {
            double length = Math.max(1e-6, Math.hypot(wayX, wayZ));
            this.x = x;
            this.z = z;
            this.wayX = wayX / length;
            this.wayZ = wayZ / length;
            this.speed = speed;
            this.turnDegrees = turnDegrees;
            this.lifetime = lifetime;
            this.fadeTicks = fadeTicks;
        }

        boolean step(double toX, double toZ) {
            double dx = toX - x, dz = toZ - z;
            double distance = Math.hypot(dx, dz);
            if (!hasPassed && turnDegrees > 0 && distance > 0.05) {
                double angle = Math.atan2(wayX * dz - wayZ * dx, wayX * dx + wayZ * dz);
                if (Math.abs(angle) > Math.PI / 2 && distance < 3) {
                    hasPassed = true;
                    lifetime = Math.min(lifetime, age + fadeTicks);
                } else {
                    double turn = Mth.clamp(angle, -Math.toRadians(turnDegrees), Math.toRadians(turnDegrees));
                    double cos = Math.cos(turn), sin = Math.sin(turn);
                    double oldWayX = wayX;
                    wayX = oldWayX * cos - wayZ * sin;
                    wayZ = oldWayX * sin + wayZ * cos;
                }
            }

            x += wayX * speed;
            z += wayZ * speed;
            return ++age < lifetime;
        }
    }
}
