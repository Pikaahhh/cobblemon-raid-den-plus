package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

final class TeleportAct extends MindAct {
    static final int READY = 1;
    static final int RESTING = 2;
    static final int VANISH = 3;
    static final int REAPPEAR = 4;
    static final int MAX_TICKS = 400;
    static final int REST_TICKS = 70;
    static final int GONE_TICKS = 9;
    static final int SETTLE_TICKS = 16;
    private static final int MAX_TRIES = 40;
    private static final double MIN_TELEPORT_DISTANCE = 8;
    private static final double ROOM_TO_OTHERS = 5;

    private final Set<MoveAction> dodgedActions = new HashSet<>();
    private long readyAt = fight.tick + 20;
    private long returnsAt = -1;
    private boolean isShownReady;
    private Vec3 destination = Vec3.ZERO;

    TeleportAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        logMove(move);
        playChargeSound(move);
        fight.packets.sendPose(boss, "teleport", MegaFightAnims.STATUS);
        beginPhase(RESTING, bossPos(), 0, 20);
    }

    private boolean canTeleport() {
        return returnsAt < 0 && fight.tick >= readyAt && !fight.turns.isBossBusy();
    }

    @Override
    boolean tryEvade(Shot shot) {
        if (dodgedActions.contains(shot.action)) return true;
        if (!canTeleport()) return false;
        vanish(shot.action);
        return true;
    }

    private void vanish(MoveAction dodgedAction) {
        dodgedActions.add(dodgedAction);
        destination = findDestination();
        returnsAt = fight.tick + GONE_TICKS;
        readyAt = returnsAt + REST_TICKS;
        isShownReady = false;
        fight.turns.delayBoss(GONE_TICKS + SETTLE_TICKS);
        boss.stopSlide();
        setHidden(true);
        playReleaseSound(move);
        sendPhase(VANISH, bossPos(), destination.subtract(bossPos()), boss.entity.getBbHeight(), GONE_TICKS, 0, 0);
    }

    private Vec3 findDestination() {
        Vec3 best = bossPos();
        double mostRoom = -1;
        for (int i = 0; i < MAX_TRIES; i++) {
            Vec3 pos = fight.arena.keepInArena(randomArenaPos(fight.wallRadius - boss.halfWidth() - 2), boss.halfWidth());
            double room = pos.subtract(bossPos()).horizontalDistance() - MIN_TELEPORT_DISTANCE + ROOM_TO_OTHERS;
            for (Fighter fighter : fight.fighters.values()) {
                if (fight.trainers.getTrainerPos(fighter) instanceof Vec3 trainerPos) {
                    room = Math.min(room, trainerPos.subtract(pos).horizontalDistance() - boss.halfWidth());
                }
                if (fighter.activePartner() instanceof Combatant combatant) {
                    room = Math.min(room, combatant.entity.position().subtract(pos)
                            .horizontalDistance() - boss.halfWidth() - combatant.halfWidth() + ROOM_TO_OTHERS - 1);
                }
            }
            if (room >= ROOM_TO_OTHERS) return pos;
            if (room > mostRoom) {
                mostRoom = room;
                best = pos;
            }
        }
        return best;
    }

    @Override
    boolean step() {
        if (returnsAt >= 0) {
            if (fight.tick == returnsAt - GONE_TICKS + 2) fight.arena.moveTo(boss, destination);
            if (fight.tick >= returnsAt) reappear();
            return false;
        }

        for (Shot shot : fight.shots.live) {
            if (!canTeleport() || dodgedActions.contains(shot.action) || !isAboutToHit(shot)) continue;
            vanish(shot.action);
            return false;
        }
        if (canTeleport() != isShownReady) {
            isShownReady = !isShownReady;
            int sentPhase = isShownReady ? READY : RESTING;
            int ticks = MAX_TICKS;
            if (!isShownReady) ticks = (int) Math.max(1, readyAt - fight.tick);
            sendPhase(sentPhase, bossPos(), 0, ticks);
        }
        return phaseTicks >= MAX_TICKS && finish();
    }

    private void reappear() {
        returnsAt = -1;
        setHidden(false);
        getTrainerPositions().stream().findFirst().ifPresent(boss::face);
        playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true), 0.8, 1.15);
        sendPhase(REAPPEAR, destination, boss.entity.getBbHeight(), REST_TICKS);
    }

    @Override
    void cleanUp() {
        if (returnsAt >= 0) {
            fight.arena.moveTo(boss, destination);
            setHidden(false);
        }
        returnsAt = -1;
        dodgedActions.clear();
        super.cleanUp();
    }
}
