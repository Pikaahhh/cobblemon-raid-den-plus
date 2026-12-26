package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/** The walls and rocks in an arena that aren't blocks in the world. */
final class ArenaSolids {
    private record Solid(AABB box, VoxelShape shape) {
    }

    private static final List<ArenaSolids> FIGHTS = new CopyOnWriteArrayList<>();
    private static volatile List<Solid> seen = List.of();
    private static final double CLEAR = 0.35;

    private final MegaFight fight;
    private final Map<Integer, Solid> all = new LinkedHashMap<>();
    private int ids;
    private @Nullable Vec3 ring;
    private double ringWide;

    ArenaSolids(MegaFight fight) {
        this.fight = fight;
    }

    void ring(@Nullable Vec3 middle, double wide) {
        ring = middle;
        ringWide = wide;
        if (middle == null && all.isEmpty()) {
            FIGHTS.remove(this);
        } else if (!FIGHTS.contains(this)) {
            FIGHTS.add(this);
        }
    }

    private Vec3 outside(Entity e, Vec3 move) {
        if (ring == null) return move;
        double x = e.getX() - ring.x;
        double z = e.getZ() - ring.z;
        double was = Math.hypot(x, z);
        double to = Math.hypot(x + move.x, z + move.z);
        double least = Math.min(ringWide + e.getBbWidth() / 2, was);
        if (to >= least || to < 1.0E-4) return move;
        return new Vec3((x + move.x) * least / to - x, move.y, (z + move.z) * least / to - z);
    }

    boolean isEmpty() {
        return all.isEmpty();
    }

    int add(AABB box) {
        if (!FIGHTS.contains(this)) FIGHTS.add(this);
        all.put(++ids, solid(box));
        tell();
        return ids;
    }

    List<Integer> add(List<AABB> boxes) {
        List<Integer> out = new ArrayList<>();
        if (boxes.isEmpty()) return out;
        if (!FIGHTS.contains(this)) FIGHTS.add(this);
        for (AABB box : boxes) {
            all.put(++ids, solid(box));
            out.add(ids);
        }
        tell();
        return out;
    }

    int add(Vec3 foot, double half, double high) {
        return add(new AABB(foot.x - half, foot.y, foot.z - half, foot.x + half, foot.y + high, foot.z + half));
    }

    void remove(int id) {
        remove(List.of(id));
    }

    void remove(Collection<Integer> which) {
        if (!all.keySet().removeAll(List.copyOf(which))) return;
        if (all.isEmpty() && ring == null) FIGHTS.remove(this);
        tell();
    }

    void clear() {
        ring(null, 0);
        remove(List.copyOf(all.keySet()));
    }

    boolean touches(AABB box) {
        for (Solid s : all.values()) {
            if (s.box.intersects(box)) return true;
        }
        return false;
    }

    @Nullable
    Vec3 meets(Vec3 from, Vec3 to) {
        Vec3 out = null;
        for (Solid s : all.values()) {
            Vec3 at = s.box.contains(from) ? from : s.box.clip(from, to).orElse(null);
            if (at != null && (out == null || at.distanceToSqr(from) < out.distanceToSqr(from))) out = at;
        }
        return out;
    }

    private void tell() {
        for (ServerPlayer p : fight.players()) {
            tell(p);
        }
    }

    void tell(ServerPlayer p) {
        if (Packets.canSend(p, MegaFightNet.Solids.TYPE)) {
            PacketDistributor.sendToPlayer(p, new MegaFightNet.Solids(all.values().stream().map(Solid::box).toList()));
        }
    }

    static void seen(List<AABB> boxes) {
        seen = boxes.stream().map(ArenaSolids::solid).toList();
    }

    private static Solid solid(AABB box) {
        return new Solid(box, Shapes.create(box));
    }

    private static @Nullable ArenaSolids in(Level level) {
        return level instanceof ServerLevel ? FIGHTS.stream().filter(f -> f.fight.level == level).findFirst().orElse(null) : null;
    }

