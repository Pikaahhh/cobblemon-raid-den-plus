package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class DigAct extends LeapAct {
    static final int DOWN = 1;
    static final int FOLLOW = 2;
    static final int STOP = 3;
    static final int UP = 4;
    static final int STAND = 5;

    static final int DIG_COUNT = 3;
    static final int SINK_TICKS = 18;
    static final int MIN_FOLLOW_TICKS = 26;
    static final int MAX_FOLLOW_TICKS = 90;
    static final int STOP_TICKS = 18;
    static final int RISE_TICKS = 14;
    static final int STAND_TICKS = 26;
    static final int HIT_DELAY_TICKS = 2;
    static final int HIT_TICKS = 4;

    private static final int UNDERGROUND_TICK = 9;
    private static final int SPEED_UP_TICKS = 8;
    private static final int SURFACE_TICKS = 6;
    private static final int DUST_EVERY_TICKS = 3;

    static final double FAR_FOLLOW_SPEED = 0.5;
    static final double FOLLOW_SPEED = 0.36;
    static final double CAUGHT_DISTANCE = 0.5;
    static final double RADIUS = 6;
    static final double TRAINER_DAMAGE = 40;
    private static final double HOLE_RADIUS = 3;
    private static final double PARTNER_DAMAGE_SCALE = 1.1;
    private static final double SURFACE_HEIGHT = 1.8;
    private static final double LANDING_GAP = 4;
    private static final double JUMP_ARC_HEIGHT = 1.6;

    private final double depth;
    private @Nullable Vec3 landingSpot;
    private int digsDone;

    DigAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        double[] size = ZaBosses.getSize(ZaBosses.getSizeKey(boss.pokemon));
        depth = 1.2 + (size == null ? BossMaker.DRAWN_HEIGHT_PER_HITBOX * boss.entity.getBbHeight()
                : Math.max(BossMaker.MIN_BOSS_METRES, size[1]) * BossMaker.BLOCKS_PER_METRE);
        startPhase(DOWN);
    }

    @Override boolean isAway() {
        return phase == FOLLOW || phase == STOP || phase == DOWN && phaseTicks >= UNDERGROUND_TICK;
    }

    @Override
    void onPhaseStart() {
        switch (phase) {
            case DOWN -> {
                strikePos = onFloor(phaseStartPos);
                boss.stopSlide();
                boss.entity.noPhysics = true;
                if (digsDone == 0) logMove(move);
                fight.packets.sendPose(boss, "dig", MegaFightAnims.RELEASE_PHYSICAL);
                showCharge(true, -1, strikePos, HOLE_RADIUS, 1);
                showBurst(true, strikePos, HOLE_RADIUS, SINK_TICKS);
                playChargeSound(move);
                sendPhase(DOWN, strikePos, Vec3.ZERO, HOLE_RADIUS, SINK_TICKS, FLAG_STILL, 0);
            }
            case FOLLOW -> {
                target = fight.turns.pickFocus();
                sendPhase(FOLLOW, strikePos, Vec3.ZERO, RADIUS, MAX_FOLLOW_TICKS, FLAG_STILL, 0);
            }
            case STOP -> {
                showCharge(false, -1, strikePos, RADIUS, STOP_TICKS);
                playChargeSound(move);
                sendPhase(STOP, strikePos, Vec3.ZERO, RADIUS, STOP_TICKS, FLAG_STILL, 0);
            }
            case UP -> {
                landingSpot = null;
                addStrike(strikePos, RADIUS, TRAINER_DAMAGE, HIT_DELAY_TICKS, HIT_TICKS, 0);
                fight.packets.sendPose(boss, "dig_up", MegaActs.CLOSE, HIT_DELAY_TICKS + 2);
                showBurst(false, strikePos, RADIUS, 8);
                playReleaseSound(move, strikePos);
                sendPhase(UP, strikePos, Vec3.ZERO, RADIUS, RISE_TICKS, FLAG_STILL, 0);
            }
            default -> {
                digsDone++;
                boss.entity.noPhysics = false;
                if (landingSpot != null) strikePos = landingSpot;
                landAt(strikePos);
                sendPhase(STAND, strikePos, RADIUS, STAND_TICKS);
            }
        }
    }

    @Override
    boolean step() {
        switch (phase) {
            case DOWN -> {
                sink(depth * Math.pow(phaseTicks / (double) SINK_TICKS, 1.5));
                if (phaseTicks >= SINK_TICKS) startPhase(FOLLOW);
            }
            case FOLLOW -> {
                Vec3 targetPos = findTargetFloorPos();
                if (targetPos != null) {
                    strikePos = stepTowards(strikePos, targetPos,
                            (horizontalDistance(strikePos, targetPos) > 4 ? FAR_FOLLOW_SPEED : FOLLOW_SPEED) * Math.min(1,
                            phaseTicks / (double) SPEED_UP_TICKS));
                }
                sink(depth);
                boss.turnTo(targetPos == null ? strikePos : targetPos, 4);
                if (phaseTicks % DUST_EVERY_TICKS == 1) showPuff(strikePos);
                if (phaseTicks % 12 == 6) playReleaseSound(move, strikePos);
                if (targetPos == null || phaseTicks >= MAX_FOLLOW_TICKS
                        || phaseTicks >= MIN_FOLLOW_TICKS && horizontalDistance(strikePos, targetPos) < CAUGHT_DISTANCE) {
                    startPhase(STOP);
                }
            }
            case STOP -> {
                sink(depth);
                if (phaseTicks >= STOP_TICKS) startPhase(UP);
            }
            case UP -> {
                riseUp();
                if (phaseTicks >= RISE_TICKS) startPhase(STAND);
            }
            default -> {
                standFacing(findTargetPos());
                if (phaseTicks < STAND_TICKS) return false;
                if (digsDone >= DIG_COUNT || findTargetPos() == null) return finish();
                startPhase(DOWN);
            }
        }
        return false;
    }

    private void riseUp() {
        if (phaseTicks <= SURFACE_TICKS) {
            double underground = 1 - phaseTicks / (double) SURFACE_TICKS;
            sink((depth + SURFACE_HEIGHT) * underground * underground - SURFACE_HEIGHT);
            return;
        }

        if (landingSpot == null) {
            if (findTargetPos() instanceof Vec3 trainerPos) {
                landingSpot = findSpotAwayFrom(trainerPos, getFrontLength() + LANDING_GAP);
            } else {
                landingSpot = strikePos;
            }
        }

        double landing = Mth.clamp((phaseTicks - SURFACE_TICKS) / (double) (RISE_TICKS - SURFACE_TICKS), 0, 1);
        Vec3 pos = strikePos.lerp(landingSpot, landing);
        fight.arena.moveTo(boss, new Vec3(pos.x, pos.y + SURFACE_HEIGHT * (1 - landing * landing)
                + JUMP_ARC_HEIGHT * 4 * landing * (1 - landing), pos.z));
        if (findTargetPos() instanceof Vec3 trainerPos) boss.turnTo(trainerPos, 4);
    }

    private void sink(double sinkDepth) { fight.arena.moveTo(boss, strikePos.add(0, -sinkDepth, 0)); }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase == FOLLOW || phase == STOP) {
            return List.of(createRingMark(strikePos, RADIUS, phaseTicks, phase == STOP ? STOP_TICKS + HIT_DELAY_TICKS : 0));
        }
        return List.of();
    }
}
