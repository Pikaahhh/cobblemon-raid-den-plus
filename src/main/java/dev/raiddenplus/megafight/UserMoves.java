package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pokémon drawn away from their spots while they use a move in a battle. */
final class UserMoves {
    private static final double LONGEST = 300;

    private record Going(UserPath path, FxClock clock, Entity entity, boolean battling, int with, boolean leads, @Nullable Fight fight) {
        Going(UserPath path, double start, Entity entity, boolean battling, int with, boolean leads) {
            this(path, new FxClock(start), entity, battling, with, leads, null);
        }
    }

    private record Fight(BattleMove move, int target, Vec3 from, double hit) {
        UserPath path(Entity user, @Nullable Entity target) {
            Body b = HandFxClient.body(user, 1);
            return UserPath.of(move, new Body(from.x, from.y, from.z, b.h(), b.w(), b.reach()),
                    target == null ? null : HandFxClient.body(target, 1), hit, hit, UserPath.WHOLE, true, true, move.n());
        }

        double holds(double t, double ends) {
            double k = Math.max(0, Math.min(1, (t - hit - 0.1) / Math.max(0.1, ends - hit - 0.1)));
            return 1 - k * k * (3 - 2 * k);
        }
    }

    private static final double SOONEST = 0.6;

    static void fights(Entity e, HandFx.Use u, @Nullable Entity target, double lunge) {
        BattleMove m = u.move.isEmpty() ? null : BattleMoveTable.get(u.move);
        if (m == null || !m.aimed()
                || !(m.user().leaves() || m.user() == BattleMove.Moves.LEAP || m.user() == BattleMove.Moves.BOLT
                        || m.user() == BattleMove.Moves.BOUND || m.user() == BattleMove.Moves.VANISH
                        || m.user() == BattleMove.Moves.SPIN && m.spin() != Math.rint(m.spin()))
                || down(e) || DynamaxCloud.dynamaxed(e) || BodyActs.travels(e, u.move))
            return;
        Fight fight = new Fight(m, target == null ? -1 : target.getId(), e.position(), Math.max(SOONEST, u.charge + lunge));
        UserPath path = fight.path(e, target);
        if (path == null) return;
        GOING.put(e.getId(), new Going(path, HandFxClient.clock(e.getId()), e, false, -1, false, fight));
        u.stays = m.feet().equals("stay");
        dashes(u, path);
    }

    static void fights(Entity e, BattleMove m, HandFx.Use u, UserPath path, @Nullable Entity target, double hit) {
        if (down(e)) return;
        boolean goes = m.aimed() && (path.dashAt >= 0 || m.user() == BattleMove.Moves.VANISH);
        GOING.put(e.getId(), new Going(path, HandFxClient.clock(e.getId()), e, false, -1, false,
                goes ? new Fight(m, target == null ? -1 : target.getId(), e.position(), hit) : null));
        u.stays = m.feet().equals("stay");
    }

    private static void dashes(HandFx.Use u, UserPath path) {
        if (path.dashAt < 0) return;
        u.dashAt = path.dashAt;
        u.dashFor = path.dashFor;
        u.dashFrom = path.dashFrom;
        u.dashTo = path.dashTo;
        u.dashVia = path.dashVia;
    }

    static void lunges(int id, HandFx.Use u, double hit) {
        Going g = GOING.get(id);
        if (g == null || g.fight == null || g.clock.at(HandFxClient.now()) > g.fight.hit + 0.1) return;
        if (Math.abs(hit - g.fight.hit) < 0.2 || g.path.dashAt >= 0 && g.clock.at(HandFxClient.now()) >= g.path.dashAt) return;
        Fight fight = new Fight(g.fight.move, g.fight.target, g.fight.from, hit);
        UserPath path = fight.path(g.entity, g.entity.level().getEntity(fight.target));
        if (path == null) return;
        GOING.put(id, new Going(path, g.clock, g.entity, false, -1, false, fight));
        dashes(u, path);
    }

    static Vec3 at(Entity e, float partial) {
        UserPath.Pose p = pose(e);
        return p == null ? e.getPosition(partial) : e.getPosition(partial).add(p.x(), p.y(), p.z());
    }

    static void stopped(int id) {
        Going g = GOING.get(id);
        if (g != null && g.fight != null) home(g);
    }

    private static final Map<Integer, Going> GOING = new HashMap<>();

    private UserMoves() {
    }

    static void start(Entity e, UserPath path, int with, boolean leads) {
        start(e, path, with, leads, HandFxClient.now());
    }

    static void start(Entity e, UserPath path, int with, boolean leads, double start) {
        GOING.put(e.getId(), new Going(path, start, e, battling(e), with, leads));
    }

