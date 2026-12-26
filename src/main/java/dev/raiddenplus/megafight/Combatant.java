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
import java.util.Iterator;
import java.util.List;

/** One Pokémon in a Mega fight, the boss or a player's partner. */
final class Combatant {
    static final int DOT_TICKS = 40;
    static final double BURN_SHARE = 1 / 16.0;
    static final double POISON_SHARE = 1 / 8.0;
    static final double STEP_UP = 1.05;
    static final double GRAVITY = 0.08;
    static final double MAX_FALL = 1.5;
    static final double MOVING = 0.02;
    static final int STUCK_TICKS = 8;
    static final int PATH_TICKS = 60;
    static final double NODE_REACHED = 0.6;

    private record Stage(int stat, int value, long until) {
    }

    final PokemonEntity entity;
    final Pokemon pokemon;
    final @Nullable Fighter owner;
    double @Nullable [] gain;
    double hp, maxHp;
    double hurts = 1;
    private final List<Stage> stages = new ArrayList<>();
    int status;
    long statusUntil, nextDot;
    @Nullable
    MoveAction action;
    private double vy;
    private @Nullable Vec3 dash;
    private long dashUntil;
    Vec3 velocity = Vec3.ZERO;
    float turnRate = 30f;
    long frozenUntil, stunnedUntil;
    long protectedUntil;
    long sureUntil, focusUntil;
    long enduresUntil, keenUntil, ringUntil;
    int keen;
    double doll;
    @Nullable
    ElementalType turned, added;
    private boolean moved;
    private @Nullable Path path;
    private long pathUntil;
    private int stuck;

