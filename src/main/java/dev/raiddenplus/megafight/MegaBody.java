package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.common.collect.MapMaker;
import com.necro.raid.dens.common.util.RaidUtils;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

// Some Megas are drawn hanging in the air above their hitbox and this lets you aim at them. It's used on both sides
public final class MegaBody {
    private record DrawnBody(double reach, double height, AABB... boxes) {}

    public record Hit(PokemonEntity entity, Vec3 pos, double distanceSqr) {}

    private static final Map<String, DrawnBody> HANGING_BODIES = Map.of("gyarados", new DrawnBody(9, 9.6, new AABB(-1, 2.7, 2.6, 1, 6, 4.4),
            new AABB(-1, 3.5, -1, 1, 6.6, 2.6), new AABB(-0.8, 1.9, -3.8, 0.8, 4.9, -1), new AABB(-0.7, 1.1, -6.6, 0.7, 4, -3.8)),
            "sharpedo", new DrawnBody(2.6, 3.4, new AABB(-0.8, 0.3, -1.1, 0.8, 2, 1.5), new AABB(-0.3, 2, -0.6, 0.3, 2.8, 0.3)));
    private static final Set<PoseType> HANGING_POSES = EnumSet.of(PoseType.STAND, PoseType.NONE, PoseType.HOVER, PoseType.WALK,
            PoseType.FLY);
    private static final Set<PokemonEntity> ON_SERVER = createWeakSet();
    private static final Set<PokemonEntity> ON_CLIENT = createWeakSet();

    private MegaBody() {}

