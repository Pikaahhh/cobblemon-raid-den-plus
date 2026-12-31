package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

// Pokemon in a Mega fight don't have any AI of their own, everything they do comes from here
final class Combatant {
    private static final int DOT_TICKS = 40;
    private static final int STUCK_TICKS = 8;
    private static final int PATH_TICKS = 60;
    private static final int SKIRT_TICKS = 4;
    private static final double BURN_SHARE = 1 / 16.0;
    private static final double POISON_SHARE = 1 / 8.0;
    private static final double STEP_UP = 1.05;
    private static final double GRAVITY = 0.08;
    private static final double MAX_FALL = 1.5;
    private static final double MIN_MOVE_SPEED = 0.02;
    private static final double NODE_REACHED = 0.6;

    private record StatStage(int stat, int value, long until) {}

    final PokemonEntity entity;
    final Pokemon pokemon;
    final @Nullable Fighter owner;
    double hp;
    double maxHp;
    double damageMultiplier = 1;
    double @Nullable [] statMultipliers;
    double substituteHp;
    double shieldRadius;
    @Nullable
    MoveAction action;

    int status;
    int critStages;
    double confusedTurnChance;
    long statusUntil;
    long nextDamageAt;
    long confusedUntil;
    long critStagesUntil;
    long sureHitUntil;
    long plusMoveUntil;
    long endureUntil;
    long aquaRingUntil;
    long frozenUntil;
    long stunnedUntil;
    long protectedUntil;
    long safeUntil;
    @Nullable ElementalType changedType;
    @Nullable ElementalType addedType;
    Traits.TraitState traitState = new Traits.TraitState();

    private final List<StatStage> statStages = new ArrayList<>();

    Vec3 velocity = Vec3.ZERO;
    float turnRate = 30f;
    boolean aloft;
    boolean gone;
    @Nullable
    UnaryOperator<Vec3> climbPath;
    private double verticalSpeed;
    private boolean moved;
    private @Nullable Vec3 slideVelocity, detour;
    private long slideUntil;
    private long detourCheckedAt = Long.MIN_VALUE / 2;
    private @Nullable Path path;
    private long pathUntil;
    private int stuckTicks;

    Combatant(PokemonEntity entity, @Nullable Fighter owner, double hp, double maxHp) {
        this.entity = entity;
        this.pokemon = entity.getPokemon();
        this.owner = owner;
        this.hp = hp;
        this.maxHp = maxHp;
        AttributeInstance stepHeight = entity.getAttribute(Attributes.STEP_HEIGHT);
        if (stepHeight != null) stepHeight.setBaseValue(STEP_UP);
    }

    boolean isBoss() { return owner == null; }
    // Still true for a Fighter that's out of the fight
    boolean isOnField() { return owner != null && owner.activePartner() == this; }
    boolean isAlive() { return hp > 0 && !entity.isRemoved(); }
    boolean isFrozen(long now) { return now < frozenUntil; }
    boolean isStunned(long now) { return now < stunnedUntil; }
    boolean isAsleepOrFrozen() { return status == ZaDamage.SLEEP || status == ZaDamage.FREEZE; }
    boolean isMegaEvolved() { return owner != null && pokemon.getUuid().equals(owner.megaEvolvedId); }

    double getStat(int stat) { return getStat(stat, true); }

    double getStat(int stat, boolean withStages) {
        double base = switch (stat) {
            case 1 -> pokemon.getAttack();
            case 2 -> pokemon.getDefence();
            case 3 -> pokemon.getSpecialAttack();
            case 4 -> pokemon.getSpecialDefence();
            default -> pokemon.getSpeed();
        };
        if (statMultipliers != null) base *= statMultipliers[Mth.clamp(stat, 1, 5) - 1];
        if (stat == traitState.boostedStat) base *= traitState.statBoost;
        if (!withStages) return base;
        int stageTotal = Mth.clamp(statStages.stream().filter(stage -> stage.stat == stat).mapToInt(StatStage::value).sum(), -6, 6);
        return base * (stageTotal >= 0 ? (2.0 + stageTotal) / 2.0 : 2.0 / (2.0 - stageTotal));
    }

    void addStage(int stat, int value, long now, double seconds) {
        long until = now + Math.max(20, Math.round(seconds * 20));
        // 9 means all of the stats
        if (stat == 9) {
            for (int eachStat = 1; eachStat <= 5; eachStat++) statStages.add(new StatStage(eachStat, value, until));
        }
        else statStages.add(new StatStage(stat, value, until));
    }

