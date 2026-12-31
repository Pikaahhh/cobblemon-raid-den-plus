package dev.raiddenplus.bodyacts;

import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

public final class NecrozmaPrism {
    private static final Map<String, Vector3f[]> POINTS = new HashMap<>();

    private NecrozmaPrism() {}

    static void load(ResourceManager resources) {
        ClipData.loadPoints(resources, "body_acts/prism.json",
                "Couldn't read where Necrozma's prism is, its light starts at half its height", POINTS);
    }

    public static @Nullable Vec3 getPos(@Nullable Entity user, float partialTick) {
        return ClipData.getPointPos(user, POINTS, partialTick);
    }
}
