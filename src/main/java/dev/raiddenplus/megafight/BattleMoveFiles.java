package dev.raiddenplus.megafight;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

// Reads our files and any addon's straight out of the mod jars. That way the server and client both have them without data packs
final class BattleMoveFiles {
    private static final String MOD_ID = "raid_den_plus";
    private static List<ModContainer> addons;

    private BattleMoveFiles() {}

    private static Optional<Path> findOurs(String path) {
        return FabricLoader.getInstance().getModContainer(MOD_ID).flatMap(mod -> mod.findPath(path));
    }

    static @Nullable Path getOurFile(String path) { return findOurs(path).orElse(null); }

    static List<Path> getAddonFiles(String path) {
        return getAddons().stream().flatMap(mod -> mod.findPath(path).stream()).toList();
    }

    // If one entry is broken the others should still load
    static <T> Map<String, T> readWithAddons(String path, Function<JsonObject, T> reader) {
        return readWithAddons(path, (id, json) -> reader.apply(json));
    }

    static <T> Map<String, T> readWithAddons(String path, BiFunction<String, JsonObject, T> reader) {
        Map<String, T> entries = new HashMap<>();
        try (InputStream stream = AddonFiles.openOurs(path)) {
            JsonObject ours;
            if (stream == null) ours = new JsonObject();
            else ours = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            AddonFiles.merge(path, ours, false).asMap().forEach((id, element) -> {
                try {
                    entries.put(id, reader.apply(id, element.getAsJsonObject()));
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't read \"{}\" in {}, so it's left out", id, path, e);
                }
            });
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}", path, e);
        }
        return entries;
    }

    static List<Path> listJsonFiles(String folder, String prefix) throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path directory : Stream.concat(findOurs(folder).stream(), getAddonFiles(folder).stream()).filter(Files::isDirectory)
                .toList()) {
            try (Stream<Path> paths = Files.list(directory)) {
                paths.filter(path -> path.getFileName().toString().startsWith(prefix) && path.toString().endsWith(".json")).sorted()
                        .forEach(files::add);
            }
        }
        return files;
    }

    private static synchronized List<ModContainer> getAddons() {
        if (addons == null) {
            addons = FabricLoader.getInstance().getAllMods().stream()
                    .filter(mod -> mod.getMetadata().getDependencies().stream()
                    .anyMatch(dependency -> dependency.getKind() == ModDependency.Kind.DEPENDS
                    && dependency.getModId().equals(MOD_ID))).toList();
        }
        return addons;
    }
}