    void removeStage(int stat, int value) {
        for (int i = statStages.size() - 1; i >= 0; i--) {
            if (statStages.get(i).stat == stat && statStages.get(i).value == value) {
                statStages.remove(i);
                return;
            }
        }
    }

    void invertStages() {
        statStages.replaceAll(stage -> new StatStage(stage.stat, -stage.value, stage.until));
    }

    void clearLoweredStages() { statStages.removeIf(stage -> stage.value < 0); }

    int getBestStat() {
        return Stream.of(1, 2, 3, 4).max(Comparator.comparingDouble(this::getStat)).orElse(1);
    }

    void clearStages() { statStages.clear(); }

    void clearEffects() {
        statStages.clear();
        status = 0;
    }

    List<ElementalType> getTypes() {
        List<ElementalType> types = new ArrayList<>();
        if (changedType != null) types.add(changedType);
        else pokemon.getTypes().forEach(types::add);
        if (addedType != null && !types.contains(addedType)) types.add(addedType);
        return types;
    }

    boolean setStatus(int id, long now, double seconds) {
        if (status != 0 || id < ZaDamage.PARALYSIS || id > ZaDamage.POISON) return false;
        status = id;
        statusUntil = now + Math.max(20, Math.round(seconds * 20));
        nextDamageAt = now + DOT_TICKS;
        return true;
    }

    double tickStatus(long now) {
        statStages.removeIf(stage -> stage.until <= now);
        if (status != 0 && now >= statusUntil) status = 0;
        if (now >= critStagesUntil) critStages = 0;
        if (status != ZaDamage.BURN && status != ZaDamage.POISON || now < nextDamageAt) return 0;
        nextDamageAt = now + DOT_TICKS;
        return Math.max(1, pokemon.getMaxHealth() * (status == ZaDamage.BURN ? BURN_SHARE : POISON_SHARE));
    }

    double halfWidth() { return entity.getBbWidth() / 2.0; }
    Vec3 centre() { return entity.position().add(0, entity.getBbHeight() / 2.0, 0); }
    Vec3 forward() { return Vec3.directionFromRotation(0, entity.getYRot()); }

    Vec3 horizontalOffset(Vec3 spot) { return new Vec3(spot.x - entity.getX(), 0, spot.z - entity.getZ()); }

    double horizontalDistance(Vec3 spot) {
        return Math.hypot(spot.x - entity.getX(), spot.z - entity.getZ());
    }

    Vec3 directionTo(Vec3 spot) {
        Vec3 flat = horizontalOffset(spot);
        return flat.lengthSqr() < 1.0E-4 ? forward() : flat.normalize();
    }

    AABB getHitbox() {
        double extraWidth = shieldRadius > 0 ? Math.max(0, shieldRadius * 0.9 - halfWidth()) : 0;
        if (extraWidth == 0) return entity.getBoundingBox();
        return entity.getBoundingBox().inflate(extraWidth, 0, extraWidth);
    }

    static float yawOf(Vec3 direction) {
        return (float) (Mth.atan2(direction.z, direction.x) * Mth.RAD_TO_DEG) - 90f;
    }

    float yawTo(Vec3 spot) {
        Vec3 offset = horizontalOffset(spot);
        if (offset.lengthSqr() < 1.0E-4) return Float.NaN;
        return yawOf(offset);
    }

    float angleTo(Vec3 spot) {
        float targetYaw = yawTo(spot);
        if (Float.isNaN(targetYaw)) return 0;
        return Math.abs(Mth.wrapDegrees(targetYaw - entity.getYRot()));
    }

    void face(Vec3 spot) {
        float yaw = yawTo(spot);
        if (!Float.isNaN(yaw)) faceYaw(yaw);
    }

    void faceYaw(float yaw) {
        entity.setYRot(yaw);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
    }

    float turnTo(Vec3 spot, float speedUp) {
        float yaw = yawTo(spot);
        if (Float.isNaN(yaw)) return 0;
        return turnToYaw(yaw, speedUp);
    }

    float turnToYaw(float targetYaw, float speedUp) {
        float currentYaw = entity.getYRot();
        float difference = Mth.wrapDegrees(targetYaw - currentYaw);
        float maxStep = turnRate * speedUp;
        float step = Mth.clamp(difference, -maxStep, maxStep);
        faceYaw(currentYaw + step);
        return Math.abs(difference - step);
    }

