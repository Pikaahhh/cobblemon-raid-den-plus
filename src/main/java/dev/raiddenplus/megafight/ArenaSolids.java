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

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

final class ArenaSolids {
    private static final double CORNER_CLEARANCE = 0.35;
    private static final List<ArenaSolids> ACTIVE = new CopyOnWriteArrayList<>();
    private static volatile List<Solid> clientSolids = List.of();

    private record Solid(AABB box, VoxelShape shape) {
        Solid(AABB box) { this(box, Shapes.create(box)); }
    }

    private final MegaFight fight;
    private final Map<Integer, Solid> solids = new LinkedHashMap<>();
    private int lastId;
    private @Nullable Vec3 ringCentre;
    private double ringRadius;

    ArenaSolids(MegaFight fight) { this.fight = fight; }

    void setRing(@Nullable Vec3 centre, double radius) {
        ringCentre = centre;
        ringRadius = radius;
        if (centre == null && solids.isEmpty()) ACTIVE.remove(this);
        else if (!ACTIVE.contains(this)) ACTIVE.add(this);
    }

    private Vec3 keepOutOfRing(Entity entity, Vec3 movement) {
        if (ringCentre == null) return movement;
        double x = entity.getX() - ringCentre.x, z = entity.getZ() - ringCentre.z;
        double newDistance = Math.hypot(x + movement.x, z + movement.z);
        double minDistance = Math.min(ringRadius + entity.getBbWidth() / 2, Math.hypot(x, z));
        if (newDistance >= minDistance || newDistance < 1.0E-4) return movement;
        return new Vec3((x + movement.x) * minDistance / newDistance - x, movement.y, (z + movement.z) * minDistance / newDistance - z);
    }

    boolean isEmpty() { return solids.isEmpty(); }

    List<Integer> add(List<AABB> boxes) {
        List<Integer> addedIds = new ArrayList<>();
        if (boxes.isEmpty()) return addedIds;
        if (!ACTIVE.contains(this)) ACTIVE.add(this);
        for (AABB box : boxes) {
            solids.put(++lastId, new Solid(box));
            addedIds.add(lastId);
        }
        sendToAll();
        return addedIds;
    }

    int add(Vec3 foot, double halfWidth, double height) {
        return add(List.of(new AABB(foot.x - halfWidth, foot.y, foot.z - halfWidth, foot.x + halfWidth, foot.y + height,
                foot.z + halfWidth))).getFirst();
    }

    void remove(Collection<Integer> removedIds) {
        if (!solids.keySet().removeAll(List.copyOf(removedIds))) return;
        if (solids.isEmpty() && ringCentre == null) ACTIVE.remove(this);
        sendToAll();
    }

    void clear() {
        setRing(null, 0);
        remove(solids.keySet());
    }

    @Nullable
    Vec3 findHit(Vec3 from, Vec3 to) {
        Vec3 closest = null;
        for (Solid solid : solids.values()) {
            Vec3 pos = solid.box.contains(from) ? from : solid.box.clip(from, to).orElse(null);
            if (pos != null && (closest == null || pos.distanceToSqr(from) < closest.distanceToSqr(from))) closest = pos;
        }
        return closest;
    }

    private void sendToAll() { fight.getPlayers().forEach(this::send); }

    void send(ServerPlayer player) {
        if (Packets.canSend(player, MegaFightNet.Solids.TYPE)) {
            PacketDistributor.sendToPlayer(player, new MegaFightNet.Solids(solids.values().stream().map(Solid::box).toList()));
        }
    }

    static void setClientSolids(List<AABB> boxes) { clientSolids = boxes.stream().map(Solid::new).toList(); }

    public static Vec3 collide(Entity entity, Vec3 movement) {
        if (entity.level().isClientSide) {
            if (clientSolids.isEmpty() || !(entity instanceof Player player) || !player.isLocalPlayer()) return movement;
            return collide(entity.getBoundingBox(), movement, clientSolids);
        }
        if (ACTIVE.isEmpty() || !(entity instanceof PokemonEntity)) return movement;
        for (ArenaSolids arena : ACTIVE) {
            if (arena.fight.level == entity.level() && arena.fight.trainers.isPartner(entity)) {
                movement = collide(entity.getBoundingBox(), arena.keepOutOfRing(entity, movement), arena.solids.values());
            }
        }
        return movement;
    }

