package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class FakeOutAct extends LeapAct {
    static final int READY = 1;
    static final int RUN_IN = 2;
    static final int RAISE = 3;
    static final int REAL_CLAP = 4;
    static final int FAKE_CLAP = 5;
    static final int AFTER_CLAP = 6;
    static final int BLOW = 7;
    static final int REST = 8;

    static final int ATTEMPTS = 5;
    static final int MIN_REAL_CLAPS = 2;
    static final int MAX_REAL_CLAPS = 3;

    static final int READY_TICKS = 26;
    static final int MIN_RUN_TICKS = 5;
    static final int MAX_RUN_TICKS = 40;
    static final int RAISE_TICKS = 8;
    static final int CLAP_WARNING_TICKS = 13;
    static final int CLAP_LOCKED_TICKS = 6;
    static final int FAKE_TICKS = 5;
    static final int AFTER_CLAP_TICKS = 12;
    static final int REST_TICKS = 36;
    static final int BLOW_WARNING_TICKS = 24;
    static final int BLOW_LOCKED_TICKS = 12;
    static final int HELD_TICKS = 27;
    private static final int REST_POSE_DELAY = 8;

    static final double CLAP_RADIUS = 2.2;
    static final double BLOW_RADIUS = 2.0;
    static final double CLAP_DAMAGE = 18;
    static final double BLOW_DAMAGE = 40;
    static final double MIN_HP_LEFT = 5;
    static final double RUN_SPEED = 0.95;
    static final double FOLLOW_SPEED = 0.34;
    static final double BACK_OFF_DISTANCE = 3.2;
    private static final double PARTNER_DAMAGE_SCALE = 1.0;
    private static final double ARM_REACH = 1.1;

    private final List<Boolean> realClaps = new ArrayList<>();
    private int attempt = -1;
    private @Nullable Fighter caughtFighter;

    FakeOutAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        int realCount = MIN_REAL_CLAPS + fight.random.nextInt(MAX_REAL_CLAPS - MIN_REAL_CLAPS + 1);
        for (int i = 0; i < ATTEMPTS; i++) realClaps.add(i < realCount);
        Collections.shuffle(realClaps, new Random(fight.random.nextLong()));
        startPhase(READY);
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.phases.bossRoar();
                logMove(move);
                playPose("ready", -1, 0, true);
            }
            case RUN_IN -> {
                attempt++;
                playPose("run", -1, 0, true);
            }
            case RAISE -> {
                playPose("raise", -1, 0, true);
                playSound(boss.centre(), MegaFightSounds.getReleaseSound(move, true));
            }
            case REAL_CLAP -> {
                showCharge(true, targetId(), strikePos, CLAP_RADIUS, CLAP_WARNING_TICKS);
                playChargeSound(move);
                playPose("clap", MegaActs.packLook(MegaActs.CLOSE, 0), CLAP_WARNING_TICKS, false);
            }
            case FAKE_CLAP -> playPose("feint", -1, 0, true);
            case AFTER_CLAP -> clap();
            case BLOW -> {
                showCharge(true, -1, strikePos, BLOW_RADIUS, BLOW_WARNING_TICKS);
                playChargeSound(move);
                playPose("blow", MegaActs.packLook(MegaActs.CLOSE, 0), BLOW_WARNING_TICKS, false);
            }
            default -> {
                if (caughtFighter == null) playPose("rest", -1, 0, true);
            }
        }
        sendPhase(phase, phaseStartPos, CLAP_RADIUS, 0);
    }

    @Override
    boolean step() {
        Vec3 pos = findTargetFloorPos();
        switch (phase) {
            case READY -> {
                standFacing(pos);
                if (phaseTicks >= READY_TICKS) startPhase(pos == null ? REST : RUN_IN);
            }
            case RUN_IN -> {
                if (pos == null) {
                    startPhase(REST);
                    return false;
                }
                closeIn(pos, RUN_SPEED);
                if (phaseTicks >= MAX_RUN_TICKS || phaseTicks >= MIN_RUN_TICKS
                        && horizontalDistance(bossPos(), pos) < clapDistance() + 0.8) {
                    strikePos = pos;
                    startPhase(RAISE);
                }
            }
            case RAISE -> {
                if (pos != null) {
                    strikePos = pos;
                    closeIn(pos, FOLLOW_SPEED);
                }
                if (phaseTicks >= RAISE_TICKS) startPhase(realClaps.get(attempt) ? REAL_CLAP : FAKE_CLAP);
            }
            case REAL_CLAP -> {
                if (pos != null && phaseTicks <= CLAP_WARNING_TICKS - CLAP_LOCKED_TICKS) strikePos = pos;
                closeIn(strikePos, FOLLOW_SPEED);
                if (phaseTicks >= CLAP_WARNING_TICKS) startPhase(AFTER_CLAP);
            }
            case FAKE_CLAP -> {
                Vec3 awayFromTarget;
                if (phaseStartPos.distanceToSqr(strikePos) < 0.01) awayFromTarget = boss.forward().scale(-1);
                else awayFromTarget = horizontalOffset(strikePos, phaseStartPos).normalize();
                walkTo(fight.arena.keepInArena(phaseStartPos.add(awayFromTarget.scale(BACK_OFF_DISTANCE
                        * easeInOut(phaseTicks / (double) FAKE_TICKS))), boss.halfWidth()));
                boss.turnTo(strikePos, 3);
                if (phaseTicks >= FAKE_TICKS) startNextAttempt();
            }
            case AFTER_CLAP -> {
                standFacing(pos);
                if (caughtFighter != null) {
                    if (findTargetFloorPos() instanceof Vec3 caughtPos) strikePos = caughtPos;
                    startPhase(BLOW);
                } else if (phaseTicks >= AFTER_CLAP_TICKS) startNextAttempt();
            }
            case BLOW -> {
                if (positionOf(caughtFighter) instanceof Vec3 caughtPos && phaseTicks < BLOW_WARNING_TICKS - BLOW_LOCKED_TICKS) {
                    strikePos = onFloor(caughtPos);
                }
                closeIn(strikePos, FOLLOW_SPEED);
                if (phaseTicks < BLOW_WARNING_TICKS) return false;
                hitTrainers(strikePos, BLOW_RADIUS, BLOW_DAMAGE);
                startPhase(REST);
            }
            default -> {
                standFacing(pos);
                if (caughtFighter != null && phaseTicks == REST_POSE_DELAY) playPose("rest", -1, 0, true);
            }
        }
        return phase == REST && phaseTicks >= REST_TICKS && finish();
    }

    private void startNextAttempt() {
        startPhase(attempt + 1 < ATTEMPTS && findTargetPos() != null ? RUN_IN : REST);
    }

    private void clap() {
        for (Fighter fighter : hitTrainers(strikePos, CLAP_RADIUS, CLAP_DAMAGE)) {
            fighter.ailments.hold(TrainerStatuses.HELD, fight.getPlayer(fighter), fight.tick, HELD_TICKS);
            if (caughtFighter == null || fighter == target) caughtFighter = fighter;
        }
        if (caughtFighter != null) target = caughtFighter;
    }

    private List<Fighter> hitTrainers(Vec3 pos, double radius, double damage) {
        addStrike(pos, radius, damage, 0, 2, 0);
        List<Fighter> hit = new ArrayList<>();
        for (Fighter fighter : List.copyOf(fight.fighters.values())) {
            // The damage happens down here so the strike has to skip everyone
            action.trainersHit.add(fighter.id);
            ServerPlayer player = fight.trainers.getTrainerPos(fighter) == null ? null : fight.getPlayer(fighter);
            if (player == null || fight.tick <= fighter.invulnerableUntil || fighter.isInvulnerable(fight.tick)
                    || distanceToPath(pos, pos, player.getBoundingBox()) > radius || Math.abs(player.getY() - pos.y) > 3) {
                continue;
            }
            fight.trainers.hurtTrainer(fighter, action,
                    Math.max(fighter.trainerHp * 0.02, Math.min(damage, fighter.trainerHp - MIN_HP_LEFT)), bossPos(), false, 1);
            hit.add(fighter);
        }

        showBurst(true, pos, radius, 6);
        playReleaseSound(move, pos);
        return hit;
    }

    private double clapDistance() { return boss.halfWidth() + ARM_REACH; }

    private void closeIn(Vec3 pos, double maxStep) {
        Vec3 goal = pos.add(directionOr(horizontalOffset(pos, bossPos()), 0.01, boss.forward().scale(-1)).scale(clapDistance()));
        if (horizontalDistance(bossPos(), goal) > 0.05) {
            walkTo(fight.arena.keepInArena(stepTowards(bossPos(), goal, maxStep), boss.halfWidth()));
        }
        boss.turnTo(pos, 3);
    }

    private void walkTo(Vec3 pos) {
        landAt(pos);
        setMovingPose(PoseType.WALK);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        return switch (phase) {
            case RAISE -> List.of(createRingMark(strikePos, CLAP_RADIUS, 0, 0));
            case REAL_CLAP -> List.of(createRingMark(strikePos, CLAP_RADIUS, phaseTicks, CLAP_WARNING_TICKS));
            case BLOW -> List.of(createRingMark(strikePos, BLOW_RADIUS, phaseTicks, BLOW_WARNING_TICKS));
            default -> List.of();
        };
    }
}
