package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

final class Shot {
    static final double STEP = 0.5;
    static final double LINE_HEIGHT = 2;
    static final double LINE_HEIGHT_MIN = 2.5;
    static final double LINE_BELOW = 0.5;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    record Landing(ZaMoves.Attack attack, ZaMoves.Bullet bullet) {}

    final int id = NEXT_ID.incrementAndGet();
    final MoveAction action;
    final ZaMoves.Attack attack;
    final ZaMoves.Bullet bullet;
    @Nullable
    ZaBosses.ShotDefinition bossDef;
    Vec3 pos;
    Vec3 velocity;
    Vec3 direction = Vec3.ZERO;
    Vec3 riderOffset = Vec3.ZERO;
    @Nullable Vec3 rayEnd;
    @Nullable Vec3 lastRiderPos;
    @Nullable Vec3 iciclePos;
    @Nullable
    Predicate<AABB> hitTest;
    @Nullable Combatant homing;
    @Nullable Combatant rider;

    final boolean isFlying;

    boolean isLine;
    boolean isRolling;
    boolean pierces;
    boolean lingers;
    boolean quiet;
    boolean sparesTrainers;
    boolean isSoft;
    boolean isSpent;

    final double fullRadius;

    double radius;
    double startRadius;
    double growFrom;
    double length;
    double fullLength;
    double trainerDamage;
    double pushScale = 1;
    long startsAt;
    long endsAt;
    long bornAt;
    long growStartedAt;
    long lineStartedAt;
    long nextChildAt = Long.MAX_VALUE;
    int growTicks;
    int lineTicks;
    int repeatEvery;
    int graceTicks;
    int fallenDrops;
    int hitCount;
    Set<Combatant> hitCombatants = new HashSet<>();
    Set<UUID> hitTrainers = new HashSet<>();

    private final Map<UUID, Long> lastHit = new HashMap<>();
    final List<Landing> landing = new ArrayList<>(0);
    final ArrayDeque<Vec3> recentPositions = new ArrayDeque<>(0);

    Shot(MoveAction action, ZaMoves.Attack attack, ZaMoves.Bullet bullet, Vec3 pos, Vec3 velocity, long endsAt, double radius) {
        this.action = action;
        this.attack = attack;
        this.bullet = bullet;
        this.pos = pos;
        this.velocity = velocity;
        this.endsAt = endsAt;
        this.radius = radius;
        this.fullRadius = radius;
        this.isFlying = velocity.lengthSqr() > 1.0E-8;
    }

    Shot(MoveAction action, ZaBosses.ShotDefinition bossDef, Vec3 pos, Vec3 velocity, long now, int ticks, double radius) {
        this(action, MoveShape.DEFAULT_ATTACK, new ZaMoves.Bullet(bossDef.speed(), bossDef.life(), bossDef.distance(), bossDef.homing(),
                bossDef.shape(), bossDef.radius(), bossDef.height(), bossDef.scalesWithBoss()), pos, velocity, now + ticks, radius);
        this.bossDef = bossDef;
        bornAt = now;
        startRadius = radius;
    }

    Shot(MoveAction action, Vec3 pos, long endsAt, double radius) {
        this(action, MoveShape.getFirstAttack(action.move), MoveShape.getFirstBullet(MoveShape.getFirstAttack(action.move)), pos, Vec3.ZERO,
                endsAt, radius);
    }

    void updateSize(long now) {
        if (isRolling) {
            length = Math.min(fullLength, RollingWave.getDistance((now - lineStartedAt + 1) / 20.0));
            return;
        }
        if (isLine) {
            if (lineTicks <= 0) length = fullLength;
            else length = fullLength * Math.clamp((now - lineStartedAt + 1) / (double) lineTicks, 0, 1);
            return;
        }
        if (growTicks <= 0) return;
        double progress = Math.clamp((now - growStartedAt) / (double) growTicks, 0, 1);
        radius = growFrom + (fullRadius - growFrom) * progress;
    }

    boolean stopsOnHit() { return (isFlying || isRolling) && !pierces; }

    boolean tryHitAgain(UUID target, long now) {
        if (repeatEvery <= 0) return true;
        Long lastTime = lastHit.get(target);
        if (lastTime != null && now - lastTime < repeatEvery) return false;
        lastHit.put(target, now);
        return true;
    }

    boolean touches(AABB box) {
        if (hitTest != null) return hitTest.test(box);
        if (rayEnd != null) {
            AABB widened = box.inflate(radius);
            return widened.contains(pos) || widened.clip(pos, rayEnd).isPresent();
        }

        if (isLine) {
            double top = pos.y + Math.max(LINE_HEIGHT_MIN, radius * LINE_HEIGHT);
            if (box.minY > top || box.maxY < pos.y - LINE_BELOW) return false;
            double centreX = (box.minX + box.maxX) / 2 - pos.x;
            double centreZ = (box.minZ + box.maxZ) / 2 - pos.z;
            double alongLine = centreX * direction.x + centreZ * direction.z;
            double half = Math.max(box.getXsize(), box.getZsize()) / 2;
            if (isRolling) {
                double sideDistance = Math.abs(centreX * direction.z - centreZ * direction.x);
                double sideShare = Math.min(1, sideDistance / radius);
                double front = length + radius * (RollingWave.MIDDLE_AHEAD - RollingWave.SIDES_BEHIND * sideShare * sideShare);
                return sideDistance <= radius + half && alongLine - half <= front && alongLine + half >= front - RollingWave.THICKNESS;
            }
            double along = Math.clamp(alongLine, 0, length);
            double offX = centreX - direction.x * along, offZ = centreZ - direction.z * along;
            return offX * offX + offZ * offZ <= (radius + half) * (radius + half);
        }

        double closestX = Math.clamp(pos.x, box.minX, box.maxX);
        double closestZ = Math.clamp(pos.z, box.minZ, box.maxZ);
        double distance = Math.hypot(pos.x - closestX, pos.z - closestZ);
        return distance <= radius && pos.y >= box.minY - radius && pos.y <= box.maxY + radius;
    }
}
