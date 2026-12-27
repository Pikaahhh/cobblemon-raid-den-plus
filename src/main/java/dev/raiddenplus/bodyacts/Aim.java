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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Tips an arm, a head or a cannon up or down in a move's animation so that it points at the target. */
public final class Aim {
    private static final String[] SPECIES = {"inteleon", "slowbro", "decidueye", "genesect"};
    private static final float MAX_TILT = 35;
    private static final int STRENGTH = 0;
    private static final int ANGLE = 1;
    private static final int SHOULDER = 2;
    private static final int TIP = 5;
    private static final int AXES = 8;

    private record Rows(String act, String[] bones, float[][] frames) {
    }

    private static final Map<String, Rows> FILES = new HashMap<>();
    private static final Map<Integer, Entity> TARGETS = new HashMap<>();

    private Aim() {
    }

    static void load(ResourceManager resources) {
        FILES.clear();
        TARGETS.clear();
        for (String species : SPECIES) {
            try {
                JsonObject o = ClipData.read(resources, RaidDenPlus.id(species + "/aim.json"));
                String[] bones = o.getAsJsonArray("bones").asList().stream().map(JsonElement::getAsString).toArray(String[]::new);
                float[][] rows = ClipData.rows(o.getAsJsonArray("frames"), AXES + 3 * bones.length);
                FILES.put(o.get("file").getAsString(), new Rows(o.get("act").getAsString(), bones, rows));
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read what {} points at its target, its shot starts at its hitbox", species, ex);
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
        if (!(user instanceof PokemonEntity e) || !(ClipData.playing(e) instanceof BodyClip clip)) return null;
        float[] row = row(clip);
        if (row == null) return null;
        return ClipData.inWorld(e, tip(row, tilt(row, e, partial)), partial);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        if (!(state.getEntity() instanceof PokemonEntity e)) return;
        float[] row = row(clip);
        if (row == null || row[STRENGTH] <= 0) return;
        String[] bones = FILES.get(clip.file.name).bones;
        float by = tilt(row, e, 1) * strength * Mth.DEG_TO_RAD;
        for (int i = 0; i < bones.length; i++) {
            ModelPart[] way = clip.way(model, bones[i]);
            if (way == null) continue;
            ModelPart part = way[way.length - 1];
            int k = AXES + 3 * i;
            Vector3f axis = new Vector3f(-row[k], -row[k + 1], row[k + 2]).normalize();
            Vector3f turned = new Quaternionf().rotationAxis(by, axis)
                    .mul(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot))
                    .getEulerAnglesZYX(new Vector3f());
            part.setRotation(turned.x, turned.y, turned.z);
        }
    }

    private static float @Nullable [] row(BodyClip clip) {
        Rows its = FILES.get(clip.file.name);
        if (its == null || its.frames.length < 2 || !clip.clip.name().equals(its.act)) return null;
        return ClipData.rowAt(its.frames, clip.frame);
    }

    private static float tilt(float[] row, PokemonEntity e, float partial) {
        Entity target = row[STRENGTH] <= 0 ? null : TARGETS.get(e.getId());
        if (target == null || target.isRemoved()) return 0;
        Vec3 off = target.getPosition(partial).subtract(e.getPosition(partial));
        float by = ClipData.pixel(e);
        return tilt(row, (float) (off.horizontalDistance() - 0.4 * target.getBbWidth()) / by,
                (float) (off.y + target.getBbHeight() / 2) / by);
    }

    private static float tilt(float[] row, float ahead, float high) {
        float up = 0;
        for (int i = 0; i < 4; i++) {
            Vector3f tip = tip(row, up);
            up = Mth.clamp((float) Mth.atan2(high - tip.y, Math.max(8, ahead + tip.z)) * Mth.RAD_TO_DEG - row[ANGLE], -MAX_TILT, MAX_TILT);
        }
        return up * row[STRENGTH];
    }

    private static Vector3f tip(float[] row, float up) {
        float sin = Mth.sin(up * Mth.DEG_TO_RAD);
        float cos = Mth.cos(up * Mth.DEG_TO_RAD);
        float y = row[TIP + 1] - row[SHOULDER + 1];
        float z = row[TIP + 2] - row[SHOULDER + 2];
        return new Vector3f(row[TIP], row[SHOULDER + 1] + y * cos - z * sin, row[SHOULDER + 2] + y * sin + z * cos);
    }
}
