package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.ClipData.Turning;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.*;

public final class Aim {
    private static final int SHOULDER = 2;
    private static final int TIP = 5;
    // How Pokemon like Inteleon point at what they're shooting. A row is how much it aims, its own angle, the shoulder and the tip
    private static final int FIRST_AXIS = 8;
    private static final Map<String, Turning> AIMS = new HashMap<>();

    private Aim() {}

    static void load(ResourceManager resources) {
        AIMS.clear();
        for (String species : List.of("inteleon", "slowbro", "decidueye", "genesect")) {
            ClipData.load(resources, species + "/aim.json",
                    "Couldn't read what " + species + " points at its target, its shot starts at its hitbox", json -> {
                        String[] bones = ClipData.toStrings(json.getAsJsonArray("bones"));
                        float[][] rows = ClipData.toRows(json.getAsJsonArray("frames"), FIRST_AXIS + 3 * bones.length);
                        AIMS.put(json.get("file").getAsString(), new Turning(bones, Map.of(json.get("act").getAsString(), rows)));
                    });
        }
    }

    public static @Nullable Vec3 getTipPosition(@Nullable Entity user, float partialTick) {
        if (!(user instanceof PokemonEntity entity) || !(ClipData.getPlayingClip(entity) instanceof BodyClip clip)
                || !(Turning.getRow(AIMS, clip) instanceof float[] row)) {
            return null;
        }
        return ClipData.toWorldPos(entity, getTip(row, getTilt(row, entity, partialTick)), partialTick);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        if (!(state.getEntity() instanceof PokemonEntity entity) || !(Turning.getRow(AIMS, clip) instanceof float[] row) || row[0] <= 0) {
            return;
        }
        String[] bones = AIMS.get(clip.file.name).bones();
        float angle = getTilt(row, entity, 1) * strength * Mth.DEG_TO_RAD;
        for (int i = 0; i < bones.length; i++) {
            ModelPart part = clip.getPart(model, bones[i]);
            if (part == null) continue;
            int axisStart = FIRST_AXIS + 3 * i;
            Vector3f axis = new Vector3f(-row[axisStart], -row[axisStart + 1], row[axisStart + 2]).normalize();
            // Quaternionf gets these angles wrong in the JOML that 1.21.1 uses
            Vector3f turned = new Matrix3f().rotation(angle, axis).rotateZYX(part.zRot, part.yRot, part.xRot)
                    .getEulerAnglesZYX(new Vector3f());
            part.setRotation(turned.x, turned.y, turned.z);
        }
    }

    private static float getTilt(float[] row, PokemonEntity entity, float partialTick) {
        return ClipData.computeTilt(row, entity, partialTick, 0.4, 35, tilt -> getTip(row, tilt));
    }

    private static Vector3f getTip(float[] row, float tilt) {
        float sin = Mth.sin(tilt * Mth.DEG_TO_RAD), cos = Mth.cos(tilt * Mth.DEG_TO_RAD);
        float y = row[TIP + 1] - row[SHOULDER + 1], z = row[TIP + 2] - row[SHOULDER + 2];
        return new Vector3f(row[TIP], row[SHOULDER + 1] + y * cos - z * sin, row[SHOULDER + 2] + y * sin + z * cos);
    }
}
