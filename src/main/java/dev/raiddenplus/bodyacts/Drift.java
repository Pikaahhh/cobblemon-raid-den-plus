package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;

/** Where the middle of Miraidon's body is during Electro Drift. */
public final class Drift {
    private static final ResourceLocation WAY = RaidDenPlus.id("drift/miraidon_way.json");

    private static String file = "";
    private static String act = "";
    private static float[][] frames = {};

    private Drift() {
    }

    static void load(ResourceManager resources) {
        frames = new float[0][];
        try {
            JsonObject o = ClipData.read(resources, WAY);
            float[][] way = ClipData.rows(o.getAsJsonArray("frames"), 3);
            file = o.get("file").getAsString();
            act = o.get("act").getAsString();
            frames = way;
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Couldn't read the way of Miraidon's wheel, it stays at its feet", ex);
        }
    }

    public static float @Nullable [] offset(Entity user, float partial) {
        if (frames.length < 2 || !(user instanceof PokemonEntity e) || !(ClipData.playing(e) instanceof BodyClip clip)) return null;
        if (!clip.file.name.equals(file) || !clip.clip.name().equals(act)) return null;
        Vector3f moved = new Vector3f(ClipData.rowAt(frames, clip.frame)).mul(ClipData.pixel(e))
                .sub(0, e.getBbHeight() / 2, 0)
                .mul(clip.shown);
        ClipData.facing(e, moved, partial);
        return new float[]{moved.x, moved.y, moved.z};
    }
}
