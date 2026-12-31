package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonObject;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

public final class UrsalunaBeam {
    private record BrowClip(String file, String act, float[] lightPosition, Map<String, Float> bones, float[][] frames) {}

    private static final List<BrowClip> BROWS = new ArrayList<>();
    private static final Map<Integer, Entity> TARGETS = new HashMap<>();

    private UrsalunaBeam() {}

    static void load(ResourceManager resources) {
        BROWS.clear();
        TARGETS.clear();
        for (String path : List.of("ursaluna/brow.json", "ursaluna/brow_atm.json")) {
            ClipData.load(resources, path, "Couldn't read where Ursaluna's moon hangs (" + path
                    + "), its beam starts at its hitbox", json -> {
                JsonObject bonesJson = json.getAsJsonObject("bones");
                Map<String, Float> bones = new LinkedHashMap<>();
                for (String bone : bonesJson.keySet()) bones.put(bone, bonesJson.get(bone).getAsFloat());
                BROWS.add(new BrowClip(json.get("file").getAsString(), json.get("act").getAsString(),
                        ClipData.toFloats(json.getAsJsonArray("light")), bones, ClipData.toRows(json.getAsJsonArray("frames"))));
            });
        }
    }

    public static void setTarget(Entity user, @Nullable Entity target) {
        ClipData.setTarget(TARGETS, user, target);
    }

    public static @Nullable Vec3 getLightPosition(@Nullable Entity user) {
        if (BROWS.isEmpty() || !(user instanceof PokemonEntity entity)) return null;
        BrowClip match = BROWS.getFirst();
        for (BrowClip brow : BROWS) if (brow.file.equals(BodyActs.getFileName(entity, brow.act))) match = brow;
        Vector3f offset = new Vector3f(match.lightPosition).mul(ClipData.getPixelSize(entity))
                .rotateY((180 - entity.yBodyRot) * Mth.DEG_TO_RAD);
        return entity.position().add(offset.x, offset.y, offset.z);
    }

    static void turnBones(BodyClip clip, PosableModel model, PosableState state, float strength) {
        BrowClip match = null;
        for (BrowClip brow : BROWS) if (clip.isClip(brow.file, brow.act)) match = brow;
        if (match == null || !(state.getEntity() instanceof PokemonEntity entity)) return;

        float[] row = ClipData.getRowAt(match.frames, clip.frame);
        Entity target = row[0] <= 0 ? null : TARGETS.get(entity.getId());
        if (target == null || target.isRemoved()) return;
        Vec3 offset = target.position().subtract(entity.position());
        float pixelSize = ClipData.getPixelSize(entity);
        float ahead = (float) offset.horizontalDistance() + match.lightPosition[2] * pixelSize;
        float up = (float) offset.y + target.getBbHeight() / 2 - match.lightPosition[1] * pixelSize;
        float angle = (float) Mth.atan2(up, Math.max(0.5f, ahead)) * Mth.RAD_TO_DEG;
        float turn = Mth.clamp(angle - row[1], -28, 28) * row[0] * strength * Mth.DEG_TO_RAD;
        match.bones.forEach((bone, share) -> {
            if (clip.getPart(model, bone) instanceof ModelPart part) part.xRot -= turn * share;
        });
    }
}
