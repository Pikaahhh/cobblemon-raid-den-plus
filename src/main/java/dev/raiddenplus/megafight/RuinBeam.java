package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class RuinBeam extends BossAct {
    static final int MOVE_TO_MIDDLE = 1;
    static final int GATHER = 2;
    static final int RISE = 3;
    static final int CHARGE = 4;
    static final int BEAM = 5;
    static final int FADE = 6;
    static final int DESCEND = 7;

    static final int STILL_TICKS = 50;
    static final int SWELL_TICKS = 10;
    private static final int[] PHASE_TICKS = {0, 30, 160, 40, 80, 200, 16, 40};

    private static final int SPEED_UP_TICKS = 10;
    private static final int TURN_WAIT_TICKS = 24;
    private static final int HIT_EVERY_TICKS = 30;
    private static final int GRACE_TICKS = 5;
    private static final int AIM_LOCKED_TICKS = 26;

    static final double FLOWER_AHEAD = 35.7;
    static final double PIVOT_HEIGHT = 9.75;
    static final double FLOWER_RADIUS = 25;
    private static final double FULL_RADIUS = 4.2;
    private static final double MIN_START_RADIUS = 1.6;
    private static final double MAX_START_RADIUS = 3.1;
    private static final double START_SPEED = 0.25;
    private static final double END_SPEED = 0.34;
    private static final double FOLLOW_SPEED = 0.4;
    private static final double FLY_HEIGHT = 16;
    private static final double BEND_DEGREES = 3;
    private static final double BEHIND_DEGREES = 75;
    private static final double TRAINER_DAMAGE = 90;
    private static final double PARTNER_DAMAGE_SCALE = 0.6;
    private static final float TURN_DEGREES = 14;

    private final double pixelSize = boss.pokemon.getForm().getBaseScale() * boss.pokemon.getScaleModifier() / 16;
    private final double startRadius = Mth.clamp(FLOWER_RADIUS * pixelSize, MIN_START_RADIUS, MAX_START_RADIUS);
    private Vec3 moveStart = Vec3.ZERO;
    private Vec3 moveEnd = Vec3.ZERO;
    private Vec3 hoverPos = Vec3.ZERO;
    private Vec3 spot = Vec3.ZERO;
    private Vec3 heading = Vec3.ZERO;
    private @Nullable Fighter target;
    private @Nullable Shot shot;
    private double speed;
    private long turnsAt;

    RuinBeam(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.LINE);
        action.damageScale = PARTNER_DAMAGE_SCALE;
        startPhase(MOVE_TO_MIDDLE);
    }

    @Override boolean isAway() { return phase >= RISE; }

    private void startPhase(int newPhase) {
        enterPhase(newPhase);
        moveStart = bossPos();
        double floorY = fight.arena.getFloorY(fight.wallCentre);
        switch (newPhase) {
            case MOVE_TO_MIDDLE -> moveEnd = new Vec3(fight.wallCentre.x, floorY, fight.wallCentre.z);
            case GATHER -> {
                fight.arena.moveTo(boss, moveEnd);
                boss.aloft = false;
                startBigMove();
                fight.phases.startDamageCheck("");
            }
            case RISE -> {
                fight.damageCheck = null;
                target = fight.turns.pickFocus();
                Vec3 targetPos = positionOf(target);
                spot = onFloor(targetPos == null ? moveStart.add(boss.forward().scale(4)) : targetPos);
                moveEnd = new Vec3(moveStart.x, floorY + FLY_HEIGHT, moveStart.z);
                fight.packets.sendBodyAnimation(boss, MegaFightAnims.RUIN);
            }
            case CHARGE -> {
                hoverPos = moveEnd;
                fight.arena.moveTo(boss, moveEnd);
                playChargeSound(move);
                playSound(boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE);
            }
            case BEAM -> {
                shot = addShot(action, spot, startRadius, 2 * PHASE_TICKS[BEAM], TRAINER_DAMAGE, HIT_EVERY_TICKS);
                shot.graceTicks = GRACE_TICKS;
                shot.hitTest = this::isInBeam;
                updateShot();
                logMove(move);
                playBlastSound();
            }
            case FADE -> stopShot();
            case DESCEND -> moveEnd = new Vec3(moveStart.x, floorY, moveStart.z);
        }
        sendPhase();
    }

    @Override
    boolean step() {
        if (target != null && positionOf(target) == null) target = fight.turns.pickFocus();
        Vec3 targetPos = positionOf(target);
        double progress = Math.min(1, phaseTicks / (double) PHASE_TICKS[phase]);
        switch (phase) {
            case MOVE_TO_MIDDLE -> {
                glide(progress, 0.6);
                if (getNearestPlayerPos() instanceof Vec3 nearestPos) boss.turnTo(nearestPos, 1);
            }
            case GATHER -> boss.stand(getNearestPlayerPos(), 0.05, fight.tick);
            case RISE -> {
                glide(progress, 0);
                if (targetPos != null) spot = onFloor(targetPos);
                faceSpot();
            }
            case CHARGE -> {
                if (targetPos != null && phaseTicks < PHASE_TICKS[CHARGE] - AIM_LOCKED_TICKS) {
                    Vec3 toTarget = onFloor(targetPos).subtract(spot);
                    spot = onFloor(spot.add(toTarget.scale(Math.min(1, FOLLOW_SPEED / Math.max(1.0E-3, toTarget.horizontalDistance())))));
                }
                hover();
            }
            case BEAM -> sweepBeam(targetPos);
            case FADE -> hover();
            case DESCEND -> glide(progress, 0);
        }

        if (phaseTicks < PHASE_TICKS[phase]) {
            if (phase >= RISE && phase <= FADE && phaseTicks % 2 == 0) sendPhase();
            return false;
        }
        if (phase < DESCEND) {
            startPhase(phase + 1);
            return false;
        }
        fight.arena.moveTo(boss, moveEnd);
        boss.aloft = false;
        return finish();
    }

    private void glide(double progress, double arcHeight) {
        double easedProgress = easeInOut(progress);
        fight.arena.moveTo(boss, moveStart.lerp(moveEnd, easedProgress).add(0, 4 * arcHeight * easedProgress * (1 - easedProgress), 0));
        boss.aloft = true;
    }

    private void hover() {
        fight.arena.moveTo(boss, hoverPos);
        boss.aloft = true;
        faceSpot();
    }

    private void faceSpot() {
        if (spot.subtract(bossPos()).horizontalDistance() < 0.5) return;
        float yaw = boss.entity.getYRot();
        boss.faceYaw(yaw + Mth.clamp(Mth.wrapDegrees(boss.yawTo(spot) - yaw), -TURN_DEGREES, TURN_DEGREES));
    }

    private void playBlastSound() {
        playSound(getFlowerPos(), MegaFightSounds.BOSS_BIG_RELEASE);
        playReleaseSound(move, getFlowerPos());
    }

    private void sweepBeam(@Nullable Vec3 targetPos) {
        if (phaseTicks == STILL_TICKS) playBlastSound();
        else if (phaseTicks > STILL_TICKS && (phaseTicks - STILL_TICKS) % 40 == 0) {
            playSound(getFlowerPos(), MegaFightSounds.getReleaseSound(move, true), 0.7f, 0.8);
        }
        if (phaseTicks > STILL_TICKS + SWELL_TICKS && targetPos != null) chase(targetPos);
        hover();
        updateShot();
    }

    private void chase(Vec3 targetPos) {
        double maxSpeed = Mth.lerp(Mth.clamp((phaseTicks - STILL_TICKS) / (double) (PHASE_TICKS[BEAM] - STILL_TICKS), 0, 1), START_SPEED,
                END_SPEED);
        double wantedSpeed = maxSpeed;
        Vec3 toTarget = horizontalOffset(spot, targetPos);
        double distance = toTarget.length();
        if (distance < 0.2) {
            wantedSpeed = 0;
        } else {
            Vec3 wantedHeading = toTarget.scale(1 / distance);
            if (heading == Vec3.ZERO) heading = wantedHeading;
            double degrees = Math.toDegrees(Mth.atan2(heading.x * wantedHeading.z - heading.z * wantedHeading.x,
                    heading.dot(wantedHeading)));
            if (Math.abs(degrees) > BEHIND_DEGREES) {
                if (turnsAt == 0) {
                    turnsAt = fight.tick + TURN_WAIT_TICKS;
                } else if (fight.tick >= turnsAt) {
                    heading = wantedHeading;
                    speed = 0;
                    turnsAt = 0;
                }
            } else {
                turnsAt = 0;
                heading = BeamAct.rotate(heading, Mth.clamp(degrees, -BEND_DEGREES, BEND_DEGREES)).normalize();
                wantedSpeed = Math.min(maxSpeed, distance);
            }
        }
        speed += Mth.clamp(wantedSpeed - speed, -maxSpeed / SPEED_UP_TICKS, maxSpeed / SPEED_UP_TICKS);
        spot = onFloor(spot.add(heading.scale(speed)));
    }

    private void updateShot() {
        shot.pos = spot.add(0, 1, 0);
        shot.radius = getRadius();
    }

    private boolean isInBeam(AABB box) {
        Vec3 direction = spot.subtract(getFlowerPos()).normalize();
        double radius = getRadius() + box.getXsize() / 2;
        for (int i = 0; i <= 4; i++) {
            Vec3 offset = new Vec3((box.minX + box.maxX) / 2, Mth.lerp(i / 4.0, box.minY, box.maxY), (box.minZ + box.maxZ) / 2)
                    .subtract(spot);
            if (offset.subtract(direction.scale(offset.dot(direction))).length() <= radius) return true;
        }
        return false;
    }

    private Vec3 onFloor(Vec3 pos) {
        Vec3 inside = fight.arena.keepInArena(pos, 0.5);
        return new Vec3(inside.x, fight.arena.getFloorY(inside), inside.z);
    }

    private double getRadius() {
        if (phase < BEAM) return startRadius;
        if (phase > BEAM) return FULL_RADIUS;
        return Mth.lerp(Mth.clamp((phaseTicks - STILL_TICKS) / (double) SWELL_TICKS, 0, 1), startRadius,
                FULL_RADIUS);
    }

    private Vec3 getFlowerPos() {
        Vec3 pivot = bossPos().add(0, PIVOT_HEIGHT * pixelSize, 0);
        return pivot.add(spot.subtract(pivot).normalize().scale(FLOWER_AHEAD * pixelSize));
    }

    private @Nullable Vec3 getNearestPlayerPos() {
        return fight.getPlayers().stream().map(ServerPlayer::position)
                .reduce((a, b) -> b.distanceToSqr(bossPos()) < a.distanceToSqr(bossPos()) ? b : a).orElse(null);
    }

    private void stopShot() {
        endShot(shot);
        shot = null;
    }

    @Override
    void cleanUp() {
        stopShot();
        enterPhase(OFF);
        sendPhase();
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != CHARGE) return List.of();
        return List.of(createRingMark(action.id * 8 + MegaFightNet.MARK_RING, spot, spot.y, startRadius, phaseTicks, PHASE_TICKS[CHARGE]));
    }

    private void sendPhase() {
        Vec3 flowerPos = phase < RISE ? bossPos().add(0, boss.entity.getBbHeight(), 0) : getFlowerPos();
        Vec3 floorPos = spot;
        if (phase < RISE) floorPos = new Vec3(flowerPos.x, fight.arena.getFloorY(flowerPos), flowerPos.z);
        // Tells everyone where the beam is. The phase gets sent as the target and y is the floor's real height
        fight.packets.sendEffect(MegaFightNet.FX_RUIN, action, phase, flowerPos,
                new Vec3(floorPos.x - flowerPos.x, floorPos.y, floorPos.z - flowerPos.z), getRadius(), PHASE_TICKS[phase], 0, 0);
    }
}
