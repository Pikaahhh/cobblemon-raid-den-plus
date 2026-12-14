package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

/**
 * A trainer's gesture when using a form-changing item in the arena. The trainer whose Pokémon transforms plays it over their battle
 * stance, the same way a throw is played (BattleMotions.Track, act TRANSFORM), and it adds nothing at its start and end. Plain Java
 * with no Minecraft types, so the poses can be sampled outside the game.
 * <p>It starts with the transformation (arena.ArenaTransform, as Mega Showdown's effect begins). The item's power goes out at
 * release(), after a gathering (Key Stone pressed, Tera Orb charging, band clenched, fists drawn in), and length() is when the body is
 * back in the stance.
 * <p>Units are those of styles.SendStyle (degrees and model px). Arm angles are set as whole values over the stance (Arms.to, with a
 * weight that starts and ends at 0), so the arm positions are the same over every stance and only need checking against the head and
 * body once. Everything else (lean, twist, hips, head, feet) is added to the stance.
 */
public interface Gesture {
    /** The transformation kind (arena.ArenaNet's MEGA, TERA, DYNAMAX, FORM). */
    int kind();

    String id();

    /** Seconds from the start to the release. */
    double release();

    /** Seconds from the start to the body back in the stance. */
    double length();

    /** The gesture's changes to b (the stance in it), u seconds in, aim degrees towards the Pokémon (to the right for more than 0). */
    void apply(BattleMotions.Body b, double u, double aim);

    /** Seconds in where a hold (Gestures.held, the arena's close shot before the effect) freezes the gesture: the end of the
     *  gathering, with the item held up. */
    double holdAt();

    /** Seconds in until which the item shows in the hand (BattleAnims: the Tera Orb thrown at the release, the others until the arm
     *  comes down). */
    double itemUntil();

    /** Builds the gathering up over the frozen pose during a hold. k is its weight (0 at the ends of the hold, rising through it) and q
     *  the seconds held. Keep it to small turns of the item arm and the body's lean and height. */
    default void charge(BattleMotions.Body b, double k, double q) {
    }
}
