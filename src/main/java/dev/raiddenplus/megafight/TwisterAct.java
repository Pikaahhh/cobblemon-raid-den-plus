package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

final class TwisterAct extends BossAct {
    static final int WARNING = 1;
    static final int ACTIVE = 2;
    static final int GONE = 3;

    static final int WARNING_TICKS = 40;
    private static final int ACTIVE_TICKS = 400;
    private static final int WHIRLWIND_COUNT = 9;

    private static final int OUTWARD_TICKS = 50;
    private static final int HIT_EVERY_TICKS = 30;
    private static final int SYNC_INTERVAL = 4;

    static final double RADIUS = 1.6;
    static final double MOVE_SPEED = 0.16;
    private static final double MAX_TURN_DEGREES = 5;
    private static final double MIN_GAP = 6;
    private static final double GAP_TO_BOSS = 2.4;
    private static final double TRAINER_DAMAGE = 30;
    private static final double PARTNER_DAMAGE_SCALE = 0.7;

    private static final class Wind {
        Vec3 pos;
        double angle;
        double wantedAngle;
        long nextTurnAt;
        Shot shot;
    }

    private final List<Wind> winds = new ArrayList<>();

    TwisterAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = PARTNER_DAMAGE_SCALE;
        phase = WARNING;
        int count = WHIRLWIND_COUNT + (fight.getPlayers().size() > 1 ? 1 : 0);
        double startAngle = fight.random.nextDouble() * 360;
        for (int i = 0; i < count; i++) {
            Wind wind = new Wind();
            wind.angle = wind.wantedAngle = startAngle + 360.0 * i / count;
            wind.pos = onFloor(fight.arena.keepInArena(bossPos()
                    .add(directionFromAngle(Math.toRadians(wind.angle)).scale(boss.halfWidth() + GAP_TO_BOSS)), RADIUS));
            winds.add(wind);
        }

        if (boss.action == null) {
            fight.phases.bossRoar();
            fight.packets.sendPose(boss, "twister", -1);
        } else {
            boss.entity.cry();
        }

        logMove(move);
        for (int i = 0; i < winds.size(); i++) {
            Vec3 pos = winds.get(i).pos;
            sendPhase(WARNING, pos, Vec3.ZERO, RADIUS, WARNING_TICKS, i, 0);
            playSound(pos, MegaFightSounds.getChargeSound(move, true), 0.5, 0.9);
        }
    }

    private Vec3 onFloor(Vec3 pos) { return new Vec3(pos.x, fight.arena.getFloorY(fight.wallCentre), pos.z); }

    @Override
    boolean step() {
        if (phase == WARNING) {
            if (phaseTicks < WARNING_TICKS) return winds.isEmpty();
            enterPhase(ACTIVE);
            for (Wind wind : winds) {
                wind.shot = addShot(action, wind.pos.add(0, 1, 0), RADIUS, ACTIVE_TICKS + 20, TRAINER_DAMAGE, HIT_EVERY_TICKS);
                wind.shot.quiet = true;
                playSound(wind.pos, MegaFightSounds.getReleaseSound(move, true), 0.5, 1);
            }
        }

        for (int i = 0; i < winds.size(); i++) {
            Wind wind = winds.get(i);
            wander(wind);
            wind.shot.pos = wind.pos.add(0, 1, 0);
            if (phaseTicks % SYNC_INTERVAL == 0) {
                sendPhase(ACTIVE, wind.pos.add(getMovement(wind).scale(SYNC_INTERVAL)), getMovement(wind), RADIUS,
                        ACTIVE_TICKS - phaseTicks, i, 0);
            }
        }
        return phaseTicks >= ACTIVE_TICKS && finish();
    }

    private static Vec3 getMovement(Wind wind) {
        return directionFromAngle(Math.toRadians(wind.angle)).scale(MOVE_SPEED);
    }

    private void wander(Wind wind) {
        if (wind.nextTurnAt == 0) wind.nextTurnAt = fight.tick + OUTWARD_TICKS;
        if (fight.tick >= wind.nextTurnAt) {
            wind.nextTurnAt = fight.tick + 50 + fight.random.nextInt(50);
            wind.wantedAngle = wind.angle + (fight.random.nextDouble() - 0.5) * 200;
        }

        double pushX = 0, pushZ = 0;
        Vec3 fromCentre = wind.pos.subtract(fight.wallCentre);
        double centreDistance = fromCentre.horizontalDistance();
        double maxDistance = fight.wallRadius - RADIUS - 1;
        if (centreDistance > maxDistance - 3) {
            pushX -= fromCentre.x / centreDistance * (centreDistance - maxDistance + 3);
            pushZ -= fromCentre.z / centreDistance * (centreDistance - maxDistance + 3);
        }

        for (Wind other : winds) {
            double gap;
            if (other == wind || phaseTicks < OUTWARD_TICKS) gap = MIN_GAP;
            else gap = horizontalDistance(other.pos, wind.pos);
            if (gap >= MIN_GAP) continue;
            pushX += (wind.pos.x - other.pos.x) / Math.max(0.1, gap) * (MIN_GAP - gap) * 0.5;
            pushZ += (wind.pos.z - other.pos.z) / Math.max(0.1, gap) * (MIN_GAP - gap) * 0.5;
        }

        if (pushX != 0 || pushZ != 0) wind.wantedAngle = Math.toDegrees(Math.atan2(pushZ, pushX));
        wind.angle += Mth.clamp(Mth.wrapDegrees(wind.wantedAngle - wind.angle), -MAX_TURN_DEGREES, MAX_TURN_DEGREES);
        Vec3 nextPos = wind.pos.add(getMovement(wind));
        if (nextPos.subtract(fight.wallCentre).horizontalDistance() > maxDistance) {
            nextPos = fight.wallCentre.add(horizontalOffset(fight.wallCentre, nextPos).normalize().scale(maxDistance));
        }
        wind.pos = new Vec3(nextPos.x, wind.pos.y, nextPos.z);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != WARNING) return List.of();
        return IntStream.range(0, winds.size()).mapToObj(i -> createRingMark(-(action.id * 64 + i), winds.get(i).pos, winds.get(i).pos.y,
                RADIUS, phaseTicks, WARNING_TICKS)).toList();
    }

    @Override
    void cleanUp() {
        for (int i = 0; i < winds.size(); i++) {
            endShot(winds.get(i).shot);
            sendPhase(GONE, winds.get(i).pos, Vec3.ZERO, RADIUS, 0, i, 0);
        }
        winds.clear();
        phase = OFF;
    }
}
