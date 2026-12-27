package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** The points that beams and light leave from on models that have none there, such as Eternatus's core. */
public final class Core {
    private static final ResourceLocation PLACES = RaidDenPlus.id("body_acts/core.json");
    private static final Map<String, Vector3f[]> CLIPS = new HashMap<>();
    private static final String ETERNAMAX = "eternamax";
    private static final String ETERNAMAX_FILE = "eternatus_eternamax/";
    private static final double TALL = 2;
    private static final double WIDE = 0.9;

    private Core() {
    }

    static void load(ResourceManager resources) {
        CLIPS.clear();
        try {
            ClipData.readPoints(resources, PLACES, CLIPS);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read where Eternatus's core is, its beams start at its head", e);
        }
    }

    static @Nullable String clipReaching(@Nullable Entity user, @Nullable Entity target, String move) {
        if (!(user instanceof PokemonEntity e) || target == null || !e.getPokemon().getAspects().contains(ETERNAMAX)) return null;
        float size = ClipData.scale(e);
        double distance = Math.hypot(target.getX() - e.getX(), target.getZ() - e.getZ());
        if (target.getBbHeight() > TALL * size) distance -= target.getBbWidth() / 2 + WIDE * size;
        String best = null;
        String nearest = null;
        double far = -1;
        double near = Double.MAX_VALUE;
        for (Map.Entry<String, Vector3f[]> clip : CLIPS.entrySet()) {
            String name = clip.getKey().startsWith(ETERNAMAX_FILE) ? clip.getKey().substring(ETERNAMAX_FILE.length()) : "";
            if (!name.equals(move) && !name.startsWith(move + "_")) continue;
            double reach = Double.MAX_VALUE;
            for (Vector3f point : clip.getValue()) {
                reach = Math.min(reach, -point.z * size / 16);
            }
            if (reach <= distance && reach > far) {
                far = reach;
                best = name;
            }
            if (reach < near) {
                near = reach;
                nearest = name;
            }
        }
        if (best == null) best = nearest;
        return best == null || best.equals(move) ? null : best;
    }

    public static @Nullable Vec3 at(@Nullable Entity user, float partial) {
        return ClipData.pointAt(user, CLIPS, partial);
    }
}
