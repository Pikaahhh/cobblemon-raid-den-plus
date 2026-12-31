package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class MegaOrbs {
    static final int LIFE_TICKS = 300;
    private static final int MAX_ORBS = 40;
    private static final double PICKUP_RADIUS = 1.3;
    private static final double MIN_SPREAD_SPEED = 0.12;
    private static final double MAX_SPREAD_SPEED = 0.32;
    private static final double UPWARD_SPEED = 0.42;
    private static final double GRAVITY = 0.05;
    private static final double BOUNCE = 0.45;
    private static final double GROUND_FRICTION = 0.75;

    static final class Orb {
        final int id;
        final long spawnedAt;
        Vec3 pos;
        Vec3 velocity;
        boolean resting;

        Orb(int id, Vec3 pos, Vec3 velocity, long spawnedAt) {
            this.id = id;
            this.pos = pos;
            this.velocity = velocity;
            this.spawnedAt = spawnedAt;
        }
    }

    final List<Orb> orbs = new ArrayList<>();
    private int nextId;

    void drop(Combatant boss, int count, long now, RandomSource random) {
        Vec3 startPos = boss.entity.position().add(0, Math.min(2.5, boss.entity.getBbHeight() * 0.6), 0);
        for (int i = 0; i < count && orbs.size() < MAX_ORBS; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double speed = Mth.lerp(random.nextDouble(), MIN_SPREAD_SPEED, MAX_SPREAD_SPEED) + boss.halfWidth() * 0.06;
            Vec3 velocity = new Vec3(Math.cos(angle) * speed, UPWARD_SPEED * (0.8 + random.nextDouble() * 0.4), Math.sin(angle) * speed);
            orbs.add(new Orb(nextId++, startPos, velocity, now));
        }
    }

    void dropAt(Vec3 pos, int count, long now, RandomSource random) {
        for (int i = 0; i < count && orbs.size() < MAX_ORBS; i++) {
            orbs.add(new Orb(nextId++, pos.add(0, 1, 0),
                    new Vec3((random.nextDouble() - 0.5) * 0.1, UPWARD_SPEED * 0.8, (random.nextDouble() - 0.5) * 0.1), now));
        }
    }

    void tick(ServerLevel level, long now) {
        orbs.removeIf(orb -> now - orb.spawnedAt > LIFE_TICKS || !orb.resting && moveOrb(level, orb));
    }

    private static boolean moveOrb(ServerLevel level, Orb orb) {
        Vec3 pos = orb.pos;
        Vec3 velocity = orb.velocity.add(0, -GRAVITY, 0);
        Vec3 next = pos.add(velocity);
        if (isSolid(level, new Vec3(next.x, pos.y, pos.z))) velocity = velocity.multiply(-BOUNCE, 1, 1);
        if (isSolid(level, new Vec3(pos.x, pos.y, next.z))) velocity = velocity.multiply(1, 1, -BOUNCE);
        next = pos.add(velocity);
        if (isSolid(level, next)) {
            next = new Vec3(next.x, Math.floor(next.y) + 1, next.z);
            if (isSolid(level, next)) next = new Vec3(next.x, pos.y, next.z);
            velocity = new Vec3(velocity.x * GROUND_FRICTION, Math.abs(velocity.y) * BOUNCE, velocity.z * GROUND_FRICTION);
            orb.resting = velocity.y < 0.08 && velocity.horizontalDistanceSqr() < 0.0004;
            if (velocity.y < 0.08) {
                velocity = orb.resting ? Vec3.ZERO : velocity.multiply(1, 0, 1);
            }
        }

        orb.pos = next;
        orb.velocity = velocity;
        return next.y < level.getMinBuildHeight();
    }

    List<Vec3> collect(Vec3 feet) {
        List<Orb> taken = orbs.stream().filter(orb -> {
            Vec3 offset = orb.pos.subtract(feet);
            return offset.x * offset.x + offset.z * offset.z <= PICKUP_RADIUS * PICKUP_RADIUS
                    && Math.abs(orb.pos.y - (feet.y + 0.5)) <= 1.6;
        }).toList();
        orbs.removeAll(taken);
        return taken.stream().map(orb -> orb.pos).toList();
    }

    private static boolean isSolid(ServerLevel level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
}
