package dev.raiddenplus.battleanim.gestures;

import dev.raiddenplus.battleanim.BattleMotions;

/** A trainer's gesture when using a form-changing item in the arena. */
public interface Gesture {
    int kind();

    String id();

    double release();

    double length();

    void apply(BattleMotions.Body b, double u, double aim);

    double holdAt();

    double itemUntil();

    default void charge(BattleMotions.Body b, double k, double q) {
    }
}
