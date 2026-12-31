package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.Map;

final class HypnosisAct extends MindAct {
    static final int GAZE = 1;
    static final int COMMAND = 2;
    static final int CONTROLLED = 3;
    static final int REFUSES = 4;
    static final int MISSED = 5;

    static final int AIM_TICKS = 22;
    static final int AIM_LOCKED_TICKS = 28;
    static final int CONTROL_TICKS = 100;

    static final int COMMAND_INTERVAL = 18;
    static final int FIRST_COMMAND_DELAY = 10;
    static final int MISSED_TICKS = 14;
    static final int MAX_TIMES_OBEYED = 2;

    static final double GAZE_RANGE = 14;
    static final double GAZE_HALF_ANGLE = 18;
    static final double OBEY_CHANCE = 0.25;

    private final Map<Fighter, Integer> timesObeyed = new LinkedHashMap<>();

    HypnosisAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.IN_FRONT);
        pickAim();
        phase = GAZE;
        fight.turns.onBigMoveStart();
        logMove(move);
        playChargeSound(move);
        fight.packets.sendPose(boss, "hypnosis_gaze", MegaFightAnims.STATUS);
        showGaze();
    }

    private void showGaze() {
        sendPhase(GAZE, onFloor(bossPos()), facing, GAZE_RANGE, AIM_TICKS + AIM_LOCKED_TICKS, phaseTicks >= AIM_TICKS ? 1 : 0, phaseTicks);
    }

    @Override
    boolean step() {
        if (phase == GAZE) {
            followAim(AIM_TICKS);
            faceAim();
            if (phaseTicks <= AIM_TICKS && phaseTicks % 2 == 0) showGaze();
            if (phaseTicks >= AIM_TICKS + AIM_LOCKED_TICKS) takeControl();
            return false;
        }
        standFacing(null);
        if (phase == MISSED) return phaseTicks >= MISSED_TICKS && finish();
        timesObeyed.keySet().removeIf(fighter -> fight.trainers.getTrainerPos(fighter) == null);
        if (phaseTicks >= CONTROL_TICKS || timesObeyed.isEmpty()) return finish();
        if (phaseTicks >= FIRST_COMMAND_DELAY && (phaseTicks - FIRST_COMMAND_DELAY) % COMMAND_INTERVAL == 0) {
            timesObeyed.replaceAll(this::commandPokemon);
        }
        return false;
    }

    private void takeControl() {
        playReleaseSound(move);
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = getExposedPlayer(fighter);
            if (player == null || !MindShape.isInGaze(player.getX() - bossPos().x, player.getZ() - bossPos().z, facing.x, facing.z)) {
                continue;
            }
            fighter.ailments.control(fight.tick, CONTROL_TICKS);
            timesObeyed.put(fighter, 0);
            playSound(player.position(), MegaFightSounds.getImpactSound(move, true));
            sendPhaseOn(CONTROLLED, player.getId(), player.position(), CONTROL_TICKS);
        }

        boolean missed = timesObeyed.isEmpty();
        if (!missed) fight.packets.sendPose(boss, "hypnosis_command", MegaFightAnims.STATUS);
        int newPhase = COMMAND;
        int ticks = CONTROL_TICKS;
        if (missed) {
            newPhase = MISSED;
            ticks = MISSED_TICKS;
        }
        beginPhase(newPhase, onFloor(bossPos()), facing, GAZE_RANGE, ticks, 0, 0);
    }

    private int commandPokemon(Fighter fighter, int obeyed) {
        Combatant combatant = fighter.activePartner();
        if (obeyed >= MAX_TIMES_OBEYED || combatant == null || combatant.action != null) return obeyed;
        if (fight.random.nextDouble() < OBEY_CHANCE) {
            if (fight.trainers.turnPartnerOnTrainer(fighter)) return obeyed + 1;
            return obeyed;
        }
        sendPhaseOn(REFUSES, combatant.entity.getId(), combatant.centre(), 14);
        return obeyed;
    }

    @Override
    void cleanUp() {
        boolean isFinished = phase == COMMAND && phaseTicks >= CONTROL_TICKS;
        for (Fighter fighter : timesObeyed.keySet()) {
            fighter.ailments.end(TrainerStatuses.CONTROLLED, fight.tick);
            if (!isFinished) fight.trainers.stopAttackingTrainer(fighter);
        }
        timesObeyed.clear();
        super.cleanUp();
    }
}
