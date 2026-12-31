package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;

final class WishAct extends MindAct {
    static final int WISH = 1;
    static final int WAIT = 2;
    static final int STAR_FALL = 3;
    static final int HEAL = 4;
    static final int WISH_TICKS = 30;
    static final int STAR_FALL_TICKS = 26;
    static final int HEAL_TICKS = 40;
    static final int MIN_WAIT_TICKS = 100;
    static final double LOW_HP_SHARE = 0.4;
    static final double HEALED_HP_SHARE = 0.2;

    WishAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        logMove(move);
        playChargeSound(move);
        fight.packets.sendPose(boss, "wish", MegaFightAnims.STATUS);
        beginPhase(WISH, bossPos(), 0, WISH_TICKS);
    }

    @Override boolean outlastsStun() { return true; }

    @Override
    boolean step() {
        switch (phase) {
            case WISH -> {
                if (phaseTicks < WISH_TICKS) return false;
                playReleaseSound(move);
                beginPhase(WAIT, bossPos(), 0, 1);
            }
            case WAIT -> {
                if (phaseTicks < MIN_WAIT_TICKS - WISH_TICKS || boss.hp > boss.maxHp * LOW_HP_SHARE || boss.gone) return false;
                fight.log(boss, Component.translatable("raid_den_plus.megafight.log.wish", boss.pokemon.getDisplayName(false)), null);
                beginPhase(STAR_FALL, bossPos(), 0, STAR_FALL_TICKS);
            }
            case STAR_FALL -> {
                if (phaseTicks < STAR_FALL_TICKS) return false;
                playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true), 1, 1.2);
                beginPhase(HEAL, bossPos(), 0, HEAL_TICKS);
            }
            default -> fight.damage.healBoss(HEALED_HP_SHARE / HEAL_TICKS);
        }
        return phase == HEAL && phaseTicks >= HEAL_TICKS && finish();
    }
}