    double steer(Vec3 wantedVelocity, double acceleration, @Nullable Vec3 face, long now) {
        if (status == ZaDamage.PARALYSIS) wantedVelocity = wantedVelocity.scale(0.5);
        Vec3 change = wantedVelocity.subtract(velocity);
        double changeLength = change.length();
        if (changeLength <= acceleration) velocity = wantedVelocity;
        else velocity = velocity.add(change.scale(acceleration / changeLength));
        Vec3 before = entity.position();
        moveWithPhysics(velocity.x, velocity.z, now);
        double movedDistance = Math.hypot(entity.getX() - before.x, entity.getZ() - before.z);
        if (wantedVelocity.lengthSqr() > 0.01 && entity.horizontalCollision && movedDistance < wantedVelocity.length() * 0.3) stuckTicks++;
        else if (movedDistance > 0.05) stuckTicks = Math.max(0, stuckTicks - 1);
        if (face != null) turnTo(face, 1f);
        else if (velocity.lengthSqr() > MIN_MOVE_SPEED * MIN_MOVE_SPEED) turnToYaw(yawOf(velocity), 1f);
        return movedDistance;
    }

    void stand(@Nullable Vec3 face, double acceleration, long now) {
        steer(Vec3.ZERO, acceleration, face, now);
    }

    void moveWithPhysics(double moveX, double moveZ, long now) {
        if (isSliding(now)) {
            moveX = slideVelocity.x;
            moveZ = slideVelocity.z;
        } else {
            slideVelocity = null;
        }

        if (aloft) {
            verticalSpeed = 0;
            entity.move(MoverType.SELF, new Vec3(moveX, 0, moveZ));
            return;
        }
        Vec3 climbPos = null;
        if (climbPath != null) climbPos = climbPath.apply(entity.position().add(moveX, 0, moveZ));
        if (climbPos != null) {
            verticalSpeed = 0;
            entity.setPos(climbPos);
        } else {
            if (entity.onGround() && verticalSpeed <= 0) verticalSpeed = -GRAVITY;
            else verticalSpeed = Math.max(-MAX_FALL, (verticalSpeed - GRAVITY) * 0.98);
            entity.move(MoverType.SELF, new Vec3(moveX, verticalSpeed, moveZ));
            if (entity.onGround() && verticalSpeed < 0) verticalSpeed = -GRAVITY;
        }
        if (moveX * moveX + moveZ * moveZ > MIN_MOVE_SPEED * MIN_MOVE_SPEED) moved = true;
    }

    void slide(Vec3 direction, double blocks, int ticks, long now) {
        Vec3 flat = new Vec3(direction.x, 0, direction.z);
        if (flat.lengthSqr() < 1.0E-6 || ticks <= 0) return;
        slideVelocity = flat.normalize().scale(blocks / ticks);
        slideUntil = now + ticks;
        velocity = Vec3.ZERO;
    }

    boolean isSliding(long now) { return slideVelocity != null && now < slideUntil; }
    void extendSlide(long ticks, long now) { if (isSliding(now)) slideUntil += ticks; }

    void stopSlide() {
        slideVelocity = null;
        velocity = Vec3.ZERO;
    }

    boolean isBlocked(Vec3 goal, long now) {
        if (isBoss()) return isBlocked(now);
        if (now - detourCheckedAt >= SKIRT_TICKS || now < detourCheckedAt) {
            detourCheckedAt = now;
            detour = ArenaSolids.findWayRound(entity.level(), entity.position(), goal, halfWidth());
        }
        return detour != null || isBlocked(now);
    }

    boolean isBlocked(long now) { return stuckTicks >= STUCK_TICKS || path != null && now < pathUntil; }

    @Nullable
    Vec3 findPathDirection(Vec3 goal, long now) {
        if (detour != null) return detour;
        if (path == null || now >= pathUntil || path.isDone()) {
            path = entity.getNavigation().createPath(BlockPos.containing(goal), 1);
            pathUntil = now + PATH_TICKS;
            stuckTicks = 0;
            if (path == null) return null;
        }
        while (!path.isDone()) {
            Vec3 node = path.getNextEntityPos(entity);
            Vec3 offset = horizontalOffset(node);
            if (offset.lengthSqr() > NODE_REACHED * NODE_REACHED) return offset.normalize();
            path.advance();
        }
        path = null;
        return null;
    }

    void clearPath() {
        path = null;
        stuckTicks = 0;
    }

    void updatePose(long now) {
        if (isStunned(now)) {
            entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.SLEEP);
        } else if (moved) {
            entity.getEntityData().set(PokemonEntity.getMOVING(), true);
            entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.WALK);
        }
        moved = false;
    }

    void teleport(Vec3 spot) {
        entity.moveTo(spot.x, spot.y, spot.z, entity.getYRot(), 0f);
        verticalSpeed = 0;
        stopSlide();
        clearPath();
    }
}