    static boolean stands(Entity e) {
        return !going(e) && !down(e) && !e.isRemoved();
    }

    static boolean away(int id) {
        Going g = GOING.get(id);
        return g != null && g.path.away();
    }

    static void back(int id) {
        Going g = GOING.get(id);
        if (g == null) return;
        home(g);
        Going other = GOING.get(g.with);
        if (g.leads && other != null) home(other);
    }

    private static void home(Going g) {
        double now = HandFxClient.now();
        double t = g.clock.at(now);
        if (g.path.away() || t < g.path.ends()) {
            Vec3 off = off(g, t, 1);
            GOING.put(g.entity.getId(), new Going(g.path.back(t, off.x, off.y, off.z), now, g.entity, false, -1, false));
        } else {
            GOING.remove(g.entity.getId());
        }
    }

    static void tick(Minecraft mc) {
        if (GOING.isEmpty()) return;
        if (mc.level == null) {
            GOING.clear();
            return;
        }
        boolean fights = MegaFightClient.active();
        if (fights) GOING.values().removeIf(g -> g.battling);
        double now = HandFxClient.now();
        for (Going g : List.copyOf(GOING.values())) {
            int id = g.entity.getId();
            if (GOING.get(id) != g) continue;
            double t = g.clock.at(now);
            if (mc.level.getEntity(id) != g.entity || g.entity.isRemoved() || down(g.entity) || !g.path.away() && t > g.path.ends()) {
                GOING.remove(id);
            } else if (g.fight != null) {
                if (!fights) {
                    back(id);
                } else if (t < g.path.dashAt && mc.level.getEntity(g.fight.target) instanceof Entity target
                        && g.fight.path(g.entity, target) instanceof UserPath path) {
                    GOING.put(id, new Going(path, g.clock, g.entity, false, -1, false, g.fight));
                    if (HandFxClient.latest(id) instanceof HandFx.Use u
                            && (u.move.equals(g.fight.move.id()) || u.move.equals(g.fight.move.art())))
                        dashes(u, path);
                }
            } else if (g.battling && !battling(g.entity)
                    || g.path.away() && (t > LONGEST || g.with >= 0 && !g.leads && !GOING.containsKey(g.with))) {
                back(id);
            }
        }
    }

    private static boolean battling(Entity e) {
        return e instanceof PokemonEntity p && p.isBattling();
    }

    private static boolean down(Entity e) {
        return e instanceof LivingEntity l && l.isDeadOrDying() || e instanceof PokemonEntity p
                && (p.getBeamMode() != 0 || p.getEntityData().get(PokemonEntity.getDYING_EFFECTS_STARTED()));
    }

    static UserPath.@Nullable Pose pose(Entity e) {
        if (GOING.isEmpty()) return null;
        Going g = GOING.get(e.getId());
        if (g == null || g.entity != e) return null;
        double t = g.clock.at(HandFxClient.now());
        UserPath.Pose p = g.path.at(t);
        if (g.fight != null) {
            Vec3 off = off(g, t, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
            p = new UserPath.Pose(p.x() + off.x, p.y() + off.y, p.z() + off.z, p.pitch(), p.turn(), p.wide(), p.tall(), p.deep(),
                    p.hidden());
        }
        return p.off() ? p : null;
    }

    private static Vec3 off(Going g, double t, float partial) {
        return g.fight == null ? Vec3.ZERO : g.fight.from.subtract(g.entity.getPosition(partial)).scale(g.fight.holds(t, g.path.ends()));
    }

    static boolean flies(Entity e) {
        Going g = GOING.isEmpty() ? null : GOING.get(e.getId());
        if (g == null || g.entity != e || !g.path.flies) return false;
        double t = g.clock.at(HandFxClient.now());
        UserPath.Pose p = g.path.at(t);
        return g.path.away() || p.hidden() || p.y() > 0.25 || t < 0.2;
    }

    static boolean going(Entity e) {
        Going g = GOING.isEmpty() ? null : GOING.get(e.getId());
        return g != null && g.entity == e;
    }

    static Body drawn(Entity e, Body real, boolean target) {
        UserPath.Pose p = pose(e);
        if (p == null || target && p.hidden()) return real;
        return new Body(real.x() + p.x(), real.y() + p.y(), real.z() + p.z(), real.h(), real.w(), real.reach());
    }

    static Vec3 offset(Entity e) {
        UserPath.Pose p = pose(e);
        return p == null ? Vec3.ZERO : new Vec3(p.x(), p.y(), p.z());
    }

    static double[] faces(Entity e) {
        Going g = GOING.get(e.getId());
        return g == null ? new double[]{0, 1} : new double[]{g.path.fx, g.path.fz};
    }
}
