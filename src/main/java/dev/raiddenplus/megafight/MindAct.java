package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

abstract class MindAct extends GuardAct {
    private static final int WARNING_TICKS = 3;

    @Nullable
    Fighter aimedTrainer;
    @Nullable
    MindDrifts drifts;
    Vec3 facing = Vec3.ZERO;

    MindAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        super(fight, move, placement);
    }

    final void sendPhaseOn(int phase, int entityId, Vec3 pos, int ticks) {
        sendPhase(phase, pos, Vec3.ZERO, 0, ticks, 0, entityId);
    }

    final @Nullable ServerPlayer getExposedPlayer(Fighter fighter) {
        if (fight.trainers.getTrainerPos(fighter) == null || fighter.isInvulnerable(fight.tick)) return null;
        return fight.getPlayer(fighter);
    }

    final Vec3 getDirectionTo(Vec3 from, @Nullable Vec3 to) {
        return directionOr(to == null ? Vec3.ZERO : horizontalOffset(from, to), 0.01, getFacing());
    }

    final void pickAim() {
        aimedTrainer = pickTarget();
        facing = getDirectionTo(bossPos(), positionOf(aimedTrainer));
    }

    final boolean followAim(int lastTick) {
        if (phaseTicks > lastTick || !(positionOf(aimedTrainer) instanceof Vec3 pos)) return false;
        facing = getDirectionTo(bossPos(), pos);
        return true;
    }

    final void faceAim() { standFacing(bossPos().add(facing.scale(6))); }

    final boolean isAboutToHit(Shot shot) {
        return shot.isFlying && !shot.isSpent && shot.action.user.owner != null && !shot.action.isAgainstTrainer()
                && boss.getHitbox().inflate(shot.radius).clip(shot.pos, shot.pos.add(shot.velocity.scale(WARNING_TICKS))).isPresent();
    }

    static boolean touches(Vec3 pos, double radius, AABB box) {
        double x = Math.clamp(pos.x, box.minX, box.maxX);
        double z = Math.clamp(pos.z, box.minZ, box.maxZ);
        return Math.hypot(pos.x - x, pos.z - z) <= radius && pos.y >= box.minY - radius && pos.y <= box.maxY + radius;
    }

    final void hitPokemon(Vec3 pos, double partnerDamageScale, Predicate<AABB> hitArea) {
        Shot shot = addHit(createAction(move, partnerDamageScale), pos, 1, 2, 0);
        shot.sparesTrainers = true;
        shot.hitTest = hitArea;
    }

    final void hurtHeldTrainer(Fighter fighter, double damage, Vec3 from) {
        fighter.invulnerableUntil = Math.min(fighter.invulnerableUntil, fight.tick);
        fight.trainers.hurtTrainer(fighter, action, damage, from, false, 1);
    }

    final List<MegaFightNet.Mark> createLaneMarks(Vec3 pos, Vec3 direction, double length, double width, int elapsed, int duration) {
        int age = 0;
        int totalTicks = NEVER_TICKS;
        if (duration > 0) {
            age = elapsed;
            totalTicks = duration;
        }
        return List.of(createLaneMark(action.id * 8 + MegaFightNet.MARK_LINE, pos, fight.arena.getFloorY(pos), direction, length, width, age,
                totalTicks));
    }

    @Override
    void cleanUp() {
        if (drifts != null) drifts.clear();
        super.cleanUp();
    }
}
