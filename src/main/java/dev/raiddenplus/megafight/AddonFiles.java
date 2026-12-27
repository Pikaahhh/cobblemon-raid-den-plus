package dev.raiddenplus.megafight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Reads what addons add to the mod's own files. */
final class AddonFiles {
    private AddonFiles() {
    }

    static JsonObject merge(String path, JsonObject ours, boolean sections) {
        for (Path file : BattleMoveFiles.addonFiles(inJar(path))) {
            try (Reader in = Files.newBufferedReader(file)) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                    JsonElement own = ours.get(e.getKey());
                    if (own == null) {
                        ours.add(e.getKey(), e.getValue());
                    } else if (sections && own.isJsonArray()) {
                        own.getAsJsonArray().addAll(e.getValue().getAsJsonArray());
                    } else if (sections && own.isJsonObject()) {
                        addMissing(own.getAsJsonObject(), e.getValue().getAsJsonObject());
                    }
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read an addon's {}", path, e);
            }
        }
        return ours;
    }

    private static void addMissing(JsonObject ours, JsonObject theirs) {
        for (Map.Entry<String, JsonElement> e : theirs.entrySet()) {
            if (!ours.has(e.getKey())) ours.add(e.getKey(), e.getValue());
        }
    }

    static @Nullable InputStream openOurs(String path) throws IOException {
        Path file = BattleMoveFiles.ourFile(inJar(path));
        return file == null ? null : Files.newInputStream(file);
    }

    static @Nullable InputStream open(String path) throws IOException {
        InputStream ours = openOurs(path);
        if (ours != null) return ours;
        List<Path> theirs = BattleMoveFiles.addonFiles(inJar(path));
        return theirs.isEmpty() ? null : Files.newInputStream(theirs.getFirst());
    }

    static boolean has(String path) {
        return BattleMoveFiles.ourFile(inJar(path)) != null || !BattleMoveFiles.addonFiles(inJar(path)).isEmpty();
    }

    private static String inJar(String path) {
        return path.substring(1);
    }
}
