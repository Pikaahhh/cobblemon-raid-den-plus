package dev.raiddenplus.battleanim.styles;

import dev.raiddenplus.battleanim.BattleMotions;

/** A send-out style: the throw a trainer does when Cobblemon sends their Pokémon out in a battle. */
public interface SendStyle {
    String id();

    double release();

    double length();

    void toss(BattleMotions.Body b, double u, double aim);
}
