package dev.raiddenplus.megafight;

import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

final class AddonFiles {
    private AddonFiles() {}

    static JsonObject read(String path, boolean sections) {
        try (Reader reader = Files.newBufferedReader(BattleMoveFiles.getOurFile(getJarPath(path)))) {
            return merge(path, JsonParser.parseReader(reader).getAsJsonObject(), sections);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonObject merge(String path, JsonObject ours, boolean sections) {
        for (Path file : BattleMoveFiles.getAddonFiles(getJarPath(path))) {
            try (Reader reader = Files.newBufferedReader(file)) {
                for (Map.Entry<String, JsonElement> entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    JsonElement ourElement = ours.get(entry.getKey());
                    if (ourElement == null) ours.add(entry.getKey(), entry.getValue());
                    else if (sections && ourElement.isJsonArray()) ourElement.getAsJsonArray().addAll(entry.getValue().getAsJsonArray());
                    else if (sections && ourElement.isJsonObject()) {
                        addMissing(ourElement.getAsJsonObject(), entry.getValue().getAsJsonObject(), entry.getKey().equals("trees"));
                    }
                }
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read an addon's {}", path, e);
            }
        }
        return ours;
    }

    private static void addMissing(JsonObject ours, JsonObject theirs, boolean hasSubsections) {
        theirs.asMap().forEach((key, element) -> {
            if (hasSubsections && ours.has(key)) addMissing(ours.getAsJsonObject(key), element.getAsJsonObject(), false);
            else ours.asMap().putIfAbsent(key, element);
        });
    }

    static void forEachEntry(String path, JsonObject entries, BiConsumer<String, JsonElement> reader) {
        entries.asMap().forEach((id, element) -> {
            try {
                reader.accept(id, element);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read \"{}\" in {}, so it's left out", id, path, e);
            }
        });
    }

    static Stream<JsonElement> streamList(JsonObject json, String key) {
        if (json.has(key)) return json.getAsJsonArray(key).asList().stream();
        return Stream.of();
    }

    static @Nullable InputStream openOurs(String path) throws IOException {
        return open(BattleMoveFiles.getOurFile(getJarPath(path)));
    }

    static @Nullable InputStream open(String path) throws IOException { return open(findFirst(path)); }

    private static @Nullable InputStream open(@Nullable Path file) throws IOException {
        if (file == null) return null;
        return Files.newInputStream(file);
    }

    static boolean has(String path) { return findFirst(path) != null; }

    private static @Nullable Path findFirst(String path) {
        Path ours = BattleMoveFiles.getOurFile(getJarPath(path));
        if (ours != null) return ours;
        return BattleMoveFiles.getAddonFiles(getJarPath(path)).stream().findFirst().orElse(null);
    }

    private static String getJarPath(String path) { return path.substring(1); }
}
