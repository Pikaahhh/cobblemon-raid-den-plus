package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

final class CurseAct extends BossAct {
    static final int GATHER = 1;
    static final int LAND = 2;
    static final int CURSED = 3;
    private static final int GATHER_TICKS = 40;
    private static final int REST_TICKS = 24;
    private static final double BOSS_HP_COST = 0.2;
    private static final double TRAINER_HP_LEFT = 0.5;

    CurseAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        fight.phases.bossRoar();
        fight.packets.sendPose(boss, "curse_gather", -1);
        playChargeSound(move);
        beginPhase(GATHER, bossPos(), boss.halfWidth(), GATHER_TICKS);
    }

    @Override
    boolean step() {
        faceFocus(0.05);
        if (phase == GATHER && phaseTicks >= GATHER_TICKS) landCurse();
        return phase == LAND && phaseTicks >= REST_TICKS && finish();
    }

    private void landCurse() {
        logMove(move);
        playReleaseSound(move);
        beginPhase(LAND, bossPos(), boss.halfWidth(), REST_TICKS);
        fight.damage.payBossHp(BOSS_HP_COST);
        fight.packets.sendPose(boss, "curse_nail", MegaFightAnims.FLINCH);
        for (Fighter fighter : fight.fighters.values()) {
            fight.trainers.capTrainerHp(fighter, TRAINER_HP_LEFT);
            Vec3 pos = fight.trainers.getTrainerPos(fighter);
            if (pos == null) continue;
            playSound(pos, MegaFightSounds.getImpactSound(move, true), 0.6, 1);
            sendPhase(CURSED, pos, Vec3.ZERO, 1, REST_TICKS, 0, fight.getPlayer(fighter).getId());
        }
        fight.log(boss, Component.translatable("raid_den_plus.megafight.log.curse", boss.pokemon.getDisplayName(false)), null);
    }

    @Override void cleanUp() { enterPhase(OFF); }
}
