package dev.raiddenplus.megafight;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The rocks Mega Aerodactyl's Rock Blast has left standing in the arena, to the end of the fight. */
final class RockWalls extends BossAct {
    static final int MOST = 8;
    static final double HALF = 0.85;
    static final double ROUND = 1.25;
    static final double TALL = BoulderShape.HIGH;
    static final double MIDDLE = 7;
    static final double LANE = 4;
    static final double LANE_MOST = 7.5;
    private static final double AGAINST = 0.6;
    private static final double RISES = 2.5;
    private static final double OVER = 0.2;
    private static final double UP = 0.6;
    private static final double DOWN = 0.35;

    static final int LIES = 11;
    static final int CRUMBLES = 12;
    private static final int WORD = 20;

    private record Rock(int id, int seed, Vec3 foot, List<Integer> solid) {
    }

    private final List<Rock> rocks = new ArrayList<>();
    private int made;

    RockWalls(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        phase = 1;
        boss.over = this::over;
    }

    boolean clear(Vec3 at, double half) {
        for (Rock r : rocks) {
            if (flat(r.foot, at) < ROUND + half) return false;
        }
        return true;
    }

    @Nullable
    Vec3 place(Vec3 at, double nudge, List<Vec3> coming) {
        if (rocks.size() + coming.size() >= MOST) return null;
        double lane = LANE;
        for (Fighter f : fight.fighters.values()) {
            if (f.active() != null) lane = Math.max(lane, Math.min(LANE_MOST, 2.9 * f.active().halfWidth() + 0.3));
        }
        Vec3 best = null;
        double near = nudge * nudge;
        BlockPos mid = BlockPos.containing(at.x, fight.floor(fight.wallCentre) + 0.1, at.z);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                Vec3 spot = Vec3.atBottomCenterOf(mid.offset(x, 0, z));
                double off = (spot.x - at.x) * (spot.x - at.x) + (spot.z - at.z) * (spot.z - at.z);
                if (off > near || !fits(spot, lane, coming)) continue;
                near = off;
                best = spot;
            }
        }
        return best;
    }

    private boolean fits(Vec3 at, double lane, List<Vec3> coming) {
        double out = Math.hypot(at.x - fight.wallCentre.x, at.z - fight.wallCentre.z);
        if (!stands(out, fight.wallRadius, lane)) return false;
        for (Rock r : rocks) {
            if (flat(r.foot, at) < 2 * ROUND + lane) return false;
        }
        for (Vec3 c : coming) {
            if (flat(c, at) < 2 * ROUND + lane) return false;
        }
        return true;
    }

    static boolean stands(double out, double radius, double lane) {
        double behind = radius - out - HALF;
        return out >= MIDDLE && behind >= 0.1 && (radius - out - ROUND >= lane || behind <= AGAINST);
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    void add(Vec3 at, int seed) {
        List<Integer> solid = new ArrayList<>();
        solid.add(fight.solids.add(at, HALF, TALL));
        Rock r = new Rock(made++ & 255, seed, at, solid);
        rocks.add(r);
        say(r);
    }

    private void say(Rock r) {
        tell(LIES, r.foot, Vec3.ZERO, ROUND, 0, r.id, r.seed);
    }

    private @Nullable Vec3 over(Vec3 to) {
        double lift = 0;
        double half = boss.halfWidth();
        double floor = fight.floor(fight.wallCentre);
        double y = boss.entity.getY();
        boolean above = false;
        boolean down = boss.stunned(fight.tick);
        if (down) {
            for (Rock r : rocks) {
                if (flat(r.foot, to) < ROUND + half) {
                    to = to.add(new Vec3(fight.wallCentre.x - r.foot.x, 0, fight.wallCentre.z - r.foot.z).normalize().scale(0.35));
                }
            }
        }
        for (Rock r : rocks) {
            double off = flat(r.foot, to) - HALF - half;
            if (off >= RISES) continue;
            double k = Mth.clamp(1 - off / RISES, 0, 1);
            lift = Math.max(lift, (TALL + OVER) * k * k * (3 - 2 * k));
            above |= off <= 0.1;
        }
        if (down && !above) return null;
        double want = floor + lift;
        if (lift <= 0 && y - floor < 0.1) return null;
        if (lift <= 0 && rocks.isEmpty()) return null;
        double next = above ? Math.max(want, y - DOWN) : y + Mth.clamp(want - y, -DOWN, UP);
        double out = flat(to, fight.wallCentre);
        double most = Math.max(1, fight.wallRadius - half - 0.3);
        Vec3 in = out <= most ? to
                : fight.wallCentre.add(new Vec3(to.x - fight.wallCentre.x, 0, to.z - fight.wallCentre.z).scale(most / out));
        return new Vec3(in.x, next, in.z);
    }

    @Override
    boolean tick() {
        age++;
        if (age % WORD == 0) rocks.forEach(this::say);
        return false;
    }

    @Override
    boolean outlasts() {
        return true;
    }

    @Override
    void drop() {
        for (Rock r : rocks) {
            fight.solids.remove(r.solid);
            tell(CRUMBLES, r.foot, Vec3.ZERO, ROUND, 0, r.id, 0);
        }
        rocks.clear();
        boss.over = null;
    }
}
