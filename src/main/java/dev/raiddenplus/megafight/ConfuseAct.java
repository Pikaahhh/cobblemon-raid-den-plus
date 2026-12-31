package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class ConfuseAct extends MindAct {
    static final int GATHER = 1;
    static final int MUDDLED = 2;
    static final int TURNED = 3;

    static final int WIND_UP_TICKS = 24;
    static final int LIGHT_TICKS = 190;
    static final int FADE_TICKS = 24;
    static final int CONFUSED_TICKS = 240;

    static final double SPEED = 0.2;
    static final double TURN_DEGREES_PER_TICK = 2.4;
    static final double RADIUS = 0.75;
    static final double HEIGHT = 1.1;
    static final double WRONG_MOVE_CHANCE = 0.4;
    static final double TURN_ON_TRAINER_CHANCE = 0.35;
    private static final double TRAINER_CHANCE = 0.6;

    ConfuseAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        drifts = new MindDrifts(this, RADIUS, HEIGHT, true, this::confuse);
        playChargeSound(move);
        fight.packets.sendPose(boss, "confuseray", MegaFightAnims.STATUS);
        beginPhase(GATHER, bossPos(), 0, WIND_UP_TICKS);
    }

    private boolean confuse(Fighter fighter, @Nullable Combatant pokemon) {
        if (pokemon == null) {
            fighter.ailments.confuse(fight.tick, CONFUSED_TICKS, WRONG_MOVE_CHANCE);
            sendPhaseOn(MUDDLED, fight.getPlayer(fighter).getId(), fight.trainers.getTrainerPos(fighter), CONFUSED_TICKS);
        } else {
            if (!fight.traits.blocksEffect(pokemon, "confusion", null)) pokemon.confusedUntil = fight.tick + CONFUSED_TICKS;
            fight.traits.cureStatus(pokemon, "confusion");
            pokemon.confusedTurnChance = TURN_ON_TRAINER_CHANCE;
            sendPhaseOn(TURNED, pokemon.entity.getId(), pokemon.entity.position(), CONFUSED_TICKS);
        }
        playSound(pokemon == null ? fight.trainers.getTrainerPos(fighter) : pokemon.centre(), MegaFightSounds.getImpactSound(move, true));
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
                boolean targetsPokemon = fighter.activePartner() != null && fight.random.nextDouble() >= TRAINER_CHANCE;
                Vec3 direction = getDirectionTo(bossPos(), targetsPokemon ? fighter.activePartner().entity.position() : trainerPos);
                drifts.launch(bossPos().add(direction.scale(boss.halfWidth() + 0.4)), direction, SPEED, TURN_DEGREES_PER_TICK, LIGHT_TICKS,
                        FADE_TICKS, fighter, targetsPokemon);
            }
        }
        drifts.tick();
        return drifts.isEmpty() && finish();
    }
}
