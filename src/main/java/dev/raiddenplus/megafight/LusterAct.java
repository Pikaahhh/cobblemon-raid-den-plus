package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class LusterAct extends BossAct {
    static final int RISE = 1;
    static final int GATHER = 2;
    static final int PURGE = 3;
    static final int RETURN = 4;

    static final int RING = 8;
    static final int RING_WARNING_TICKS = 24;
    private static final int RISE_TICKS = 30;
    private static final int GATHER_TICKS = 130;
    private static final int RETURN_TICKS = 30;
    private static final int BURST_TICKS = 12;
    private static final int GRACE_TICKS = 3;

    static final double RING_THICKNESS = 1.5;
    static final double RING_SPEED = 0.45;
    static final double RING_START_RADIUS = 1.5;

    static final double GAP_DEGREES = 18;
    static final double SECTOR_DEGREES = 45;
    private static final double RING_HEIGHT = 1.4;
    private static final double TRAINER_DAMAGE = 35;
    private static final double PARTNER_DAMAGE_SCALE = 0.45;
    private static final double GATHER_HEIGHT = 1.4;
    private static final double PURGE_HEIGHT = 5;
    private static final double EDGE_MARGIN = 1.5;

    private record Ring(long startTick, double gapAngle, Shot shot) {}

    private final int ringCount;
    private final int ticksBetweenRings;
    private final int orbitDirection;
    private final double orbitSpeed;
    private final double floorY = fight.arena.getFloorY(fight.wallCentre);
    private final List<Ring> rings = new ArrayList<>();

    private Vec3 glideStart = bossPos();
    private Vec3 glideEnd;
    private Vec3 burstPos = Vec3.ZERO;
    private double orbitAngle;
    private double lastGapAngle;
    private int ringsSent;

    static BossActs.Maker createMaker(int ringCount, int ticksBetweenRings, double orbitSpeed) {
        return (fight, move) -> new LusterAct(fight, move, ringCount, ticksBetweenRings, orbitSpeed);
    }

    private LusterAct(MegaFight fight, ZaMoves.Move move, int ringCount, int ticksBetweenRings, double orbitSpeed) {
        super(fight, move, MoveAction.Placement.AROUND_USER);
        this.ringCount = ringCount;
        this.ticksBetweenRings = ticksBetweenRings;
        this.orbitSpeed = orbitSpeed;
        action.damageScale = PARTNER_DAMAGE_SCALE;
        orbitDirection = fight.random.nextBoolean() ? 1 : -1;
        Vec3 offset = glideStart.subtract(fight.wallCentre);
        if (offset.horizontalDistance() < 0.5) orbitAngle = fight.random.nextDouble() * 2 * Math.PI;
        else orbitAngle = Math.atan2(offset.z, offset.x);
        glideEnd = getOrbitPos(GATHER_HEIGHT);
        startPhase(RISE);
    }

    private double getOrbitRadius() { return fight.wallRadius - boss.halfWidth() - EDGE_MARGIN; }

    private int getRingTravelTicks() {
        return (int) Math.ceil((fight.wallRadius + getOrbitRadius() - RING_START_RADIUS) / RING_SPEED);
    }

    private Vec3 getOrbitPos(double height) {
        return new Vec3(fight.wallCentre.x + Math.cos(orbitAngle) * getOrbitRadius(), floorY + height,
                fight.wallCentre.z + Math.sin(orbitAngle) * getOrbitRadius());
    }

    private void startPhase(int newPhase) {
        switch (newPhase) {
            case GATHER -> {
                fight.turns.onBigMoveStart();
                fight.packets.sendPose(boss, "lusterpurge_gather", -1);
                fight.phases.startDamageCheck("");
                playChargeSound(move);
            }
            case PURGE -> {
                fight.damageCheck = null;
                glideStart = bossPos();
                glideEnd = getOrbitPos(PURGE_HEIGHT);
                burstPos = new Vec3(glideStart.x, floorY, glideStart.z);
                fight.packets.sendPose(boss, "lusterpurge_burst", MegaFightAnims.RELEASE_SPECIAL);
                logMove(move);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE);
                playReleaseSound(move);
            }
            case RETURN -> {
                fight.packets.sendPose(boss, "", -1);
                glideStart = bossPos();
                glideEnd = fight.arena.keepInArena(glideStart, boss.halfWidth());
            }
        }
        beginPhase(newPhase, bossPos(), boss.halfWidth(), getPhaseTicks(newPhase));
    }

    private int getPhaseTicks(int ofPhase) {
        return switch (ofPhase) {
            case RISE -> RISE_TICKS;
            case GATHER -> GATHER_TICKS;
            case PURGE -> BURST_TICKS + RING_WARNING_TICKS + (ringCount - 1) * ticksBetweenRings + getRingTravelTicks() + 4;
            default -> RETURN_TICKS;
        };
    }

    @Override
    boolean step() {
        switch (phase) {
            case GATHER -> {
                double speed = orbitSpeed * Mth.clamp(Math.min(phaseTicks, GATHER_TICKS - phaseTicks) / 15.0, 0, 1);
                orbitAngle += orbitDirection * speed / getOrbitRadius();
                fight.arena.moveTo(boss, getOrbitPos(GATHER_HEIGHT));
                boss.aloft = true;
                faceTowards(fight.wallCentre);
            }
            case PURGE -> {
                glide(easeInOut(phaseTicks / 20.0));
                updateRings();
            }
            default -> glide(easeInOut(phaseTicks / (double) getPhaseTicks(phase)));
        }

        if (phaseTicks < getPhaseTicks(phase)) return false;
        if (phase == RETURN) return finish();

        startPhase(phase + 1);
        return false;
    }

    private void glide(double progress) {
        fight.arena.moveTo(boss, glideStart.lerp(glideEnd, progress));
        boss.aloft = true;
        faceTowards(phase == RISE && progress < 0.7 ? glideEnd : fight.wallCentre);
    }

    private void faceTowards(Vec3 pos) {
        if (pos.subtract(bossPos()).horizontalDistance() > 0.5) boss.turnTo(pos, 3);
    }

    private void updateRings() {
        if (ringsSent < ringCount && phaseTicks == BURST_TICKS + ringsSent * ticksBetweenRings) {
            if (ringsSent++ == 0) lastGapAngle = fight.random.nextDouble() * SECTOR_DEGREES;
            else lastGapAngle = lastGapAngle + SECTOR_DEGREES / 2 + (fight.random.nextDouble() - 0.5) * 10;
            sendRing(lastGapAngle);
        }
        for (Ring ring : rings) ring.shot.radius = getRadius(ring);
    }

    private void sendRing(double gapAngle) {
        Shot shot = addShot(action, burstPos.add(0, 0.5, 0), RING_START_RADIUS, RING_WARNING_TICKS + getRingTravelTicks(), TRAINER_DAMAGE,
                HIT_ONCE_TICKS);
        shot.startsAt += RING_WARNING_TICKS;
        shot.quiet = true;
        shot.graceTicks = GRACE_TICKS;
        Ring ring = new Ring(shot.startsAt, gapAngle, shot);
        shot.hitTest = box -> {
            if (box.minY > burstPos.y + RING_HEIGHT) return false;
            Vec3 offset = bottomCentre(box).subtract(burstPos);
            return isTouchingRing(Math.hypot(offset.x, offset.z), Math.toDegrees(Math.atan2(offset.z, offset.x)), halfWidthOf(box),
                    getRadius(ring), gapAngle);
        };
        rings.add(ring);
        playSound(burstPos, MegaFightSounds.getChargeSound(move, false), 0.5, 1.1);
        sendPhase(RING, burstPos, new Vec3(orbitDirection, 0, 0), RING_START_RADIUS, RING_WARNING_TICKS, ringsSent, gapAngle);
    }

    private double getRadius(Ring ring) {
        return Math.max(RING_START_RADIUS, RING_START_RADIUS + (fight.tick - ring.startTick) * RING_SPEED);
    }

    static boolean isTouchingRing(double distance, double angle, double halfWidth, double radius, double gapAngle) {
        return Math.abs(distance - radius) <= RING_THICKNESS / 2 + halfWidth && !isInGap(angle, gapAngle);
    }

    static boolean isInGap(double angle, double gapAngle) {
        return Math.abs(Mth.positiveModulo(angle - gapAngle + SECTOR_DEGREES / 2, SECTOR_DEGREES) - SECTOR_DEGREES / 2) <= GAP_DEGREES / 2;
    }

    @Override
    void cleanUp() {
        for (Ring ring : rings) endShot(ring.shot);
        rings.clear();
        if (phase == GATHER || phase == PURGE) fight.packets.sendPose(boss, "", -1);
        ActsShot.landBoss(fight, boss);
        sendOff();
    }
}
