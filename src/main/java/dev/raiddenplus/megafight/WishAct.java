package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Mega Audino's Wish, once in a fight. */
final class WishAct extends MindAct {
    static final int WISHES = 1;
    static final int WAITS = 2;
    static final int FALLS = 3;
    static final int HEALS = 4;
    static final int RISES = 30;
    static final int DOWN = 26;
    static final int HEALING = 40;
    static final int SOONEST = 100;
    static final double LOW = 0.4;
    static final double GIVES = 0.2;

    WishAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        says(move);
        charges(move);
        fight.pose(boss, "wish", MegaFightAnims.STATUS);
        begins(WISHES, boss.entity.position(), Vec3.ZERO, 0, RISES, 0, 0);
    }

    @Override
    boolean outlasts() {
        return true;
    }

    @Override
    boolean step() {
        age++;
        switch (phase) {
            case WISHES -> {
                if (age < RISES) return false;
                releases(move, boss.centre());
                begins(WAITS, boss.entity.position(), Vec3.ZERO, 0, 1, 0, 0);
            }
            case WAITS -> {
                if (age < SOONEST - RISES || boss.hp > boss.maxHp * LOW || boss.gone) return false;
                fight.log(boss, Component.translatable("raid_den_plus.megafight.log.wish", boss.pokemon.getDisplayName(false)), null);
                begins(FALLS, boss.entity.position(), Vec3.ZERO, 0, DOWN, 0, 0);
            }
            case FALLS -> {
                if (age < DOWN) return false;
                sound(boss.centre(), MegaFightSounds.release(move, true), 1, 1.2);
                begins(HEALS, boss.entity.position(), Vec3.ZERO, 0, HEALING, 0, 0);
            }
            default -> {
                fight.bossHeals(GIVES / HEALING);
                if (age < HEALING) return false;
                drop();
                return true;
            }
        }
        return false;
    }
}