    Combatant(PokemonEntity entity, @Nullable Fighter owner, double hp, double maxHp) {
        this.entity = entity;
        this.pokemon = entity.getPokemon();
        this.owner = owner;
        this.hp = hp;
        this.maxHp = maxHp;
        AttributeInstance step = entity.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null) step.setBaseValue(STEP_UP);
    }

    boolean boss() {
        return owner == null;
    }

    boolean alive() {
        return hp > 0 && !entity.isRemoved();
    }

    long safeUntil;

    boolean frozen(long now) {
        return now < frozenUntil;
    }

    boolean stunned(long now) {
        return now < stunnedUntil;
    }

    double stat(int stat) {
        double base = switch (stat) {
            case 1 -> pokemon.getAttack();
            case 2 -> pokemon.getDefence();
            case 3 -> pokemon.getSpecialAttack();
            case 4 -> pokemon.getSpecialDefence();
            default -> pokemon.getSpeed();
        };
        if (gain != null) base *= gain[Mth.clamp(stat, 1, 5) - 1];
        int s = stage(stat);
        return base * (s >= 0 ? (2.0 + s) / 2.0 : 2.0 / (2.0 - s));
    }

    boolean plus() {
        return owner != null && pokemon.getUuid().equals(owner.megaEvolved);
    }

    List<ElementalType> types() {
        List<ElementalType> out = new ArrayList<>();
        if (turned != null) {
            out.add(turned);
        } else {
            for (ElementalType t : pokemon.getTypes()) {
                out.add(t);
            }
        }
        if (added != null && !out.contains(added)) out.add(added);
        return out;
    }

    void flipStages() {
        stages.replaceAll(s -> new Stage(s.stat, -s.value, s.until));
    }

    void clearStages() {
        stages.clear();
    }

    int stage(int stat) {
        int sum = 0;
        for (Stage s : stages) {
            if (s.stat == stat) sum += s.value;
        }
        return Mth.clamp(sum, -6, 6);
    }

    void addStage(int stat, int value, long now, double seconds) {
        long until = now + Math.max(20, Math.round(seconds * 20));
        if (stat == 9) {
            for (int s = 1; s <= 5; s++) {
                stages.add(new Stage(s, value, until));
            }
        } else {
            stages.add(new Stage(stat, value, until));
        }
    }

    void endStage(int stat, int value) {
        for (int i = stages.size() - 1; i >= 0; i--) {
            if (stages.get(i).stat == stat && stages.get(i).value == value) {
                stages.remove(i);
                return;
            }
        }
    }

    long confusedUntil;
    double confused;

    boolean setStatus(int id, long now, double seconds) {
        if (status != 0 || id < ZaDamage.PARALYSIS || id > ZaDamage.POISON) return false;
        status = id;
        statusUntil = now + Math.max(20, Math.round(seconds * 20));
        nextDot = now + DOT_TICKS;
        return true;
    }

    boolean stopped() {
        return status == ZaDamage.SLEEP || status == ZaDamage.FREEZE;
    }

    double timers(long now) {
        for (Iterator<Stage> it = stages.iterator(); it.hasNext();) {
            if (it.next().until <= now) it.remove();
        }
        if (status != 0 && now >= statusUntil) status = 0;
        if (now >= keenUntil) keen = 0;
        if ((status == ZaDamage.BURN || status == ZaDamage.POISON) && now >= nextDot) {
            nextDot = now + DOT_TICKS;
            return Math.max(1, pokemon.getMaxHealth() * (status == ZaDamage.BURN ? BURN_SHARE : POISON_SHARE));
        }
        return 0;
    }

    void clearEffects() {
        stages.clear();
        status = 0;
    }

    double halfWidth() {
        return entity.getBbWidth() / 2.0;
    }

    Vec3 centre() {
        return entity.position().add(0, entity.getBbHeight() / 2.0, 0);
    }

    double shell;

    AABB box() {
        if (shell > 0)
            return entity.getBoundingBox().inflate(Math.max(0, shell * 0.9 - halfWidth()), 0, Math.max(0, shell * 0.9 - halfWidth()));
        return entity.getBoundingBox();
    }

    Vec3 forward() {
        return Vec3.directionFromRotation(0, entity.getYRot());
    }

    float yawTo(Vec3 spot) {
        Vec3 at = entity.position();
        double dx = spot.x - at.x;
        double dz = spot.z - at.z;
        if (dx * dx + dz * dz < 1.0E-4) return Float.NaN;
        return (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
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
        return Float.isNaN(yaw) ? 0 : turnToYaw(yaw, speedUp);
    }

    float turnToYaw(float want, float speedUp) {
        float now = entity.getYRot();
        float diff = Mth.wrapDegrees(want - now);
        float max = turnRate * speedUp;
        float step = Mth.clamp(diff, -max, max);
        faceYaw(now + step);
        return Math.abs(diff - step);
    }

    double steer(Vec3 want, double accel, @Nullable Vec3 face, long now) {
        if (status == ZaDamage.PARALYSIS) want = want.scale(0.5);
        Vec3 diff = want.subtract(velocity);
        double len = diff.length();
        velocity = len <= accel ? want : velocity.add(diff.scale(accel / len));
        Vec3 before = entity.position();
        physics(velocity.x, velocity.z, now);
        double moved = Math.hypot(entity.getX() - before.x, entity.getZ() - before.z);
        trackStuck(want, moved);
        if (face != null) {
            turnTo(face, 1f);
        } else if (velocity.lengthSqr() > MOVING * MOVING) {
            turnToYaw((float) (Mth.atan2(velocity.z, velocity.x) * Mth.RAD_TO_DEG) - 90f, 1f);
        }
        return moved;
    }

    void stand(@Nullable Vec3 face, double accel, long now) {
        steer(Vec3.ZERO, accel, face, now);
    }

    boolean aloft, gone;

    java.util.function.@Nullable UnaryOperator<Vec3> over;

    void physics(double mx, double mz, long now) {
        if (dash != null && now < dashUntil) {
            mx = dash.x;
            mz = dash.z;
        } else {
            dash = null;
        }
        if (aloft) {
            vy = 0;
            entity.move(MoverType.SELF, new Vec3(mx, 0, mz));
            return;
        }
        Vec3 flown = over == null ? null : over.apply(entity.position().add(mx, 0, mz));
        if (flown != null) {
            vy = 0;
            entity.setPos(flown);
            if (mx * mx + mz * mz > MOVING * MOVING) moved = true;
            return;
        }
        if (entity.onGround() && vy <= 0) {
            vy = -GRAVITY;
        } else {
            vy = Math.max(-MAX_FALL, (vy - GRAVITY) * 0.98);
        }
        entity.move(MoverType.SELF, new Vec3(mx, vy, mz));
        if (entity.onGround() && vy < 0) vy = -GRAVITY;
        if (mx * mx + mz * mz > MOVING * MOVING) moved = true;
    }

    void push(Vec3 dir, double blocks, int ticks, long now) {
        Vec3 flat = new Vec3(dir.x, 0, dir.z);
        if (flat.lengthSqr() < 1.0E-6 || ticks <= 0) return;
        dash = flat.normalize().scale(blocks / ticks);
        dashUntil = now + ticks;
        velocity = Vec3.ZERO;
    }

    void leap(Vec3 to, double lift, long now) {
        Vec3 flat = new Vec3(to.x - entity.getX(), 0, to.z - entity.getZ());
        int air = Math.max(4, (int) Math.round(2 * lift / GRAVITY));
        vy = lift;
        push(flat, flat.length(), air, now);
    }

    boolean sliding(long now) {
        return dash != null && now < dashUntil;
    }

    void stopSlide() {
        dash = null;
        velocity = Vec3.ZERO;
    }

    void holdSlide(long ticks, long now) {
        if (sliding(now)) dashUntil += ticks;
    }

    private void trackStuck(Vec3 want, double moved) {
        if (want.lengthSqr() > 0.01 && entity.horizontalCollision && moved < want.length() * 0.3) {
            stuck++;
        } else if (moved > 0.05) {
            stuck = Math.max(0, stuck - 1);
        }
    }

    private @Nullable Vec3 skirts;
    private long skirtsAt = Long.MIN_VALUE / 2;

    boolean blocked(Vec3 goal, long now) {
        if (boss()) return blocked(now);
        if (now - skirtsAt >= 4 || now < skirtsAt) {
            skirtsAt = now;
            skirts = ArenaSolids.round(entity.level(), entity.position(), goal, halfWidth());
        }
        return skirts != null || blocked(now);
    }

    boolean blocked(long now) {
        return stuck >= STUCK_TICKS || path != null && now < pathUntil;
    }

    @Nullable
    Vec3 pathStep(Vec3 goal, long now) {
        if (skirts != null) return skirts;
        if (path == null || now >= pathUntil || path.isDone()) {
            path = entity.getNavigation().createPath(BlockPos.containing(goal), 1);
            pathUntil = now + PATH_TICKS;
            stuck = 0;
            if (path == null) return null;
        }
        while (!path.isDone()) {
            Vec3 node = path.getNextEntityPos(entity);
            double dx = node.x - entity.getX();
            double dz = node.z - entity.getZ();
            if (dx * dx + dz * dz > NODE_REACHED * NODE_REACHED) return new Vec3(dx, 0, dz).normalize();
            path.advance();
        }
        path = null;
        return null;
    }

    void clearPath() {
        path = null;
        stuck = 0;
    }

    void pose(long now) {
        if (stunned(now)) {
            entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.SLEEP);
            moved = false;
            return;
        }
        if (!moved) return;
        moved = false;
        entity.getEntityData().set(PokemonEntity.getMOVING(), true);
        entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.WALK);
    }

    void teleport(Vec3 spot) {
        entity.moveTo(spot.x, spot.y, spot.z, entity.getYRot(), 0f);
        vy = 0;
        velocity = Vec3.ZERO;
        dash = null;
        clearPath();
    }
}
