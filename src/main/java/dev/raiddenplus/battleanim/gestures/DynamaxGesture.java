package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

import static dev.raiddenplus.battleanim.Motion.curve;
import static dev.raiddenplus.battleanim.Motion.smooth;

/**
 * The trainer's side of the arena Dynamax: recall the Pokémon, grow the ball, then heave it. It is the same for every trainer whatever
 * their send-out style, and never mirrored, since the ball is always in the right hand. Keyed with Motion.curve over the stance, u
 * seconds from the start:
 * <ul>
 * <li>Recall (0 to HOLD_OUT): BattleMotions.recall's keys with the ball held out at the Pokémon. arena.DynamaxShow's beam leaves at
 *     BEAM_FROM, reaches the Pokémon at BEAM_REACH and has it in the ball at CATCH.</li>
 * <li>Bring in (HOLD_OUT to GROW_FROM): the ball comes in before the chest and the left hand joins it, both hands on it
 *     (BattleMotions.gripBig) by GROW_FROM.</li>
 * <li>Grow (GROW_FROM to GROW_TO, about a second): from Poké Ball size to BIG_R, about as wide as the trainer's upper body. The hands
 *     spread round it and the weight shows: arms sinking, chest going back, knees giving. Then the heft (GROW_TO to WIND_FROM), a dip
 *     as the full weight lands, eyes up to the Pokémon. The size stays fixed after that until it leaves the hands.</li>
 * <li>Heave: a strong, grounded, two-handed underhand throw from the middle of the body, square to the Pokémon with the stance's turn,
 *     tilt and sway removed. Feet set wide (2.50-2.85 s). A slow squat (WIND_FROM to SQUAT): hinged at the hips, back straight, the
 *     ball hanging low before the thighs about 2 px off the ground. A pause at the bottom (SQUAT to DRIVE). The drive (DRIVE to
 *     RELEASE): legs first, then both arms whip the ball forward and up, letting go at belly height at roughly the flight's own speed
 *     and angle (about 13.2 blocks a second at 55 degrees, against the arc's 13.5 at 57 for a Pokémon 10 blocks away). The flight
 *     (DynamaxShow) starts from where the ball was held.</li>
 * <li>Follow-through: arms up to straight out in front, weight forward and the left foot stepping in (3.82-4.0 s), held, then back
 *     into the stance by END.</li>
 * </ul>
 * Body.bigR / bigX / bigY / bigZ / bigOn say where the ball is; BattleAnims draws it there (BattleBall).
 */
public final class DynamaxGesture implements Gesture {
    /** Recall timing in seconds: beam out, beam at the Pokémon, Pokémon in the ball, ball held out until HOLD_OUT. */
    public static final double BEAM_FROM = 0.10, BEAM_REACH = 0.30, CATCH = 0.65, HOLD_OUT = 0.90;
    /** Both hands on the ball from GRIP_FROM to GRIP_ON; it grows from GROW_FROM to GROW_TO. The throw squats from WIND_FROM to SQUAT,
     *  pauses until DRIVE, heaves to RELEASE, the hands are off by LET_GO and the body is back in the stance at END. */
    public static final double GRIP_FROM = 1.02, GRIP_ON = 1.30, GROW_FROM = 1.30, GROW_TO = 2.40, WIND_FROM = 2.85, SQUAT = 3.40, DRIVE = 3.60,
            RELEASE = 3.82, LET_GO = 3.95, END = 5.0;
    /** Where the ball is when it starts to hang from the shoulders at WIND_FROM: its angle forward from straight down (degrees) and its
     *  distance from the shoulder line (px), in the torso's frame. The growing keys leave it 8.5 down and 8.3 out. */
    static final double SWING0 = Math.toDegrees(Math.atan2(8.3, 8.5 - 2)), REACH0 = Math.hypot(8.3, 8.5 - 2);
    /** The ball's radius in model px: a Poké Ball in the hand (Cobblemon's 8 px ball at BattleBall.SIZE), and fully grown. */
    public static final double SMALL_R = 4 * 0.54, BIG_R = 5.0;

