package dev.raiddenplus.battleanim.styles;

import dev.raiddenplus.battleanim.BattleMotions;

/**
 * A send-out style: the throw a trainer does when Cobblemon sends their Pokémon out in a battle. Plain Java with no Minecraft types,
 * so poses can be sampled outside the game.
 * <p>
 * Each style is one class in this package, registered in SendStyles. toss is called every frame of the throw with u the seconds since
 * it started (0 to length()), and adds to the battle stance already in b (BattleMotions.stance). Add to the stance's values rather
 * than setting them, so the throw comes out of and returns to the stance by itself, and make the changes zero at u 0 and from
 * length() on (curve(u, 0, 0, ..., length(), 0) does that). The ball leaves the hand at release(): Cobblemon's ball is handed over at
 * the palm of the posed right arm (BattleMotions.ball), so the hand should be moving forward then. Until then the ball is drawn in
 * the right hand.
 * <p>
 * aim is the angle from the body's facing to where the Pokémon lands, in degrees (positive to the right, clamped to 45 either way).
 * Body uses Motion.Pose's units (degrees, model px): lean, twist, side, the hips (hipX, hipZ, upY), the head (headX, headY, headZ), the
 * arms ra/la [x, y, z] (ModelPart angles over the body's turn: positive ra[0] swings the right arm back, negative forward and up;
 * positive ra[2] moves it out to the side), the feet (rfX, rfZ, lfX, lfZ, positions on the ground, so a foot stays planted unless
 * moved), and yaw (the whole body turned about its feet, degrees to the right). Key with Motion.curve(u, t0, v0, t1, v1, ...). Limbs
 * are rigid, with no knees or elbows. Keep release() at most SendStyles.MOST_RELEASE, since the Pokémon stays hidden while the trainer
 * winds up.
 */
public interface SendStyle {
    /** The style's id, as SendStyles looks it up. */
    String id();

    /** Seconds from the throw's start to the ball leaving the hand. */
    double release();

    /** Seconds from the throw's start to the body being back in the stance. */
    double length();

    /** The throw's changes over the stance, u seconds from its start, turned aim degrees towards the Pokémon. */
    void toss(BattleMotions.Body b, double u, double aim);
}
