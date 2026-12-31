package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public final class ElectroDrift {
    private static String file = "";
    private static String clipName = "";
    private static float[][] frames = {};

    private ElectroDrift() {}

    static void load(ResourceManager resources) {
        frames = new float[0][];
        ClipData.load(resources, "drift/miraidon_way.json", "Couldn't read the way of Miraidon's wheel, it stays at its feet", json -> {
            float[][] rows = ClipData.toRows(json.getAsJsonArray("frames"), 3);
            file = json.get("file").getAsString();
            clipName = json.get("act").getAsString();
            frames = rows;
        });
    }

    public static float @Nullable [] getOffset(Entity user, float partialTick) {
        if (frames.length < 2 || !(user instanceof PokemonEntity entity) || !(ClipData.getPlayingClip(entity) instanceof BodyClip clip)
                || !clip.isClip(file, clipName)) {
            return null;
        }
        Vector3f offset = new Vector3f(ClipData.getRowAt(frames, clip.frame)).mul(ClipData.getPixelSize(entity))
                .sub(0, entity.getBbHeight() / 2, 0);
        ClipData.turnWithBody(entity, offset.mul(clip.shownStrength), partialTick);
        return new float[]{offset.x, offset.y, offset.z};
    }
}