    /** Thrown behind the trainer: they turn right round to their right once the ball has grown (TURN_FROM to WIND_FROM), throw as
     *  usual, and turn back (BACK_FROM to BACK_TO). */
    private final boolean behind;
    static final double TURN_FROM = 2.36, BACK_FROM = 4.36, BACK_TO = 4.92;

    public DynamaxGesture() {
        this(false);
    }

    DynamaxGesture(boolean behind) {
        this.behind = behind;
    }

    @Override
    public int kind() {
        return Gestures.DYNAMAX;
    }

    @Override
    public String id() {
        return "dynamax";
    }

    @Override
    public double release() {
        return RELEASE;
    }

    @Override
    public double length() {
        return END;
    }

    /** No hold, since the arena times the start instead. */
    @Override
    public double holdAt() {
        return RELEASE;
    }

    @Override
    public double itemUntil() {
        return 0;
    }

    /** The ball's radius u seconds in (model px). The hands keep closing round it until LET_GO, then it is 0; it is drawn only before
     *  RELEASE. */
    public static double radius(double u) {
        if (u >= LET_GO) return 0;
        return SMALL_R + (BIG_R - SMALL_R) * smooth((u - GROW_FROM) / (GROW_TO - GROW_FROM));
    }

    /** How much it has grown (0 the Poké Ball, 1 the Dynamax ball). */
    public static double grown(double u) {
        return smooth((u - GROW_FROM) / (GROW_TO - GROW_FROM));
    }

    /** Both hands on it (0 to 1). */
    public static double grip(double u) {
        return smooth((u - GRIP_FROM) / (GRIP_ON - GRIP_FROM)) * (1 - smooth((u - RELEASE) / (LET_GO - RELEASE)));
    }

