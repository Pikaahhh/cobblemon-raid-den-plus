package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/** What the acts of ActsMind share. */
abstract class MindAct extends GuardAct {
    MindAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        super(fight, move, placement);
    }

    final void begins(int step, Vec3 at, Vec3 way, double radius, int ticks, int flags, double more) {
        phase = step;
        age = 0;
        tell(step, at, way, radius, ticks, flags, more);
    }

    final void on(int step, int entity, Vec3 at, int ticks) {
        tell(step, at, Vec3.ZERO, 0, ticks, 0, entity);
    }

    final @Nullable ServerPlayer open(Fighter f) {
        return fight.standing(f) == null || f.untouched(fight.tick) ? null : fight.player(f);
    }

    final Vec3 towards(Vec3 from, @Nullable Vec3 to) {
        Vec3 way = to == null ? Vec3.ZERO : new Vec3(to.x - from.x, 0, to.z - from.z);
        return way.lengthSqr() < 0.01 ? new Vec3(boss.forward().x, 0, boss.forward().z).normalize() : way.normalize();
    }

    static boolean touches(Vec3 at, double radius, AABB box) {
        double x = Math.clamp(at.x, box.minX, box.maxX);
        double z = Math.clamp(at.z, box.minZ, box.maxZ);
        return Math.hypot(at.x - x, at.z - z) <= radius && at.y >= box.minY - radius && at.y <= box.maxY + radius;
    }

    final void strikes(Vec3 at, double partner, Predicate<AABB> where) {
        MoveAction a = use(move, partner);
        Shot s = hit(a, at.add(0, 0.5, 0), Vec3.ZERO, 1, 2, 0);
        s.spares = true;
        s.where = where;
    }

    final void hurts(Fighter f, double damage, Vec3 from) {
        f.invulnerableUntil = Math.min(f.invulnerableUntil, fight.tick);
        fight.hurtTrainer(f, action, damage, from);
    }

    final List<MegaFightNet.Mark> lane(Vec3 at, Vec3 way, double length, double wide, int since, int over) {
        return List.of(new MegaFightNet.Mark(action.id * 8 + MegaFightNet.MARK_LINE, MegaFightNet.MARK_LINE, (float) at.x,
                (float) fight.floor(at), (float) at.z, (float) wide, (float) way.x, (float) way.z, (float) length, over > 0 ? since : 0,
                over > 0 ? over : NEVER));
    }

    private static final int NEVER = 100000;
}
