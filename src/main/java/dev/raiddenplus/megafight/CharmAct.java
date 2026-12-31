package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

final class CharmAct extends MindAct {
    static final int BLOW = 1;
    static final int CHARMED = 2;
    static final int WIND_UP_TICKS = 18;
    static final int HEART_TICKS = 150;
    static final int FADE_TICKS = 20;
    static final int CHARMED_TICKS = 600;
    static final double SPEED = 0.22;
    static final double TURN_DEGREES_PER_TICK = 2.4;
    static final double RADIUS = 0.8;
    static final double HEIGHT = 1.1;
    static final double DAMAGE_LEFT = 0.75;

    CharmAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        drifts = new MindDrifts(this, RADIUS, HEIGHT, false, this::charm);
        playChargeSound(move);
        fight.packets.sendPose(boss, "charm", MegaFightAnims.STATUS);
        beginPhase(BLOW, bossPos(), 0, WIND_UP_TICKS);
    }

    private boolean charm(Fighter fighter, Combatant pokemon) {
        fighter.ailments.weaken(fight.tick, CHARMED_TICKS, DAMAGE_LEFT);
        Vec3 pos = fight.trainers.getTrainerPos(fighter);
        playSound(pos, MegaFightSounds.getImpactSound(move, true));
        sendPhaseOn(CHARMED, fight.getPlayer(fighter).getId(), pos, CHARMED_TICKS);
        return true;
    }

    @Override
    boolean step() {
        if (phaseTicks < WIND_UP_TICKS) return false;
        if (phaseTicks == WIND_UP_TICKS) {
            logMove(move);
            playReleaseSound(move);
            for (Fighter fighter : fight.fighters.values()) {
                if (!(fight.trainers.getTrainerPos(fighter) instanceof Vec3 trainerPos)) continue;
                Vec3 direction = getDirectionTo(bossPos(), trainerPos);
                drifts.launch(bossPos().add(direction.scale(boss.halfWidth() + 0.4)), direction, SPEED, TURN_DEGREES_PER_TICK, HEART_TICKS,
                        FADE_TICKS, fighter, false);
            }
        }
        drifts.tick();
        return drifts.isEmpty() && finish();
    }
}
