package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// How big models actually get drawn, which can be a lot bigger than their hitbox
final class PartnerPlace {
    // How much room a Pokemon takes up. halfWidth is from the hitbox and the rest is how far the model sticks out
    record Size(double halfWidth, double front, double back, double side, double height) {
        boolean isLarge() { return side > LARGE_SIDE || height > LARGE_HEIGHT; }

        Size withoutLimbs() {
            double minLength = halfWidth * CORE_WIDTH_SCALE;
            return new Size(halfWidth, Math.max(minLength, front * CORE_FRONT_SCALE), Math.max(minLength, back * CORE_BACK_SCALE),
                    Math.min(minLength, side), height * BODY_SCALE);
        }
    }

    static final double MAX_HIDDEN = 0.12;
    private static final double LARGE_SIDE = 1;
    private static final double LARGE_HEIGHT = 2.6;
    private static final double BODY_SCALE = 0.85;

    private static final double CORE_WIDTH_SCALE = 1.15;
    private static final double CORE_FRONT_SCALE = 0.7;
    private static final double CORE_BACK_SCALE = 0.5;

    private static final double MAX_HEIGHT_SCALE = 3;
    private static final double MAX_SIDE_SCALE = 5;
    private static final double MAX_LENGTH_SCALE = 8;

    private static final double[] CHECKED_HEIGHTS = {0.1, 0.3, 0.5, 0.7, 0.9};
    private static final double[] CHECKED_SIDES = {-0.7, -0.35, 0, 0.35, 0.7};
    private static final Map<String, Size> DRAWN_SIZES = new ConcurrentHashMap<>();

    private PartnerPlace() {}

    private static String getFormKey(Pokemon pokemon) {
        return pokemon.getSpecies().getResourceIdentifier() + "/" + pokemon.getForm().getName();
    }

    static boolean isKnown(PokemonEntity entity) {
        return DRAWN_SIZES.containsKey(getFormKey(entity.getPokemon()));
    }

    static void saveSize(PokemonEntity entity, double front, double back, double side, double height) {
        double halfWidth = entity.getBbWidth() / 2;
        double hitboxHeight = entity.getBbHeight();
        if (halfWidth > 0.01 && hitboxHeight > 0.01 && Double.isFinite(front + back + side + height)) {
            DRAWN_SIZES.put(getFormKey(entity.getPokemon()),
                    new Size(1, Math.clamp(front / halfWidth, 1, MAX_LENGTH_SCALE), Math.clamp(back / halfWidth, 1, MAX_LENGTH_SCALE),
                    Math.clamp(side / halfWidth, 1, MAX_SIDE_SCALE), Math.clamp(height / hitboxHeight, 1, MAX_HEIGHT_SCALE)));
        }
    }

    static Size getSize(PokemonEntity entity) {
        return getSize(entity.getPokemon(), entity.getBbWidth() / 2, entity.getBbHeight());
    }

    static Size getSize(Pokemon pokemon, double halfWidth, double hitboxHeight) {
        Size drawnSize = DRAWN_SIZES.isEmpty() ? null : DRAWN_SIZES.get(getFormKey(pokemon));
        if (drawnSize == null) return new Size(halfWidth, halfWidth, halfWidth, halfWidth, hitboxHeight);
        return new Size(halfWidth, drawnSize.front * halfWidth, drawnSize.back * halfWidth, drawnSize.side * halfWidth,
                drawnSize.height * hitboxHeight);
    }

    static double getDistanceBeside(Size size) { return BODY_SCALE * (size.front + size.side); }

    static double getHiddenAmount(Vec3 camera, Vec3 boss, Size bossSize, Vec3 pos, float yaw, Size size) {
        double toBossX = boss.x - camera.x, toBossZ = boss.z - camera.z;
        double distance = Math.hypot(toBossX, toBossZ);
        if (distance < 1.0E-3) return 0;
        int hidden = 0;
        for (double heightShare : CHECKED_HEIGHTS) {
            for (double sideShare : CHECKED_SIDES) {
                double sideOffset = sideShare * bossSize.side / distance;
                Vec3 point = new Vec3(boss.x - toBossZ * sideOffset, boss.y + heightShare * bossSize.height, boss.z + toBossX * sideOffset);
                if (isBetween(camera, point, pos, yaw, size)) {
                    hidden++;
                }
            }
        }
        return hidden / (double) (CHECKED_HEIGHTS.length * CHECKED_SIDES.length);
    }

    static boolean isBetween(Vec3 start, Vec3 end, Vec3 pos, float yaw, Size size) {
        return findIntersection(start, end, pos, yaw,
                new Size(size.halfWidth, size.front * BODY_SCALE, size.back * BODY_SCALE, size.side * BODY_SCALE,
                size.height * BODY_SCALE)) <= 1;
    }

    // How far along the line it hits the Pokemon, from 0 to 1. It's 2 if it never does
    static double findIntersection(Vec3 start, Vec3 end, Vec3 pos, float yaw, Size size) {
        double[] localStart = toLocal(start, pos, yaw);
        double[] localEnd = toLocal(end, pos, yaw);
        double[] min = {-size.back, 0, -size.side};
        double[] max = {size.front, size.height, size.side};
        double enter = 0, exit = 1;
        for (int i = 0; i < 3; i++) {
            double length = localEnd[i] - localStart[i];
            if (Math.abs(length) < 1.0E-9) {
                if (localStart[i] < min[i] || localStart[i] > max[i]) return 2;
                continue;
            }

            double toMin = (min[i] - localStart[i]) / length;
            double toMax = (max[i] - localStart[i]) / length;
            enter = Math.max(enter, Math.min(toMin, toMax));
            exit = Math.min(exit, Math.max(toMin, toMax));
            if (enter > exit) return 2;
        }
        return enter;
    }

    private static double[] toLocal(Vec3 point, Vec3 pos, float yaw) {
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        double x = point.x - pos.x, z = point.z - pos.z;
        return new double[]{x * ahead.x + z * ahead.z, point.y - pos.y, -x * ahead.z + z * ahead.x};
    }
}
