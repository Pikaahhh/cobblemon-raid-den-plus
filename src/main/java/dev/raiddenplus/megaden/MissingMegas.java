package dev.raiddenplus.megaden;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class MissingMegas {
    private static final String NEEDS_MEGA_KEY = "needs_mega";
    private static @Nullable ResourceManager resources;

    public static void setResources(@Nullable ResourceManager resourceManager) {
        resources = resourceManager;
    }

    public static boolean isMegaMissing(ResourceLocation boss, JsonObject file) {
        if (!file.has(NEEDS_MEGA_KEY) || resources == null) return false;
        JsonElement required = file.get(NEEDS_MEGA_KEY);
        for (JsonElement element : required.isJsonArray() ? required.getAsJsonArray().asList() : List.of(required)) {
            ResourceLocation stone = null;
            if (element.isJsonPrimitive()) stone = ResourceLocation.tryParse(element.getAsString());
            if (stone != null && resources.getResource(stone.withPath("mega_showdown/mega/" + stone.getPath() + ".json")).isPresent()) {
                return false;
            }
        }
        return true;
    }
}
