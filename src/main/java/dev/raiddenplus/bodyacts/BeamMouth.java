package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import dev.raiddenplus.bodyacts.ClipData.Turning;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

public final class BeamMouth {
    private static final int FIRST_JOINT = 2; // Where the neck bones start in a row, after how far it bends and the mouth's own angle
    private static final Map<String, Turning> NECKS = new HashMap<>();

    private BeamMouth() {}

    static void load(ResourceManager resources) {
        NECKS.clear();
        for (String species : List.of("hydrapple", "hydrapple_atm", "farigiraf", "dipplin", "dipplin_atm", "appletun", "appletun_atm",
                "dialga")) {
            ClipData.load(resources, species + "/maw.json",
                    "Couldn't read where the beam of " + species + " leaves it, it starts at its hitbox", json -> {
                        String[] bones = ClipData.toStrings(json.getAsJsonArray("bones"));
                        Map<String, float[][]> clips = new HashMap<>();
                        for (Map.Entry<String, JsonElement> clip : json.getAsJsonObject("acts").entrySet()) {
                            clips.put(clip.getKey(), ClipData.toRows(clip.getValue().getAsJsonArray(), FIRST_JOINT + 2 * bones.length + 3));
                        }
                        NECKS.put(json.get("file").getAsString(), new Turning(bones, clips));
                    });
        }
    }

    public static @Nullable Vec3 getPos(@Nullable Entity user, float partialTick) {
        if (!(user instanceof PokemonEntity entity)) return null;
        if (ClipData.getPlayingClip(entity) instanceof BodyClip clip) {
            float[] row = Turning.getRow(NECKS, clip);
            if (row == null) return null;
            Vector3f restPos = computeMouthPos(NECKS.get(clip.file.name).clips().get(clip.clip.name())[0], 0);
            return ClipData.toWorldPos(entity, restPos.lerp(computeMouthPos(row, computeTilt(row, entity, partialTick)), clip.shownStrength),
                    partialTick);
        }
        String[] upcoming = BodyActs.getUpcomingClip(entity);
        Turning turning = upcoming == null ? null : NECKS.get(upcoming[0]);
        float[][] rows = turning == null ? null : turning.clips().get(upcoming[1]);
        if (rows == null) return null;
        return ClipData.toWorldPos(entity, computeMouthPos(rows[0], 0), partialTick);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        if (!(state.getEntity() instanceof PokemonEntity entity) || !(Turning.getRow(NECKS, clip) instanceof float[] row) || row[0] <= 0) {
            return;
        }
        String[] bones = NECKS.get(clip.file.name).bones();
        float tiltPerBone = computeTilt(row, entity, 1) * strength / bones.length * Mth.DEG_TO_RAD;
        for (String bone : bones) if (clip.getPart(model, bone) instanceof ModelPart part) part.xRot -= tiltPerBone;
    }

    private static float computeTilt(float[] row, PokemonEntity entity, float partialTick) {
        return ClipData.computeTilt(row, entity, partialTick, 0, 30, tilt -> computeMouthPos(row, tilt));
    }

    private static Vector3f computeMouthPos(float[] row, float tilt) {
        int mouthIndex = row.length - 3;
        int jointCount = (mouthIndex - FIRST_JOINT) / 2;
        float mouthY = row[mouthIndex + 1], mouthZ = row[mouthIndex + 2];
        float sin = Mth.sin(tilt / jointCount * Mth.DEG_TO_RAD);
        float cos = Mth.cos(tilt / jointCount * Mth.DEG_TO_RAD);
        for (int joint = mouthIndex - 2; joint >= FIRST_JOINT; joint -= 2) {
            float y = mouthY - row[joint], z = mouthZ - row[joint + 1];
            mouthY = row[joint] + y * cos - z * sin;
            mouthZ = row[joint + 1] + y * sin + z * cos;
        }
        return new Vector3f(row[mouthIndex], mouthY, mouthZ);
    }
}
