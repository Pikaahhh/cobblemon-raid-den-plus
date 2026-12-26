package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.common.collect.MapMaker;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/** Draws a Mega that hangs in the air above its hitbox. */
public final class MegaBody {
    private record Drawn(double out, double up, AABB... parts) {
    }

    public record Hit(PokemonEntity entity, Vec3 at, double far) {
    }

    private static final Map<String, Drawn> HANG = Map.of("gyarados",
            new Drawn(9, 9.6, new AABB(-1, 2.7, 2.6, 1, 6, 4.4), new AABB(-1, 3.5, -1, 1, 6.6, 2.6),
                    new AABB(-0.8, 1.9, -3.8, 0.8, 4.9, -1), new AABB(-0.7, 1.1, -6.6, 0.7, 4, -3.8)),
            "sharpedo", new Drawn(2.6, 3.4, new AABB(-0.8, 0.3, -1.1, 0.8, 2, 1.5), new AABB(-0.3, 2, -0.6, 0.3, 2.8, 0.3)));
    private static final Set<PoseType> POSES = EnumSet.of(PoseType.STAND, PoseType.NONE, PoseType.HOVER, PoseType.WALK, PoseType.FLY);
    private static final String DENS = "cobblemonraiddens:raid_dimension";
    private static final Set<PokemonEntity> SERVER = few();
    private static final Set<PokemonEntity> CLIENT = few();

    private MegaBody() {
    }

    private static Set<PokemonEntity> few() {
        return Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());
    }

    private static Set<PokemonEntity> all(Level level) {
        return level.isClientSide ? CLIENT : SERVER;
    }

    public static void tick(PokemonEntity e) {
        if (!HANG.containsKey(species(e))) return;
        if (drawn(e) != null) {
            all(e.level()).add(e);
        } else {
            all(e.level()).remove(e);
        }
    }

    private static String species(PokemonEntity e) {
        return e.getExposedSpecies().getResourceIdentifier().getPath();
    }

    private static @Nullable Drawn drawn(PokemonEntity e) {
        Drawn drawn = HANG.get(species(e));
        if (drawn == null || !(e.getExposedForm().getHitbox().height() > 0)) return null;
        for (String aspect : e.getExposedAspects()) {
            if (aspect.substring(aspect.indexOf('=') + 1).startsWith("mega")) return drawn;
        }
        return null;
    }

    private static double size(PokemonEntity e) {
        return e.getBbHeight() / e.getExposedForm().getHitbox().height();
    }

    public static boolean hangs(@Nullable Entity entity) {
        return entity instanceof PokemonEntity e && drawn(e) != null && !e.isRemoved() && e.isAlive() && !e.isVehicle()
                && POSES.contains(e.getCurrentPoseType()) && !e.getTags().contains(MegaFightTags.FIGHT)
                && !e.getEntityData().get(PokemonEntity.getUNBATTLEABLE()) && !e.level().dimension().location().toString().equals(DENS)
                && size(e) > 0;
    }

    public static <T extends Entity> List<T> others(Level level, List<T> found) {
        if (all(level).isEmpty() || found.stream().noneMatch(MegaBody::hangs)) return found;
        List<T> out = new ArrayList<>(found);
        out.removeIf(MegaBody::hangs);
        return out;
    }

    public static @Nullable Hit first(Level level, @Nullable Entity asks, Vec3 from, Vec3 to, @Nullable AABB in,
            Predicate<? super PokemonEntity> filter, double more, boolean within) {
        Set<PokemonEntity> all = all(level);
        if (all.isEmpty()) return null;
        Hit first = null;
        for (PokemonEntity e : all) {
            if (e == asks || e.level() != level || !hangs(e) || in != null && !touches(e, in) || !filter.test(e)) continue;
            Vec3 at = hit(e, from, to, more, within);
            if (at != null && (first == null || at.distanceToSqr(from) < first.far)) first = new Hit(e, at, at.distanceToSqr(from));
        }
        return first;
    }

    private static @Nullable Vec3 hit(PokemonEntity e, Vec3 from, Vec3 to, double more, boolean within) {
        double size = size(e);
        double least = Double.MAX_VALUE;
        Vec3 a = own(e, from, size);
        Vec3 b = own(e, to, size);
        Vec3 at = null;
        for (AABB part : drawn(e).parts) {
            AABB box = part.inflate(more / size);
            if (box.contains(a)) {
                if (within) return from;
                continue;
            }
            Optional<Vec3> on = box.clip(a, b);
            if (on.isEmpty() || on.get().distanceToSqr(a) >= least) continue;
            least = on.get().distanceToSqr(a);
            at = from.lerp(to, Math.sqrt(least / a.distanceToSqr(b)));
        }
        return at;
    }

    private static Vec3 own(PokemonEntity e, Vec3 p, double size) {
        float yaw = e.yBodyRot * Mth.DEG_TO_RAD;
        double x = (p.x - e.getX()) / size;
        double y = (p.y - e.getY()) / size;
        double z = (p.z - e.getZ()) / size;
        double cos = Mth.cos(yaw);
        double sin = Mth.sin(yaw);
        return new Vec3(x * cos + z * sin, y, z * cos - x * sin);
    }

    private static boolean touches(PokemonEntity e, AABB in) {
        double size = size(e);
        float yaw = e.yBodyRot * Mth.DEG_TO_RAD;
        double cos = Mth.cos(yaw);
        double sin = Mth.sin(yaw);
        for (AABB part : drawn(e).parts) {
            Vec3 c = part.getCenter();
            double side = part.getXsize() / 2;
            double ahead = part.getZsize() / 2;
            double wide = (Math.abs(cos) * side + Math.abs(sin) * ahead) * size;
            double deep = (Math.abs(sin) * side + Math.abs(cos) * ahead) * size;
            double x = e.getX() + (c.x * cos - c.z * sin) * size;
            double y = e.getY() + c.y * size;
            double z = e.getZ() + (c.x * sin + c.z * cos) * size;
            double high = part.getYsize() / 2 * size;
            if (in.intersects(x - wide, y - high, z - deep, x + wide, y + high, z + deep)) return true;
        }
        return false;
    }

    public static boolean near(@Nullable Entity entity, Vec3 there, double far) {
        return entity != null && !all(entity.level()).isEmpty() && hangs(entity) && nearest((PokemonEntity) entity, there) < far * far;
    }

    public static double nearest(PokemonEntity e, Vec3 there) {
        double size = size(e);
        double least = Double.MAX_VALUE;
        Vec3 p = own(e, there, size);
        for (AABB part : drawn(e).parts) {
            least = Math.min(least, part.distanceToSqr(p));
        }
        return least * size * size;
    }

    public static AABB seen(PokemonEntity e, AABB box) {
        Drawn drawn = drawn(e);
        if (drawn == null) return box;
        double size = size(e);
        double out = drawn.out * size;
        return box.minmax(new AABB(e.getX() - out, e.getY() - 0.5 * size, e.getZ() - out, e.getX() + out, e.getY() + drawn.up * size,
                e.getZ() + out));
    }
}
