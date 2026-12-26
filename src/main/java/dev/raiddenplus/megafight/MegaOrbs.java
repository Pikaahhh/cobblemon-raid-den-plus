package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** The Mega power orbs of a Rogue Mega fight: glowing yellow-green orbs the boss sheds when a player's hit lands. */
final class MegaOrbs {
    static final int LIFE_TICKS = 300;
    static final int MAX_ORBS = 40;
    static final double PICKUP = 1.3;
    static final double OUT_MIN = 0.12;
    static final double OUT_MAX = 0.32;
    static final double UP = 0.42;
    static final double GRAVITY = 0.05;
    static final double BOUNCE = 0.45;
    static final double ROLL = 0.75;

    static final class Orb {
        final int id;
        Vec3 pos, vel;
        final long born;
        boolean resting;

        Orb(int id, Vec3 pos, Vec3 vel, long born) {
            this.id = id;
            this.pos = pos;
            this.vel = vel;
            this.born = born;
        }
    }

    final List<Orb> orbs = new ArrayList<>();
    private int nextId;

    void drop(Combatant boss, int count, long now, RandomSource random) {
        Vec3 from = boss.entity.position().add(0, Math.min(2.5, boss.entity.getBbHeight() * 0.6), 0);
        for (int i = 0; i < count && orbs.size() < MAX_ORBS; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double speed = Mth.lerp(random.nextDouble(), OUT_MIN, OUT_MAX) + boss.halfWidth() * 0.06;
            orbs.add(new Orb(nextId++, from,
                    new Vec3(Math.cos(angle) * speed, UP * (0.8 + random.nextDouble() * 0.4), Math.sin(angle) * speed), now));
        }
    }

    void dropAt(Vec3 at, int count, long now, RandomSource random) {
        for (int i = 0; i < count && orbs.size() < MAX_ORBS; i++) {
            orbs.add(new Orb(nextId++, at.add(0, 1, 0),
                    new Vec3((random.nextDouble() - 0.5) * 0.1, UP * 0.8, (random.nextDouble() - 0.5) * 0.1), now));
        }
    }

    void tick(ServerLevel level, long now) {
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext();) {
            Orb o = it.next();
            if (now - o.born > LIFE_TICKS) {
                it.remove();
                continue;
            }
            if (o.resting) continue;
            Vec3 vel = o.vel.add(0, -GRAVITY, 0);
            Vec3 next = o.pos.add(vel);
            if (solid(level, new Vec3(next.x, o.pos.y, o.pos.z))) vel = new Vec3(-vel.x * BOUNCE, vel.y, vel.z);
            if (solid(level, new Vec3(o.pos.x, o.pos.y, next.z))) vel = new Vec3(vel.x, vel.y, -vel.z * BOUNCE);
            next = new Vec3(o.pos.x + vel.x, o.pos.y + vel.y, o.pos.z + vel.z);
            if (solid(level, next)) {
                next = new Vec3(next.x, Math.floor(next.y) + 1.0, next.z);
                if (solid(level, next)) next = new Vec3(next.x, o.pos.y, next.z);
                vel = new Vec3(vel.x * ROLL, Math.abs(vel.y) * BOUNCE, vel.z * ROLL);
                if (vel.y < 0.08 && vel.horizontalDistanceSqr() < 0.0004) {
                    vel = Vec3.ZERO;
                    o.resting = true;
                } else if (vel.y < 0.08) {
                    vel = new Vec3(vel.x, 0, vel.z);
                }
            }
            o.pos = next;
            o.vel = vel;
            if (o.pos.y < level.getMinBuildHeight()) it.remove();
        }
    }

    List<Vec3> collect(Vec3 feet) {
        List<Vec3> taken = new ArrayList<>();
        for (Iterator<Orb> it = orbs.iterator(); it.hasNext();) {
            Orb o = it.next();
            double dx = o.pos.x - feet.x;
            double dz = o.pos.z - feet.z;
            double dy = o.pos.y - (feet.y + 0.5);
            if (dx * dx + dz * dz <= PICKUP * PICKUP && Math.abs(dy) <= 1.6) {
                it.remove();
                taken.add(o.pos);
            }
        }
        return taken;
    }

    private static boolean solid(ServerLevel level, Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }
}
