package dev.raiddenplus.megaden;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Leaves out Mega bosses whose Mega Stone comes from a pack that isn't installed. */
public final class MegaNeeds {
    private static final String KEY = "needs_mega";
    private static @Nullable ResourceManager reading;

    private MegaNeeds() {
    }

    public static void reading(@Nullable ResourceManager from) {
        reading = from;
    }

    public static boolean missing(ResourceLocation boss, JsonObject file) {
        if (!file.has(KEY) || reading == null) return false;
        JsonElement needs = file.get(KEY);
        for (JsonElement any : needs.isJsonArray() ? needs.getAsJsonArray().asList() : List.of(needs)) {
            ResourceLocation stone = ResourceLocation.tryParse(any.getAsString());
            if (stone != null && reading.getResource(stone.withPath("mega_showdown/mega/" + stone.getPath() + ".json")).isPresent())
                return false;
        }
        RaidDenPlus.LOGGER.debug("{} was left out, there's no {}", boss, needs);
        return true;
    }
}
