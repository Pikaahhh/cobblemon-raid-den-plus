package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Where Bloodmoon Ursaluna's beam leaves from, and its brow turned along that beam. */
public final class Brow {
    private static final String[] DATA = {"ursaluna/brow.json", "ursaluna/brow_atm.json"};
    private static final float MAX_TURN = 28;

    private record Rows(String file, String act, float[] light, String[] bones, float[] shares, float[][] frames) {
    }

    private static final List<Rows> FILES = new ArrayList<>();
    private static final Map<Integer, Entity> TARGETS = new HashMap<>();

    private Brow() {
    }

    static void load(ResourceManager resources) {
        FILES.clear();
        TARGETS.clear();
        for (String path : DATA) {
            try {
                JsonObject o = ClipData.read(resources, RaidDenPlus.id(path));
                JsonObject turned = o.getAsJsonObject("bones");
                String[] bones = turned.keySet().toArray(String[]::new);
                float[] shares = new float[bones.length];
                for (int i = 0; i < bones.length; i++) {
                    shares[i] = turned.get(bones[i]).getAsFloat();
                }
                FILES.add(new Rows(o.get("file").getAsString(), o.get("act").getAsString(), ClipData.floats(o.getAsJsonArray("light")),
                        bones, shares, ClipData.rows(o.getAsJsonArray("frames"))));
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read where Ursaluna's moon hangs ({}), its beam starts at its hitbox", path, ex);
            }
        }
    }

    public static void setTarget(Entity user, @Nullable Entity target) {
        TARGETS.values().removeIf(Entity::isRemoved);
        if (target == null || target == user) {
            TARGETS.remove(user.getId());
        } else {
            TARGETS.put(user.getId(), target);
        }
    }

    public static @Nullable Vec3 at(@Nullable Entity user) {
        if (FILES.isEmpty() || !(user instanceof PokemonEntity e)) return null;
        Rows its = FILES.getFirst();
        for (Rows rows : FILES) {
            if (rows != its && rows.file.equals(BodyActs.fileName(e, rows.act))) its = rows;
        }
        Vector3f v = new Vector3f(its.light).mul(ClipData.pixel(e)).rotateY((180 - e.yBodyRot) * Mth.DEG_TO_RAD);
        return e.position().add(v.x, v.y, v.z);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        Rows its = null;
        for (Rows rows : FILES) {
            if (clip.file.name.equals(rows.file) && clip.clip.name().equals(rows.act)) its = rows;
        }
        if (its == null || !(state.getEntity() instanceof PokemonEntity e)) return;
        float[] row = ClipData.rowAt(its.frames, clip.frame);
        float share = row[0];
        Entity target = share <= 0 ? null : TARGETS.get(e.getId());
        if (target == null || target.isRemoved()) return;
        float turn = turn(its.light, row[1], e, target) * share * strength * Mth.DEG_TO_RAD;
        for (int k = 0; k < its.bones.length; k++) {
            ModelPart[] way = clip.way(model, its.bones[k]);
            if (way != null) way[way.length - 1].xRot -= turn * its.shares[k];
        }
    }

    private static float turn(float[] light, float looks, PokemonEntity e, Entity target) {
        Vec3 off = target.position().subtract(e.position());
        float by = ClipData.pixel(e);
        float ahead = (float) off.horizontalDistance() + light[2] * by;
        float up = (float) off.y + target.getBbHeight() / 2 - light[1] * by;
        return Mth.clamp((float) Mth.atan2(up, Math.max(0.5f, ahead)) * Mth.RAD_TO_DEG - looks, -MAX_TURN, MAX_TURN);
    }
}