    // Same order as the game's own collisions, which is up and down first and then whichever way is longer
    private static Vec3 collide(AABB box, Vec3 movement, Collection<Solid> solids) {
        AABB path = box.expandTowards(movement);
        AABB inner = box.deflate(1.0E-5);
        List<VoxelShape> near = solids.stream().filter(solid -> solid.box.intersects(path) && !solid.box.intersects(inner))
                .map(Solid::shape).toList();
        if (near.isEmpty()) return movement;

        double x = movement.x, y = movement.y, z = movement.z;
        if (y != 0) {
            y = Shapes.collide(Direction.Axis.Y, box, near, y);
            box = box.move(0, y, 0);
        }
        boolean zFirst = Math.abs(x) < Math.abs(z);
        if (zFirst && z != 0) {
            z = Shapes.collide(Direction.Axis.Z, box, near, z);
            box = box.move(0, 0, z);
        }

        if (x != 0) {
            x = Shapes.collide(Direction.Axis.X, box, near, x);
            box = box.move(x, 0, 0);
        }
        if (!zFirst && z != 0) z = Shapes.collide(Direction.Axis.Z, box, near, z);
        return new Vec3(x, y, z);
    }

    static @Nullable Vec3 findWayRound(Level level, Vec3 from, Vec3 to, double halfWidth) {
        if (!(level instanceof ServerLevel)) return null;
        for (ArenaSolids arena : ACTIVE) if (arena.fight.level == level) return arena.findWayRound(from, to, halfWidth);
        return null;
    }

    private @Nullable Vec3 findWayRound(Vec3 from, Vec3 to, double halfWidth) {
        List<AABB> walls = new ArrayList<>();
        for (Solid solid : solids.values()) {
            if (solid.box.minY < from.y + 1 && solid.box.maxY > from.y + 0.1) walls.add(solid.box.inflate(halfWidth, 0, halfWidth));
        }
        if (isOpen(from, to, walls)) return null;

        List<Vec3> points = new ArrayList<>(List.of(new Vec3(from.x, 0, from.z), new Vec3(to.x, 0, to.z)));
        for (AABB wall : walls) {
            for (int i = 0; i < 4; i++) {
                double cornerX = (i & 1) == 0 ? wall.minX - CORNER_CLEARANCE : wall.maxX + CORNER_CLEARANCE;
                double cornerZ = (i & 2) == 0 ? wall.minZ - CORNER_CLEARANCE : wall.maxZ + CORNER_CLEARANCE;
                Vec3 corner = new Vec3(cornerX, 0, cornerZ);
                if (BossAct.horizontalDistance(corner, fight.wallCentre) > fight.wallRadius - halfWidth) continue;
                if (walls.stream().noneMatch(other -> corner.x > other.minX && corner.x < other.maxX && corner.z > other.minZ
                        && corner.z < other.maxZ)) {
                    points.add(corner);
                }
            }
        }

        double[] distances = new double[points.size()];
        int[] previous = new int[distances.length];
        Arrays.fill(distances, Double.MAX_VALUE);
        distances[0] = 0;
        PriorityQueue<double[]> queue = new PriorityQueue<>(Comparator.comparingDouble(entry -> entry[0]));
        queue.add(new double[]{0, 0});
        while (!queue.isEmpty()) {
            double[] closest = queue.poll();
            int i = (int) closest[1];
            if (closest[0] > distances[i]) continue;
            if (i == 1) break;
            for (int neighbour = 1; neighbour < distances.length; neighbour++) {
                double distance = distances[i] + points.get(i).distanceTo(points.get(neighbour));
                if (neighbour == i || distance >= distances[neighbour] || !isOpen(points.get(i), points.get(neighbour), walls)) continue;
                distances[neighbour] = distance;
                previous[neighbour] = i;
                queue.add(new double[]{distance, neighbour});
            }
        }

        if (distances[1] == Double.MAX_VALUE) return null;
        int step = 1;
        while (previous[step] != 0) step = previous[step];
        Vec3 direction = points.get(step).subtract(points.get(0));
        if (direction.lengthSqr() < 1.0E-6) return null;
        return direction.normalize();
    }

    private static boolean isOpen(Vec3 start, Vec3 end, List<AABB> walls) {
        for (AABB wall : walls) {
            double y = (wall.minY + wall.maxY) / 2;
            Vec3 from = new Vec3(start.x, y, start.z);
            if (!wall.contains(from) && wall.clip(from, new Vec3(end.x, y, end.z)).isPresent()) return false;
        }
        return true;
    }
}
