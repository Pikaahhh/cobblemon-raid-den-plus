package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.List;

final class WillOWispAct extends MindAct {
    static final int AIM = 1;
    static final int BURNED = 2;
    static final int WISP_COUNT = 3;

    static final int FIRST_AIM_TICKS = 34;
    static final int NEXT_AIM_TICKS = 22;
    static final int AIM_LOCKED_TICKS = 15;
    static final int BURN_TICKS = 200;
    static final int BURN_EVERY_TICKS = 20;

    static final double WISP_SPEED = 0.55;
    static final double RADIUS = 0.65;
    static final double HEIGHT = 1.0;
    static final double RANGE = 24;
    static final double BURN_DAMAGE = 5;
    static final double TRAINER_HP_LEFT = 1;

    private int wispsSent;

    WillOWispAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        drifts = new MindDrifts(this, RADIUS, HEIGHT, false, this::burnTrainer);
        logMove(move);
        aimNextWisp();
    }

    private void aimNextWisp() {
        pickAim();
        playChargeSound(move);
        fight.packets.sendPose(boss, wispsSent == 0 ? "willowisp_wave" : "willowisp_next", MegaFightAnims.STATUS);
        beginPhase(AIM, bossPos(), facing, 0, getAimTicks(), wispsSent, 0);
    }

    private int getAimTicks() {
        return wispsSent == 0 ? FIRST_AIM_TICKS : NEXT_AIM_TICKS;
    }

    private boolean burnTrainer(Fighter fighter, Combatant pokemon) {
        fighter.ailments.addDamageOverTime(TrainerStatuses.BURN, fight.tick, BURN_TICKS, BURN_DAMAGE, BURN_EVERY_TICKS, TRAINER_HP_LEFT);
        Vec3 trainerPos = fight.trainers.getTrainerPos(fighter);
        playSound(trainerPos, MegaFightSounds.getImpactSound(move, true));
        sendPhaseOn(BURNED, fight.getPlayer(fighter).getId(), trainerPos, BURN_TICKS);
        return true;
    }

    @Override
    boolean step() {
        drifts.tick();
        if (wispsSent >= WISP_COUNT) {
            faceNearestTrainer();
            return drifts.isEmpty() && finish();
        }
        followAim(getAimTicks() - AIM_LOCKED_TICKS);
        // Read this before it turns because the boss can still be sliding
        Vec3 from = bossPos();
        faceAim();
        if (phaseTicks < getAimTicks()) return false;
        playReleaseSound(move);
        drifts.launch(from.add(facing.scale(boss.halfWidth() + 0.3)), facing, WISP_SPEED, 0, (int) Math.ceil(RANGE / WISP_SPEED), 0,
                aimedTrainer == null ? fight.fighters.values().iterator().next() : aimedTrainer, false);
        if (++wispsSent < WISP_COUNT) aimNextWisp();
        return false;
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != AIM || wispsSent >= WISP_COUNT) return List.of();
        int lockedAt = getAimTicks() - AIM_LOCKED_TICKS;
        return createLaneMarks(bossPos().add(facing.scale(boss.halfWidth())), facing, RANGE, RADIUS + 0.2, phaseTicks - lockedAt,
                phaseTicks < lockedAt ? 0 : AIM_LOCKED_TICKS);
    }
}
