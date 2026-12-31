package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

final class DetectAct extends MindAct {
    static final int WATCH = 1;
    static final int SIDESTEP = 2;
    static final int DODGE_COUNT = 3;
    static final int MAX_TICKS = 400;
    static final int SIDESTEP_TICKS = 13;

    private final Set<MoveAction> dodgedActions = new HashSet<>();
    private int dodgesLeft = DODGE_COUNT;
    private long sidestepUntil;

    DetectAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        logMove(move);
        playReleaseSound(move);
        fight.packets.sendPose(boss, "detect", MegaFightAnims.STATUS);
        beginPhase(WATCH, bossPos(), Vec3.ZERO, 0, MAX_TICKS, dodgesLeft, 0);
    }

    @Override
    boolean tryEvade(Shot shot) {
        if (dodgedActions.contains(shot.action)) return true;
        if (dodgesLeft <= 0) return false;
        sidestep(shot.action, shot.isFlying ? shot.velocity : bossPos().subtract(shot.action.user.entity.position()));
        return true;
    }

    private void sidestep(MoveAction dodgedAction, Vec3 direction) {
        dodgedActions.add(dodgedAction);
        dodgesLeft--;
        sidestepUntil = fight.tick + SIDESTEP_TICKS;
        boolean isToLeft = dodgesLeft % 2 == 0;
        fight.packets.sendPose(boss, isToLeft ? "sidestep_left" : "sidestep_right", -1);
        playSound(boss.centre(), MegaFightSounds.DODGE, 0.6, 1.2);
        sendPhase(SIDESTEP, bossPos(), new Vec3(direction.x, 0, direction.z), boss.halfWidth() + 0.9, SIDESTEP_TICKS, dodgesLeft,
                isToLeft ? 1 : -1);
    }

    @Override
    boolean step() {
        for (Shot shot : fight.shots.live) {
            if (dodgesLeft > 0 && !dodgedActions.contains(shot.action) && isAboutToHit(shot)) sidestep(shot.action, shot.velocity);
        }
        if (dodgesLeft > 0 && phaseTicks < MAX_TICKS || fight.tick < sidestepUntil) return false;
        // Stay on for a move it already dodged or the rest of that move would still hit
        boolean isStillFlying = fight.shots.live.stream().anyMatch(shot -> !shot.isSpent && dodgedActions.contains(shot.action));
        return (!isStillFlying || phaseTicks >= MAX_TICKS + 60) && finish();
    }

    @Override
    void cleanUp() {
        dodgesLeft = 0;
        dodgedActions.clear();
        super.cleanUp();
    }
}
