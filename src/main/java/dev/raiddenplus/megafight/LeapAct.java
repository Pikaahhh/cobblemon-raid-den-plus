package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

abstract class LeapAct extends BossAct {
    static final int FLAG_STILL = 1;
    static final int FLAG_GROUND = 2;
    static final int SEEN_TICKS_AGO = 3;
    private static final int GRACE_TICKS = 1;
    private static final double SWEEP_HEIGHT = 3.5;
    private static final double PUFF_RADIUS = 1;

    @Nullable
    Fighter target;
    Vec3 phaseStartPos = Vec3.ZERO;
    Vec3 goalPos = Vec3.ZERO;
    Vec3 strikePos = Vec3.ZERO;
    Vec3 dashDirection = Vec3.ZERO;
    double dashLength;
    double dashedDistance;
    @Nullable
    Shot shot;
    private final List<Shot> thrownShots = new ArrayList<>();
    private final Vec3[] pastPositions = new Vec3[SEEN_TICKS_AGO + 2];
    private int hitCount;
    private boolean isPoseHeld;

    LeapAct(MegaFight fight, ZaMoves.Move move, double partnerDamageScale) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = partnerDamageScale;
        target = fight.turns.pickFocus();
    }

    abstract void onPhaseStart();

    final void startPhase(int newPhase) {
        enterPhase(newPhase);
        phaseStartPos = bossPos();
        onPhaseStart();
    }

    @Override
    void cleanUp() {
        stopShot();
        thrownShots.forEach(BossAct::endShot);
        thrownShots.clear();
        setHidden(false);
        boss.entity.noPhysics = false;
        fight.arena.moveTo(boss, fight.arena.keepInArena(bossPos(), boss.halfWidth()));
        boss.aloft = false;
        if (isPoseHeld) playPose("", -1, 0, false);
        sendOff();
    }

    @Nullable
    Vec3 findTargetPos() {
        if (positionOf(target) instanceof Vec3 pos) return pos;
        target = fight.turns.pickFocus();
        return positionOf(target);
    }

    int targetId() {
        ServerPlayer player = target == null ? null : fight.getPlayer(target);
        if (player == null) return -1;
        return player.getId();
    }

    @Nullable
    Vec3 findTargetFloorPos() {
        Vec3 pos = findTargetPos();
        if (pos == null) return null;
        return onFloor(pos);
    }

    Vec3 onFloor(Vec3 pos) { return fight.arena.keepInArena(pos, 0.5); }

    double limitToArena(Vec3 pos, Vec3 direction, double maxLength) {
        return Mth.clamp(horizontalDistance(pos, findArenaEdge(onFloor(pos), direction)) - 0.5, 0.5, maxLength);
    }

    Vec3 stepTowards(Vec3 pos, Vec3 goal, double maxDistance) {
        Vec3 offset = horizontalOffset(pos, goal);
        double distance = offset.length();
        return onFloor(distance <= maxDistance ? goal : pos.add(offset.scale(maxDistance / distance)));
    }

    final boolean walkIntoRange(@Nullable Vec3 targetPos, double distance, int maxTicks) {
        if (targetPos == null || phaseTicks >= maxTicks) return true;
        boolean hasArrived = walkTo(findSpotAwayFrom(targetPos, getFrontLength() + distance), targetPos, 0.34);
        if (hasArrived) boss.stand(null, 0.1, fight.tick);
        boss.turnTo(targetPos, 1.6f);
        return hasArrived && boss.angleTo(targetPos) < 15;
    }

    void aimDash(Vec3 startPos, @Nullable Vec3 targetPos, double defaultDistance) {
        strikePos = onFloor(targetPos == null ? startPos.add(boss.forward().scale(defaultDistance)) : targetPos);
        Vec3 offset = horizontalOffset(startPos, strikePos);
        dashLength = offset.length();
        dashDirection = dashLength < 0.1 ? boss.forward() : offset.scale(1 / dashLength);
    }

    Vec3 advanceDash(double speed, int easeInTicks) {
        dashedDistance = Math.min(dashLength, dashedDistance + speed * Math.min(1, phaseTicks / (double) easeInTicks));
        return phaseStartPos.add(dashDirection.scale(dashedDistance));
    }

    void flyOver(Vec3 pos, double height) {
        flyTo(new Vec3(pos.x, fight.arena.getFloorY(pos) + height, pos.z));
    }

    void descend(double startHeight, int ticks) {
        double progress = easeInOut(phaseTicks / (double) ticks);
        if (progress < 1) {
            flyOver(phaseStartPos, startHeight * (1 - progress));
            return;
        }
        if (phaseTicks == ticks) landAt(phaseStartPos);
        standFacing(findTargetPos());
    }

    void flyTo(Vec3 pos) { moveTo(pos, PoseType.FLY); }

    void moveTo(Vec3 pos, PoseType pose) {
        fight.arena.moveTo(boss, pos);
        boss.aloft = true;
        setMovingPose(pose);
    }

    void setMovingPose(PoseType pose) {
        boss.entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), pose);
        boss.entity.getEntityData().set(PokemonEntity.getMOVING(), true);
    }

    void landAt(Vec3 pos) {
        fight.arena.moveTo(boss, new Vec3(pos.x, fight.arena.getFloorY(pos), pos.z));
        boss.aloft = false;
    }

    Vec3 findArenaEdge(Vec3 pos, Vec3 direction) {
        Vec3 centre = fight.wallCentre;
        double x = pos.x - centre.x, z = pos.z - centre.z;
        double radius = fight.wallRadius;
        double distanceAlong = x * direction.x + z * direction.z;
        double distance = -distanceAlong + Math.sqrt(Math.max(0, distanceAlong * distanceAlong - x * x - z * z + radius * radius));
        return new Vec3(pos.x + direction.x * distance, fight.arena.getFloorY(centre), pos.z + direction.z * distance);
    }

    void standFacing(@Nullable Vec3 lookAt) { boss.stand(lookAt, 0.05, fight.tick); }

    void addStrike(Vec3 pos, double radius, double trainerDamage, int delayTicks, int ticks, int repeatTicks) {
        stopShot();
        if (repeatTicks <= 0) action.trainersHit.clear();
        shot = addShot(action, pos.add(0, 1, 0), radius, delayTicks + ticks - 1, trainerDamage, repeatTicks);
        shot.startsAt += delayTicks;
        shot.graceTicks = GRACE_TICKS;
    }

    void startSweep(double radius, double trainerDamage, int maxTicks) {
        addStrike(bossPos(), radius, trainerDamage, 0, maxTicks, 0);
        Arrays.fill(pastPositions, bossPos());
        hitCount = 0;
        shot.hitTest = box -> false;
    }

    // Players see the boss a few ticks late so this hits where it was
    void updateSweep() {
        System.arraycopy(pastPositions, 0, pastPositions, 1, pastPositions.length - 1);
        pastPositions[0] = bossPos();
        if (shot == null) return;
        Vec3 seenPos = pastPositions[SEEN_TICKS_AGO];
        Vec3 olderPos = pastPositions[SEEN_TICKS_AGO + 1];
        double radius = shot.fullRadius;
        shot.pos = olderPos.add(0, 1, 0);
        shot.hitTest = box -> distanceToPath(olderPos, seenPos, box) <= radius && box.minY < seenPos.y + SWEEP_HEIGHT
                && box.maxY > seenPos.y - 1;
    }

    boolean hasHitSomeoneNew() {
        int previousCount = hitCount;
        hitCount = action.trainersHit.size() + (shot == null ? 0 : shot.hitCombatants.size());
        return hitCount > previousCount;
    }

    void throwShot(Vec3 pos, Vec3 velocity, double radius, double trainerDamage, int ticks) {
        ZaMoves.Attack attack = move.attacks.getFirst();
        Shot shot = new Shot(action, attack, attack.bullets().getFirst(), pos, velocity, fight.tick + ticks, radius);
        shot.pierces = true;
        shot.trainerDamage = trainerDamage;
        shot.graceTicks = GRACE_TICKS;
        thrownShots.removeIf(oldShot -> oldShot.isSpent || fight.tick > oldShot.endsAt);
        thrownShots.add(shot);
        fight.shots.live.add(shot);
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, shot.id, pos, velocity, radius, ticks,
                MegaFightNet.FX_FULL | MegaFightNet.FX_SECOND, 0);
    }

    static double distanceToPath(Vec3 start, Vec3 end, AABB box) {
        double x = (box.minX + box.maxX) / 2 - start.x;
        double z = (box.minZ + box.maxZ) / 2 - start.z;
        Vec3 path = horizontalOffset(start, end);
        double lengthSqr = path.x * path.x + path.z * path.z;
        double progress;
        if (lengthSqr < 1.0E-6) progress = 0;
        else progress = Mth.clamp((x * path.x + z * path.z) / lengthSqr, 0, 1);
        return Math.hypot(x - path.x * progress, z - path.z * progress) - halfWidthOf(box);
    }

    void stopShot() {
        endShot(shot);
        shot = null;
    }

    MegaFightNet.Mark createRingMark(Vec3 pos, double radius, int age, int totalTicks) {
        int markAge = 0;
        int markTicks = NEVER_TICKS;
        if (totalTicks > 0) {
            markAge = age;
            markTicks = totalTicks;
        }
        return createRingMark(action.id * 8 + MegaFightNet.MARK_RING, pos, fight.arena.getFloorY(pos), radius, markAge, markTicks);
    }

    MegaFightNet.Mark createLaneMark(Vec3 pos, Vec3 direction, double length, double halfWidth, int age, int totalTicks) {
        return createLaneMark(0, pos, direction, length, halfWidth, age, totalTicks);
    }

    MegaFightNet.Mark createLaneMark(int index, Vec3 pos, Vec3 direction, double length, double halfWidth, int age, int totalTicks) {
        int markIndex = MegaFightNet.MARK_LINE;
        if (index != 0) markIndex = 2 + index;
        int markAge = 0;
        int markTicks = NEVER_TICKS;
        if (totalTicks > 0) {
            markAge = age;
            markTicks = totalTicks;
        }
        return createLaneMark(action.id * 8 + markIndex, pos, onFloor(pos.add(direction.scale(length / 2))).y, direction, length, halfWidth,
                markAge, markTicks);
    }

    void showCharge(boolean useSecondLook, int targetId, Vec3 pos, double radius, int ticks) {
        sendEffect(MegaFightNet.FX_CHARGE, useSecondLook, targetId, pos, radius, ticks);
    }

    void showDash(boolean useSecondLook, int targetId, Vec3 pos, double radius, int ticks) {
        sendEffect(MegaFightNet.FX_DASH, useSecondLook, targetId, pos, radius, ticks);
    }

    void releaseDash(boolean useSecondLook, int targetId, Vec3 destination, double halfWidth, int ticks, int flags) {
        showDash(useSecondLook, targetId, destination, halfWidth, ticks);
        playReleaseSound(move);
        sendPhase(phase, phaseStartPos, dashDirection, halfWidth, ticks, flags, 0);
    }

    void showBurst(boolean useSecondLook, Vec3 pos, double radius, int ticks) {
        sendEffect(MegaFightNet.FX_SHOT, useSecondLook, 0, pos.add(0, 0.5, 0), radius, ticks);
    }

    void showPuff(Vec3 pos) { showBurst(true, pos, PUFF_RADIUS, 6); }

    void sendEffect(int kind, boolean useSecondLook, int targetId, Vec3 pos, double radius, int ticks) {
        int lookFlag = useSecondLook ? MegaFightNet.FX_SECOND : 0;
        int areaFlag = kind == MegaFightNet.FX_SHOT ? MegaFightNet.FX_AREA : 0;
        fight.packets.sendEffect(kind, action, targetId, pos, Vec3.ZERO, radius, ticks, MegaFightNet.FX_FULL | lookFlag | areaFlag, 0);
    }

    void playPose(String poseName, int fallbackMotion, int ticks, boolean isHeld) {
        this.isPoseHeld = isHeld;
        fight.packets.sendPose(boss, poseName.isEmpty() ? "" : move.id + "_" + poseName, fallbackMotion, ticks);
    }
}
