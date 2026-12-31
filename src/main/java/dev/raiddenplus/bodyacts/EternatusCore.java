package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

public final class EternatusCore {
    private static final Map<String, Vector3f[]> POINTS = new HashMap<>();
    private static final String ETERNAMAX = "eternatus_eternamax/";

    private EternatusCore() {}

    static void load(ResourceManager resources) {
        ClipData.loadPoints(resources, "body_acts/core.json",
                "Couldn't read where Eternatus's core is, its beams start at its head", POINTS);
    }

    public static @Nullable Vec3 getPos(@Nullable Entity user, float partialTick) {
        return ClipData.getPointPos(user, POINTS, partialTick);
    }

    static @Nullable String findClosestClip(@Nullable Entity user, @Nullable Entity target, String move) {
        if (!(user instanceof PokemonEntity entity) || target == null || !entity.getPokemon().getAspects().contains("eternamax")) {
            return null;
        }

        float size = ClipData.getScale(entity);
        double distance = Math.hypot(target.getX() - entity.getX(), target.getZ() - entity.getZ());
        if (target.getBbHeight() > 2.0 * size) distance -= target.getBbWidth() / 2 + 0.9 * size;
        String best = null, nearest = null;
        double bestReach = -1;
        double nearestReach = Double.MAX_VALUE;
        for (Map.Entry<String, Vector3f[]> clip : POINTS.entrySet()) {
            String name = clip.getKey().startsWith(ETERNAMAX) ? clip.getKey().substring(ETERNAMAX.length()) : "";
            if (!name.equals(move) && !name.startsWith(move + "_")) continue;
            double reach = Double.MAX_VALUE;
            for (Vector3f point : clip.getValue()) reach = Math.min(reach, -point.z * size / 16);
            if (reach <= distance && reach > bestReach) {
                bestReach = reach;
                best = name;
            }
            if (reach < nearestReach) {
                nearestReach = reach;
                nearest = name;
            }
        }

        if (best == null) best = nearest;
        if (best == null || best.equals(move)) return null;
        return best;
    }
}
