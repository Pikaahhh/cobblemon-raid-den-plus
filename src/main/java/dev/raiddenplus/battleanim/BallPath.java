package dev.raiddenplus.battleanim;

/** The path of a send-out's ball after it leaves the trainer's hand. */
public final class BallPath {
    public static final double GRAVITY = 9.8;
    public static final double SIZE = 0.54;
    public static final double RADIUS = SIZE * 4 / 16.0;
    static final double HAND_AHEAD = 0.5;
    static final double THROW_SPEED = 10;
    static final double LONGEST_THROW = 1.0;
    static final double OPEN_HEIGHT = 0.5;
    static final double TUMBLE = 720;

    public final double length;
    private final double[] start;
    private final double dirX, dirZ, yaw, vAir, vy0, distance;

    public static double length(double distance) {
        return Math.max(BattleMotions.Timing.FLIGHT, Math.min(LONGEST_THROW, Math.max(0, distance - HAND_AHEAD) / THROW_SPEED));
    }

    private BallPath(double length, double[] start, double[] end) {
        this.length = length;
        this.start = start.clone();
        double dx = end[0] - start[0];
        double dz = end[2] - start[2];
        distance = Math.sqrt(dx * dx + dz * dz);
        dirX = distance < 1e-6 ? 0 : dx / distance;
        dirZ = distance < 1e-6 ? 1 : dz / distance;
        yaw = Math.toDegrees(Math.atan2(dirX, dirZ));
        vAir = distance / length;
        vy0 = (end[1] + OPEN_HEIGHT - start[1] + 0.5 * GRAVITY * length * length) / length;
    }

    public static BallPath plan(double[] start, double[] end, double length) {
        return new BallPath(Math.max(length, 0.1), start, end);
    }

    public double[] at(double t) {
        double u = Math.min(Math.max(0, t), length);
        double s = Math.min(distance, vAir * u);
        double y = start[1] + vy0 * u - 0.5 * GRAVITY * u * u;
        return new double[]{start[0] + dirX * s, y, start[2] + dirZ * s, TUMBLE * u, yaw};
    }
}
