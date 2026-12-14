package dev.raiddenplus.battleanim;

/**
 * The path of a send-out's ball after it leaves the trainer's hand: one arc under gravity from the hand to OPEN_HEIGHT above the
 * Pokémon's spot, where it opens, at about THROW_SPEED along the ground (no shorter than Cobblemon's FLIGHT, no longer than
 * LONGEST_THROW), tumbling forward. Plain Java with no Minecraft types; positions are {x, y, z} in blocks. The length is worked out when
 * the throw starts (length, from the trainer's distance to the Pokémon) so the battle and the camera know when the Pokémon comes out;
 * plan then fits the arc to that length from where the hand really lets go.
 */
public final class BallPath {
    /** Gravity in blocks/s², the ball's scale (Cobblemon's in-hand size from PlayerRecallBallRenderer, kept the same all the way from
     *  the hand) and its radius in blocks. */
    public static final double GRAVITY = 9.8, SIZE = 0.54, RADIUS = SIZE * 4 / 16.0;
    /** How far ahead of the trainer's feet the hand lets go, for the length at the throw's start (blocks). */
    static final double HAND_AHEAD = 0.5;
    /** Ground speed (blocks/s), longest flight (s), how high above the spot it opens (blocks) and tumble rate (degrees/s). */
    static final double THROW_SPEED = 10, LONGEST_THROW = 1.0, OPEN_HEIGHT = 0.5, TUMBLE = 720;

    public final double length;
    private final double[] start;
    private final double dirX, dirZ, yaw, vAir, vy0, distance;

    /** How long the ball takes from the hand to where it opens (s), with the trainer distance blocks from the Pokémon horizontally. */
    public static double length(double distance) {
        return Math.max(BattleMotions.Timing.FLIGHT, Math.min(LONGEST_THROW, Math.max(0, distance - HAND_AHEAD) / THROW_SPEED));
    }

    private BallPath(double length, double[] start, double[] end) {
        this.length = length;
        this.start = start.clone();
        double dx = end[0] - start[0], dz = end[2] - start[2];
        distance = Math.sqrt(dx * dx + dz * dz);
        dirX = distance < 1e-6 ? 0 : dx / distance;
        dirZ = distance < 1e-6 ? 1 : dz / distance;
        yaw = Math.toDegrees(Math.atan2(dirX, dirZ));
        vAir = distance / length;
        vy0 = (end[1] + OPEN_HEIGHT - start[1] + 0.5 * GRAVITY * length * length) / length;
    }

    /** The path from the ball in the hand (start, its centre) to the Pokémon's spot (end, on the ground), taking length seconds
     *  (length(distance) at the throw's start). */
    public static BallPath plan(double[] start, double[] end, double length) {
        return new BallPath(Math.max(length, 0.1), start, end);
    }

    /** The ball t seconds after it left the hand: {x, y, z of its centre, spin (degrees about the axis across its heading, top
     *  turning forward), yaw (heading in degrees, atan2 of x over z)}. Past its length it stays where it opened. */
    public double[] at(double t) {
        double u = Math.min(Math.max(0, t), length), s = Math.min(distance, vAir * u);
        double y = start[1] + vy0 * u - 0.5 * GRAVITY * u * u;
        return new double[]{start[0] + dirX * s, y, start[2] + dirZ * s, TUMBLE * u, yaw};
    }
}