    @Override
    public void apply(BattleMotions.Body b, double u, double aim) {
        if (u <= 0 || u >= END) return;
        double t = u, c = CATCH, h = HOLD_OUT, g0 = GRIP_FROM, g1 = GROW_FROM, g2 = GROW_TO, w0 = WIND_FROM, s0 = SQUAT, d0 = DRIVE, r = RELEASE, e = END;
        // blend each trainer's own stance arms (a hand on the hip, a ball held in both) to the shared stance while the hands go to the
        // ball, and back after the follow-through, so no arm swings through the body
        double shared = curve(t, 0, 0, 0.55, 0, g0, 1, 4.3, 1, e, 0);
        if (shared > 0) {
            BattleMotions.Body s = new BattleMotions.Body();
            BattleMotions.stance(s, 0);
            for (int i = 0; i < 3; i++) {
                b.ra[i] += (s.ra[i] - b.ra[i]) * shared;
                b.la[i] += (s.la[i] - b.la[i]) * shared;
            }
        }
        // the ball: until WIND_FROM it comes in from the right palm, grows before the chest and sinks as it gets heavy. After that it
        // hangs from the shoulders on both arms (swing angle and distance from the shoulder line), lowered with the squat, still
        // through the pause, then whipped up and out as the legs drive, fast enough to match the flight's start speed
        double bx = curve(t, 0, -2, g1, -1, g2, 0, w0, 0);
        double by = curve(t, 0, 6, g1, 6.5, 1.9, 7.2, g2, 8.2, 2.5, 9.0, 2.62, 8.4, w0, 8.5);
        double bz = curve(t, 0, -6.5, g1, -7.2, g2, -8.3, w0, -8.3);
        // the body's lean through the throw (applied below); the ball's swing is kept in world space so it keeps hanging as he bends
        double leanKey = curve(t, 0, 0, 0.30, 4, 0.42, 3, c, 4.5, c + 0.08, 2, c + 0.2, 4, h, 4, g1, 1, 1.9, -2, g2, -4, 2.5, -2.5, w0, -3, 3.10, 12,
                s0, 31, 3.50, 32.5, d0, 32.5, 3.70, 31, 3.76, 27, 3.79, 20, r, 12, 3.86, 7, 3.92, 6.5, 4.0, 10, 4.1, 16, 4.4, 9, 4.8, 1, e, 0);
        if (t > w0) {
            // swing forward from straight down in world space (degrees from where WIND_FROM left it). The whip is one long key (3.78 to
            // 3.86) so the speed peaks evenly over the release, at about 1000 degrees a second
            double world = curve(t, w0, 0, 3.10, -13, s0, -35, 3.50, -36, d0, -36, 3.68, -35.7, 3.73, -35.4, 3.78, -31,
                    3.86, 38, 3.90, 52, 3.96, 58, 4.05, 60);
            double swing = Math.toRadians(SWING0 + world + leanKey + 3);   // leanKey is -3 at WIND_FROM
            double reach = curve(t, w0, REACH0, s0, 10.6, e, 10.6);
            by = 2 + reach * Math.cos(swing);
            bz = -reach * Math.sin(swing);
        }
        b.bigR = radius(u);
        b.bigX = bx;
        b.bigY = by;
        b.bigZ = bz;
        b.bigOn = t < RELEASE ? smooth((t - (g0 + 0.06)) / (g1 - g0)) : 0;
        // the arms, over the stance: the recall's keys to HOLD_OUT, then round the growing ball (gripBig puts the hands on it; these keys
        // keep each arm near where its hand goes), down into the squat and up through the heave together
        b.ra[0] += curve(t, 0, 0, 0.08, 9, 0.30, -76, 0.42, -66, c, -63, c + 0.09, -80, c + 0.22, -69, h, -68, 1.15, -42, g1, -30, 1.9, -26, g2, -22,
                2.55, -20, w0, -22, s0, -4, d0, -4, 3.77, -24, r, -50, 3.86, -86, 3.93, -104, 4.05, -110, 4.35, -96, 4.7, -30, e, 0);
        b.ra[1] += curve(t, 0, 0, h, 0, g1, 10, g2, 14, w0, 14, s0, 12, r, 12, 4.05, 10, 4.35, 8, e, 0);
        b.ra[2] += curve(t, 0, 0, 0.08, 2, 0.30, -6, 0.42, -5, h, -5, 1.15, -26, g1, -30, g2, -22, w0, -22, s0, -16, d0, -16, r, -16, 4.05, -14, 4.35, -12, 4.7, -2, e, 0);
        b.la[0] += curve(t, 0, 0, 0.30, 24, 0.42, 20, h, 20, 1.15, -10, g1, -20, g2, -14, w0, -14, s0, 6, d0, 6, 3.77, -12, r, -38, 3.86, -74, 3.93, -92,
                4.05, -98, 4.35, -84, 4.7, -24, e, 0);
        b.la[1] += curve(t, 0, 0, h, 0, g1, -10, g2, -14, w0, -14, s0, -12, r, -12, 4.05, -10, 4.35, -8, e, 0);
        b.la[2] += curve(t, 0, 0, 0.30, -12, 0.42, -10, h, -10, 1.15, 24, g1, 34, g2, 30, w0, 30, s0, 26, d0, 26, r, 26, 4.05, 22, 4.35, 18, 4.7, 2, e, 0);
        // the body: the recall's lean and dip, chest back and knees giving as the ball gets heavy, then the squat, pause, drive and the
        // weight thrown forward after the release
        b.twist += curve(t, 0, 0, 0.08, 3, 0.30, -12, 0.42, -9, h, -9, g1, -11, g2, -11, w0, -10, 4.4, -10, e, 0);
        // square to the Pokémon for the throw whatever the stance: its turn, tilt and sway fade out as the feet set and back in after
        double square = curve(t, 0, 0, 2.45, 0, w0, 1, 4.4, 1, e, 0);
        b.twist *= 1 - square;
        b.side *= 1 - square;
        b.hipX *= 1 - square;
        b.lean += leanKey;
        b.upY += curve(t, 0, 0, 0.08, 0.25, 0.30, -0.15, 0.42, 0.05, c, 0, c + 0.08, -0.35, c + 0.2, 0, h, 0, g1, 0.1, 1.9, 0.3, g2, 0.55, 2.5, 0.95,
                2.65, 0.45, w0, 0.5, s0, 1.6, 3.50, 1.75, d0, 1.75, 3.70, 1.55, 3.76, 1.25, 3.79, 0.9, r, 0.05, 3.88, -0.3, 4.15, 0.45, 4.5, 0.25, e, 0);
        b.hipZ += curve(t, 0, 0, 0.30, -0.8, h, -0.8, g1, -0.3, g2, 0.2, w0, 0.2, s0, 1.4, d0, 1.5, 3.70, 1.35, 3.76, 1.1, r, -0.9, 3.88, -1.8, 3.95, -1.9, 4.25, -2.2, 4.65, -0.6, e, 0);
        // feet set wide for the squat; the left foot steps in after the release as the weight goes forward
        b.rfX += curve(t, 0, 0, 2.55, 0, 2.80, -1.3, 4.5, -1.3, 4.9, 0, e, 0);
        b.lfX += curve(t, 0, 0, 2.50, 0, 2.72, 1.3, r, 1.3, 4.0, 0.9, 4.5, 0.9, 4.9, 0, e, 0);
        b.lfZ += curve(t, 0, 0, r, 0, 3.98, -2.4, 4.45, -2.4, 4.85, 0, e, 0);
        // the head: on the Pokémon through the recall, down at the ball as it grows, then back on the Pokémon through the squat (chin
        // up against the lean) and following the ball as it goes
        b.headX += curve(t, 0, 0, 0.30, 5, c, 3, c + 0.08, 1, h, 3, g1, 10, 1.9, 14, g2, 12, 2.6, 2, w0, 2, s0, -6, d0, -7, 3.72, -6, r, -10, 4.0, -14,
                4.4, -8, e, 0);
        double towards = aim * curve(t, 0, 0, 0.30, 1, h, 1, g1, 0.5, g2, 0.6, w0, 0.6, s0, 0.9, r, 1, 4.4, 1, e, 0);
        b.twist += 0.4 * towards;
        b.ra[1] += 0.6 * towards * curve(t, 0, 1, h, 1, g1, 0, e, 0);
        b.headY += 0.7 * towards;
        if (behind) {
            b.yaw += curve(t, 0, 0, TURN_FROM, 0, WIND_FROM, 180, BACK_FROM, 180, BACK_TO, 0, e, 0);
            // two steps round each time, the head leading
            b.rfZ += curve(t, 0, 0, TURN_FROM, 0, 2.48, -1.6, 2.64, 0, BACK_FROM, 0, 4.62, 0, 4.76, -1.4, BACK_TO, 0, e, 0);
            b.lfZ += curve(t, 0, 0, 2.58, 0, 2.70, -1.6, WIND_FROM, 0, BACK_FROM, 0, 4.48, -1.4, 4.62, 0, e, 0);
            b.headY += curve(t, 0, 0, TURN_FROM - 0.1, 0, 2.52, 24, WIND_FROM, 0, BACK_FROM - 0.1, 0, 4.54, -24, BACK_TO, 0, e, 0);
        }
        // the hands hold the ball from the sides, a little under it while it's heavy and held low
        double under = curve(t, 0, 0.2, g2, 0.35, w0, 0.35, s0, 0.45, d0, 0.45, r, 0.25, e, 0.25);
        BattleMotions.gripBig(b, grip(u), under);
    }

}
