package dev.raiddenplus.megafight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/** A live hit volume of a move, simulated on the server each tick. */
final class Shot {
    static final double STEP = 0.5;
    static final double LINE_HEIGHT = 2;
    static final double LINE_HEIGHT_MIN = 2.5;
    static final double LINE_BELOW = 0.5;
    boolean line;
    boolean rolls;
    Vec3 dir = Vec3.ZERO;
    double length, fullLength;
    long lineStart;
    int lineTicks;
    final MoveAction action;
    final ZaMoves.Attack attack;
    final ZaMoves.Bullet bullet;
    Vec3 pos;
    Vec3 velocity;
    long starts;
    long until;
    boolean pierce;
    final double fullRadius;
    double radius;
    double growFrom;
    long growStart;
    int growTicks, repeatEvery;
    boolean lingers;
    private final Map<UUID, Long> lastHit = new HashMap<>();
    final boolean flies;
    @Nullable
    Predicate<AABB> where;
    double trainer;
    int grace;
    boolean quiet;
    boolean spares;
    boolean soft;
    double pushes = 1;
    @Nullable
    Combatant homing, rider;
    Set<Combatant> hit = new HashSet<>();
    Set<UUID> hitTrainers = new HashSet<>();
    int fell;
    boolean spent;
    int hits;
    final List<Landing> landing = new ArrayList<>(0);

    record Landing(ZaMoves.Attack attack, ZaMoves.Bullet bullet) {
    }

    @Nullable
    Vec3 setsOff;
    final ArrayDeque<Vec3> was = new ArrayDeque<>(0);
    Vec3 ahead = Vec3.ZERO;

    final int id = NEXT_ID.incrementAndGet();
    @Nullable
    ZaBosses.Def def;
    long born;
    long childAt = Long.MAX_VALUE;
    @Nullable
    Vec3 rayTo;
    double first;
    @Nullable
    Vec3 fellAt;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    Shot(MoveAction action, ZaMoves.Attack attack, ZaMoves.Bullet bullet, Vec3 pos, Vec3 velocity, long until, double radius) {
        this.action = action;
        this.attack = attack;
        this.bullet = bullet;
        this.pos = pos;
        this.velocity = velocity;
        this.until = until;
        this.radius = radius;
        this.fullRadius = radius;
        this.flies = velocity.lengthSqr() > 1.0E-8;
    }

    void grow(long now) {
        if (rolls) {
            length = Math.min(fullLength, RollingWave.on((now - lineStart + 1) / 20.0));
            return;
        }
        if (line) {
            length = lineTicks <= 0 ? fullLength : fullLength * Math.clamp((now - lineStart + 1) / (double) lineTicks, 0, 1);
            return;
        }
        if (growTicks <= 0) return;
        double t = Math.clamp((now - growStart) / (double) growTicks, 0, 1);
        radius = growFrom + (fullRadius - growFrom) * t;
    }

    boolean due(UUID who, long now) {
        if (repeatEvery <= 0) return true;
        Long last = lastHit.get(who);
        if (last != null && now - last < repeatEvery) return false;
        lastHit.put(who, now);
        return true;
    }

    boolean touches(AABB box) {
        if (where != null) return where.test(box);
        if (rayTo != null) {
            AABB wide = box.inflate(radius);
            return wide.contains(pos) || wide.clip(pos, rayTo).isPresent();
        }
        if (line) {
            double top = pos.y + Math.max(LINE_HEIGHT_MIN, radius * LINE_HEIGHT);
            if (box.minY > top || box.maxY < pos.y - LINE_BELOW) return false;
            double cx = (box.minX + box.maxX) / 2 - pos.x;
            double cz = (box.minZ + box.maxZ) / 2 - pos.z;
            if (rolls) {
                double on = cx * dir.x + cz * dir.z;
                double aside = Math.abs(cx * dir.z - cz * dir.x);
                double wide = Math.max(box.getXsize(), box.getZsize()) / 2;
                double out = Math.min(1, aside / radius);
                double front = length + radius * (RollingWave.AHEAD - RollingWave.TRAILS * out * out);
                return aside <= radius + wide && on - wide <= front && on + wide >= front - RollingWave.THICK;
            }
            double along = Math.clamp(cx * dir.x + cz * dir.z, 0, length);
            double ox = cx - dir.x * along;
            double oz = cz - dir.z * along;
            double half = Math.max(box.getXsize(), box.getZsize()) / 2;
            return ox * ox + oz * oz <= (radius + half) * (radius + half);
        }
        double cx = Math.clamp(pos.x, box.minX, box.maxX);
        double cz = Math.clamp(pos.z, box.minZ, box.maxZ);
        double flat = Math.hypot(pos.x - cx, pos.z - cz);
        return flat <= radius && pos.y >= box.minY - radius && pos.y <= box.maxY + radius;
    }
}