    public static Vec3 held(Entity e, Vec3 move) {
        if (e.level().isClientSide)
            return seen.isEmpty() || !(e instanceof Player p) || !p.isLocalPlayer() ? move : held(e.getBoundingBox(), move, seen);
        if (FIGHTS.isEmpty() || !(e instanceof PokemonEntity)) return move;
        for (ArenaSolids f : FIGHTS) {
            if (f.fight.level != e.level() || !f.fight.partner(e)) continue;
            move = held(e.getBoundingBox(), f.outside(e, move), f.all.values());
        }
        return move;
    }

    private static Vec3 held(AABB box, Vec3 move, Collection<Solid> all) {
        AABB way = box.expandTowards(move);
        List<VoxelShape> near = new ArrayList<>(4);
        for (Solid s : all) {
            if (s.box.intersects(way) && !s.box.intersects(box.deflate(1.0E-5))) near.add(s.shape);
        }
        if (near.isEmpty()) return move;
        double x = move.x;
        double y = move.y;
        double z = move.z;
        if (y != 0) {
            y = Shapes.collide(Direction.Axis.Y, box, near, y);
            box = box.move(0, y, 0);
        }
        boolean first = Math.abs(x) < Math.abs(z);
        if (first && z != 0) {
            z = Shapes.collide(Direction.Axis.Z, box, near, z);
            box = box.move(0, 0, z);
        }
        if (x != 0) {
            x = Shapes.collide(Direction.Axis.X, box, near, x);
            box = box.move(x, 0, 0);
        }
        if (!first && z != 0) z = Shapes.collide(Direction.Axis.Z, box, near, z);
        return new Vec3(x, y, z);
    }

    static @Nullable Vec3 round(Level level, Vec3 from, Vec3 to, double half) {
        ArenaSolids f = in(level);
        return f == null ? null : f.round(from, to, half);
    }

    private @Nullable Vec3 round(Vec3 from, Vec3 to, double half) {
        List<AABB> walls = new ArrayList<>();
        for (Solid s : all.values()) {
            if (s.box.minY < from.y + 1 && s.box.maxY > from.y + 0.1) walls.add(s.box.inflate(half, 0, half));
        }
        if (open(from, to, walls)) return null;
        List<Vec3> at = new ArrayList<>(List.of(new Vec3(from.x, 0, from.z), new Vec3(to.x, 0, to.z)));
        for (AABB w : walls) {
            for (int i = 0; i < 4; i++) {
                Vec3 c = new Vec3((i & 1) == 0 ? w.minX - CLEAR : w.maxX + CLEAR, 0, (i & 2) == 0 ? w.minZ - CLEAR : w.maxZ + CLEAR);
                boolean out = Math.hypot(c.x - fight.wallCentre.x, c.z - fight.wallCentre.z) > fight.wallRadius - half;
                for (AABB o : walls) {
                    out |= c.x > o.minX && c.x < o.maxX && c.z > o.minZ && c.z < o.maxZ;
                }
                if (!out) at.add(c);
            }
        }
        double[] far = new double[at.size()];
        int[] by = new int[far.length];
        Arrays.fill(far, Double.MAX_VALUE);
        far[0] = 0;
        PriorityQueue<double[]> next = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
        next.add(new double[]{0, 0});
        while (!next.isEmpty()) {
            double[] n = next.poll();
            int i = (int) n[1];
            if (n[0] > far[i]) continue;
            if (i == 1) break;
            for (int k = 1; k < far.length; k++) {
                double d = far[i] + at.get(i).distanceTo(at.get(k));
                if (k == i || d >= far[k] || !open(at.get(i), at.get(k), walls)) continue;
                far[k] = d;
                by[k] = i;
                next.add(new double[]{d, k});
            }
        }
        if (far[1] == Double.MAX_VALUE) return null;
        int step = 1;
        while (by[step] != 0) {
            step = by[step];
        }
        Vec3 way = at.get(step).subtract(at.get(0));
        return way.lengthSqr() < 1.0E-6 ? null : way.normalize();
    }

    private static boolean open(Vec3 a, Vec3 b, List<AABB> walls) {
        for (AABB w : walls) {
            double y = (w.minY + w.maxY) / 2;
            Vec3 from = new Vec3(a.x, y, a.z);
            if (!w.contains(from) && w.clip(from, new Vec3(b.x, y, b.z)).isPresent()) return false;
        }
        return true;
    }
}
