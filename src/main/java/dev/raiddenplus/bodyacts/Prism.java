package dev.raiddenplus.bodyacts;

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

/** Where Necrozma's light gathers and leaves it. */
public final class Prism {
    private static final ResourceLocation PLACES = RaidDenPlus.id("body_acts/prism.json");
    private static final Map<String, Vector3f[]> CLIPS = new HashMap<>();

    private Prism() {
    }

    static void load(ResourceManager resources) {
        CLIPS.clear();
        try {
            ClipData.readPoints(resources, PLACES, CLIPS);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read where Necrozma's prism is, its light starts at half its height", e);
        }
    }

    public static @Nullable Vec3 at(@Nullable Entity user, float partial) {
        return ClipData.pointAt(user, CLIPS, partial);
    }
}