    private static Set<PokemonEntity> createWeakSet() {
        return Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());
    }

    private static Set<PokemonEntity> getTracked(Level level) {
        return level.isClientSide ? ON_CLIENT : ON_SERVER;
    }

    private static @Nullable DrawnBody getBody(PokemonEntity entity) {
        return HANGING_BODIES.get(entity.getExposedSpecies().getResourceIdentifier().getPath());
    }

    public static void tick(PokemonEntity entity) {
        if (getBody(entity) == null) return;
        if (getMegaBody(entity) != null) getTracked(entity.level()).add(entity);
        else getTracked(entity.level()).remove(entity);
    }

    private static @Nullable DrawnBody getMegaBody(PokemonEntity entity) {
        DrawnBody body = getBody(entity);
        if (body != null && entity.getExposedForm().getHitbox().height() > 0
                && entity.getExposedAspects().stream().anyMatch(aspect -> aspect.substring(aspect.indexOf('=') + 1).startsWith("mega"))) {
            return body;
        }
        return null;
    }

    private static double getScale(PokemonEntity entity) {
        return entity.getBbHeight() / entity.getExposedForm().getHitbox().height();
    }

    public static boolean isHanging(@Nullable Entity entity) {
        return entity instanceof PokemonEntity pokemon && getMegaBody(pokemon) != null && !pokemon.isRemoved() && pokemon.isAlive()
                && !pokemon.isVehicle() && HANGING_POSES.contains(pokemon.getCurrentPoseType())
                && !pokemon.getTags().contains(MegaFightTags.IN_FIGHT) && !pokemon.getEntityData().get(PokemonEntity.getUNBATTLEABLE())
                && !RaidUtils.isRaidDimension(pokemon.level()) && getScale(pokemon) > 0;
    }

    // The hanging ones get found by their body in findFirstHit
    public static <T extends Entity> List<T> withoutHanging(Level level, List<T> found) {
        if (getTracked(level).isEmpty() || found.stream().noneMatch(MegaBody::isHanging)) return found;
        List<T> others = new ArrayList<>(found);
        others.removeIf(MegaBody::isHanging);
        return others;
    }

    public static @Nullable Hit findFirstHit(Level level, @Nullable Entity excluded, Vec3 from, Vec3 to, @Nullable AABB searchArea,
            Predicate<? super PokemonEntity> filter, double inflation, boolean canStartInside) {
        Hit first = null;
        for (PokemonEntity entity : getTracked(level)) {
            if (entity == excluded || entity.level() != level || !isHanging(entity) || searchArea != null && !isTouching(entity, searchArea)
                    || !filter.test(entity)) {
                continue;
            }
            Vec3 pos = findHitPos(entity, from, to, inflation, canStartInside);
            if (pos != null && (first == null || pos.distanceToSqr(from) < first.distanceSqr)) {
                first = new Hit(entity, pos, pos.distanceToSqr(from));
            }
        }
        return first;
    }

    private static @Nullable Vec3 findHitPos(PokemonEntity entity, Vec3 from, Vec3 to, double inflation, boolean canStartInside) {
        double scale = getScale(entity);
        double closest = Double.MAX_VALUE;
        Vec3 localFrom = toBodySpace(entity, from, scale), localTo = toBodySpace(entity, to, scale);
        for (AABB part : getMegaBody(entity).boxes) {
            AABB box = part.inflate(inflation / scale);
            if (box.contains(localFrom)) {
                if (canStartInside) return from;
                continue;
            }
            closest = Math.min(closest, box.clip(localFrom, localTo).map(localFrom::distanceToSqr).orElse(Double.MAX_VALUE));
        }
        if (closest == Double.MAX_VALUE) return null;
        return from.lerp(to, Math.sqrt(closest / localFrom.distanceToSqr(localTo)));
    }

    private static Vec3 toBodySpace(PokemonEntity entity, Vec3 point, double scale) {
        float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
        double x = (point.x - entity.getX()) / scale;
        double y = (point.y - entity.getY()) / scale;
        double z = (point.z - entity.getZ()) / scale;
        double cos = Mth.cos(yaw), sin = Mth.sin(yaw);
        return new Vec3(x * cos + z * sin, y, z * cos - x * sin);
    }

    private static boolean isTouching(PokemonEntity entity, AABB searchArea) {
        double scale = getScale(entity);
        float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
        double cos = Mth.cos(yaw), sin = Mth.sin(yaw);
        for (AABB part : getMegaBody(entity).boxes) {
            Vec3 centre = part.getCenter();
            double halfWidth = part.getXsize() / 2;
            double halfLength = part.getZsize() / 2;
            double halfX = (Math.abs(cos) * halfWidth + Math.abs(sin) * halfLength) * scale;
            double halfZ = (Math.abs(sin) * halfWidth + Math.abs(cos) * halfLength) * scale;
            double halfY = part.getYsize() / 2 * scale;
            double x = entity.getX() + (centre.x * cos - centre.z * sin) * scale;
            double y = entity.getY() + centre.y * scale;
            double z = entity.getZ() + (centre.x * sin + centre.z * cos) * scale;
            if (searchArea.intersects(x - halfX, y - halfY, z - halfZ, x + halfX, y + halfY, z + halfZ)) return true;
        }
        return false;
    }

    public static boolean isWithin(@Nullable Entity entity, Vec3 point, double distance) {
        return entity != null && !getTracked(entity.level()).isEmpty() && isHanging(entity)
                && distanceToSqr((PokemonEntity) entity, point) < distance * distance;
    }

    public static double distanceToSqr(PokemonEntity entity, Vec3 point) {
        double scale = getScale(entity);
        Vec3 bodyPos = toBodySpace(entity, point, scale);
        return Arrays.stream(getMegaBody(entity).boxes).mapToDouble(part -> part.distanceToSqr(bodyPos)).min()
                .orElseThrow() * scale * scale;
    }

    // The game would stop drawing it while its body is still on screen
    public static AABB growRenderBox(PokemonEntity entity, AABB box) {
        DrawnBody body = getMegaBody(entity);
        if (body == null) return box;
        double scale = getScale(entity);
        double reach = body.reach * scale;
        return box.minmax(new AABB(entity.getX() - reach, entity.getY() - 0.5 * scale, entity.getZ() - reach, entity.getX() + reach,
                entity.getY() + body.height * scale, entity.getZ() + reach));
    }
}
