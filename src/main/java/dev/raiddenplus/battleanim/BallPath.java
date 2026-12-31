package dev.raiddenplus.battleanim;

import net.minecraft.world.phys.Vec3;

final class BallPath {
    static final double SIZE = 0.54;
    private static final double GRAVITY = 9.8;
    private static final double OPEN_HEIGHT = 0.5;
    private static final double DEGREES_PER_SECOND = 720;

    final double flightSeconds;
    private final Vec3 start;
    private final double directionX, directionZ;
    private final double yaw;
    private final double forwardSpeed;
    private final double upSpeed;
    private final double distance;

    BallPath(Vec3 start, Vec3 end, double seconds) {
        this.start = start;
        flightSeconds = Math.max(seconds, 0.1);
        double dx = end.x - start.x, dz = end.z - start.z;
        distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1e-6) {
            directionX = 0;
            directionZ = 1;
        } else {
            directionX = dx / distance;
            directionZ = dz / distance;
        }
        yaw = Math.toDegrees(Math.atan2(directionX, directionZ));
        forwardSpeed = distance / flightSeconds;
        upSpeed = (end.y + OPEN_HEIGHT - start.y + 0.5 * GRAVITY * flightSeconds * flightSeconds) / flightSeconds;
    }

    static double getFlightSeconds(double distance) {
        return Math.max(BattleMotions.FLIGHT_SECONDS, Math.min(1, Math.max(0, distance - 0.5) / 10));
    }

    // Where a thrown ball is at that time. x, y, z, then how far it has tumbled and its yaw
    double[] getPosition(double time) {
        double flown = Math.min(Math.max(0, time), flightSeconds);
        double travelled = Math.min(distance, forwardSpeed * flown);
        return new double[]{start.x + directionX * travelled, start.y + upSpeed * flown - 0.5 * GRAVITY * flown * flown,
                start.z + directionZ * travelled, DEGREES_PER_SECOND * flown, yaw};
    }

    Vec3 getEnd() {
        double[] landing = getPosition(flightSeconds);
        return new Vec3(landing[0], landing[1], landing[2]);
    }
}
