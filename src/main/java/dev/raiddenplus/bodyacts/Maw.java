package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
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
import java.util.HashMap;
import java.util.Map;

/** Where a beam leaves a mouth, on models that have no point for it. */
public final class Maw {
    private static final String[] SPECIES = {"hydrapple", "hydrapple_atm", "farigiraf", "dipplin", "dipplin_atm", "appletun",
            "appletun_atm", "dialga"};
    private static final float MAX_TURN = 30;
    private static final int STRENGTH = 0;
    private static final int ANGLE = 1;
    private static final int JOINTS = 2;

    private record Rows(String[] bones, Map<String, float[][]> acts) {
    }

    private static final Map<String, Rows> FILES = new HashMap<>();
    private static final Map<Integer, Entity> TARGETS = new HashMap<>();

    private Maw() {
    }

    static void load(ResourceManager resources) {
        FILES.clear();
        TARGETS.clear();
        for (String species : SPECIES) {
            try {
                JsonObject o = ClipData.read(resources, RaidDenPlus.id(species + "/maw.json"));
                String[] bones = o.getAsJsonArray("bones").asList().stream().map(JsonElement::getAsString).toArray(String[]::new);
                Map<String, float[][]> acts = new HashMap<>();
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("acts").entrySet()) {
                    acts.put(e.getKey(), ClipData.rows(e.getValue().getAsJsonArray(), JOINTS + 2 * bones.length + 3));
                }
                FILES.put(o.get("file").getAsString(), new Rows(bones, acts));
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read where the beam of {} leaves it, it starts at its hitbox", species, ex);
            }
        }
    }

    static void setTarget(Entity user, @Nullable Entity target) {
        TARGETS.values().removeIf(Entity::isRemoved);
        if (target == null || target == user) {
            TARGETS.remove(user.getId());
        } else {
            TARGETS.put(user.getId(), target);
        }
    }

    public static @Nullable Vec3 at(@Nullable Entity user, float partial) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state)) return null;
        Vector3f v;
        if (ClipData.playing(state) instanceof BodyClip clip) {
            float[] row = row(clip);
            if (row == null) return null;
            v = new Vector3f(mouth(row, turn(row, e, partial)));
            v = new Vector3f(mouth(FILES.get(clip.file.name).acts.get(clip.clip.name())[0], 0)).lerp(v, clip.shown);
        } else {
            String[] its = BodyActs.upcoming(e);
            Rows rows = its == null ? null : FILES.get(its[0]);
            float[][] all = rows == null ? null : rows.acts.get(its[1]);
            if (all == null) return null;
            v = new Vector3f(mouth(all[0], 0));
        }
        return ClipData.inWorld(e, v, partial);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        if (!(state.getEntity() instanceof PokemonEntity e)) return;
        float[] row = row(clip);
        if (row == null || row[STRENGTH] <= 0) return;
        String[] bones = FILES.get(clip.file.name).bones;
        float each = turn(row, e, 1) * strength / bones.length * Mth.DEG_TO_RAD;
        for (String bone : bones) {
            ModelPart[] way = clip.way(model, bone);
            if (way != null) way[way.length - 1].xRot -= each;
        }
    }

    private static float @Nullable [] row(BodyClip clip) {
        Rows its = FILES.get(clip.file.name);
        float[][] rows = its == null ? null : its.acts.get(clip.clip.name());
        if (rows == null || rows.length < 2) return null;
        return ClipData.rowAt(rows, clip.frame);
    }

    private static float turn(float[] row, PokemonEntity e, float partial) {
        Entity target = row[STRENGTH] <= 0 ? null : TARGETS.get(e.getId());
        if (target == null || target.isRemoved()) return 0;
        Vec3 off = target.getPosition(partial).subtract(e.getPosition(partial));
        float by = ClipData.pixel(e);
        return turn(row, (float) off.horizontalDistance() / by, (float) (off.y + target.getBbHeight() / 2) / by);
    }

    private static float turn(float[] row, float ahead, float high) {
        float turn = 0;
        for (int i = 0; i < 4; i++) {
            float[] mouth = mouth(row, turn);
            turn = Mth.clamp((float) Mth.atan2(high - mouth[1], Math.max(8, ahead + mouth[2])) * Mth.RAD_TO_DEG - row[ANGLE], -MAX_TURN,
                    MAX_TURN);
        }
        return turn * row[STRENGTH];
    }

    private static float[] mouth(float[] row, float turn) {
        int n = (row.length - JOINTS - 3) / 2;
        int at = JOINTS + 2 * n;
        if (n == 0) return new float[]{row[at], row[at + 1], row[at + 2]};
        float sin = Mth.sin(turn / n * Mth.DEG_TO_RAD);
        float cos = Mth.cos(turn / n * Mth.DEG_TO_RAD);
        float up = row[at + 1];
        float ahead = row[at + 2];
        for (int j = n - 1; j >= 0; j--) {
            float y = up - row[JOINTS + 2 * j];
            float z = ahead - row[JOINTS + 2 * j + 1];
            up = row[JOINTS + 2 * j] + y * cos - z * sin;
            ahead = row[JOINTS + 2 * j + 1] + y * sin + z * cos;
        }
        return new float[]{row[at], up, ahead};
    }
}
