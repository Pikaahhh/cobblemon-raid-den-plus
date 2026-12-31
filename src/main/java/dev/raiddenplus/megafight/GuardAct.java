package dev.raiddenplus.megafight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

abstract class GuardAct extends BossAct {
    private static final double ACCELERATION = 0.05;
    private static final double ARRIVED_DISTANCE = 0.6;
    private static final ZaMoves.Bullet DEFAULT_BULLET = new ZaMoves.Bullet(0, 0.3, 0, 0, 0, 1, 0, false);
    private static final ZaMoves.Attack DEFAULT_ATTACK = new ZaMoves.Attack(10, false, List.of(DEFAULT_BULLET), false, 0, 0);

    private final List<Shot> shots = new ArrayList<>();
    private long lastTick = fight.tick;

    GuardAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        super(fight, move, placement);
    }

    // Guards don't tick while the boss is frozen and have to catch up after
    @Override
    final boolean tick() {
        long missedTicks = fight.tick - lastTick;
        lastTick = fight.tick;
        for (long i = 0; i < missedTicks; i++) if (super.tick()) return true;
        return false;
    }

    final boolean walkToOrGiveUp(Vec3 destination, double speed, int maxTicks) {
        Vec3 offset = horizontalOffset(bossPos(), destination);
        double distance = offset.length();
        if (distance <= ARRIVED_DISTANCE || phaseTicks >= maxTicks) {
            slowDown();
            return true;
        }
        boss.steer(offset.scale(Math.min(speed, distance * 0.4) / distance), ACCELERATION, destination, fight.tick);
        return false;
    }

    final Vec3 getArenaCentre() { return onFloor(fight.wallCentre); }
    final Vec3 onFloor(Vec3 pos) { return new Vec3(pos.x, fight.arena.getFloorY(pos), pos.z); }

    final @Nullable Vec3 findNearestTrainerPos() {
        return getTrainerPositions().stream().reduce((a, b) -> b.distanceToSqr(bossPos()) < a.distanceToSqr(bossPos()) ? b : a)
                .orElse(null);
    }

    final Vec3 getFacing() { return horizontalOffset(Vec3.ZERO, boss.forward()).normalize(); }
    final void faceNearestTrainer() { standFacing(findNearestTrainerPos()); }
    final void standFacing(@Nullable Vec3 lookAt) { boss.stand(lookAt, ACCELERATION, fight.tick); }
    private void slowDown() { boss.stand(null, ACCELERATION * 3, fight.tick); }

    final boolean turnToNearestTrainer() {
        Vec3 pos = findNearestTrainerPos();
        slowDown();
        if (pos == null) return true;
        boss.turnTo(pos, 2);
        return boss.angleTo(pos) < 20;
    }

    final void playPose(String clip, int fallbackMotion, int loopTicks, int ticks) {
        fight.packets.sendPose(boss, clip, loopTicks > 0 ? MegaActs.packLook(fallbackMotion, loopTicks) : fallbackMotion, ticks);
    }

    final void playStrikePose(String clip, int fallbackMotion) {
        fight.packets.sendPose(boss, clip, fallbackMotion, -1);
    }

    final double getFightersLeftShare() {
        double fightersLeft = fight.fighters.values().stream().filter(fighter -> !fighter.outOfFight).count();
        return Mth.clamp(fightersLeft / Math.max(1, fight.fighters.size()), 0.5, 1);
    }

    final MoveAction createAction(ZaMoves.Move usedMove, double partnerDamageScale) {
        return createAction(usedMove, partnerDamageScale, MoveAction.Placement.AROUND_USER);
    }

    final Shot addHit(MoveAction action, Vec3 pos, Vec3 velocity, double radius, int ticks, double trainerDamage) {
        ZaMoves.Attack attack = action.move.attacks.isEmpty() ? DEFAULT_ATTACK : action.move.attacks.getFirst();
        Shot shot = new Shot(action, attack, attack.bullets().isEmpty() ? DEFAULT_BULLET : attack.bullets().getFirst(), pos, velocity,
                fight.tick + ticks, radius);
        shot.startsAt = Math.max(1, fight.tick - 1);
        shot.trainerDamage = trainerDamage;
        shots.removeIf(oldShot -> oldShot.isSpent || fight.tick > oldShot.endsAt);
        shots.add(shot);
        fight.shots.live.add(shot);
        return shot;
    }

    final Shot addHit(MoveAction action, Vec3 foot, double radius, int ticks, double trainerDamage) {
        return addHit(action, foot.add(0, 0.5, 0), Vec3.ZERO, radius, ticks, trainerDamage);
    }

    final Shot addLastingHit(MoveAction action, Vec3 foot, double radius, int ticks, double trainerDamage, int repeatTicks) {
        Shot shot = addHit(action, foot, radius, ticks, trainerDamage);
        shot.repeatEvery = repeatTicks;
        shot.isSoft = true;
        return shot;
    }

    final void stopHits() {
        shots.forEach(BossAct::endShot);
        shots.clear();
    }

    static void addIfSpaced(List<Vec3> spots, Vec3 pos, double minDistance) {
        if (!isAnyNear(spots, pos, minDistance)) spots.add(pos);
    }

    final void beginPhaseAtAll(int newPhase, List<Vec3> spots, double radius, int ticks, double extra) {
        enterPhase(newPhase);
        for (int i = 0; i < spots.size(); i++) sendPhase(newPhase, spots.get(i), boss.centre(), radius, ticks, i, extra);
    }

    final @Nullable Fighter pickTarget() { return fight.turns.pickFocus(); }

    @Override
    void cleanUp() {
        stopHits();
        sendOff();
    }
}
