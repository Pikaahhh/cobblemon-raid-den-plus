package dev.raiddenplus.megafight;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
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
    private static List<IModInfo> addons;

    private BattleMoveFiles() {}

    private static Optional<Path> findFile(IModFileInfo mod, String path) {
        return Optional.of(mod.getFile().findResource(path.split("/"))).filter(Files::exists);
    }

    private static Optional<Path> findOurs(String path) {
        return findFile(ModList.get().getModFileById(MOD_ID), path);
    }

    static @Nullable Path getOurFile(String path) { return findOurs(path).orElse(null); }

    static List<Path> getAddonFiles(String path) {
        return getAddons().stream().flatMap(mod -> findFile(mod.getOwningFile(), path).stream()).toList();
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

    private static synchronized List<IModInfo> getAddons() {
        if (addons == null) {
            addons = ModList.get().getMods().stream().filter(mod -> mod.getDependencies().stream()
                    .anyMatch(d -> d.getType() == IModInfo.DependencyType.REQUIRED && d.getModId().equals(MOD_ID))).toList();
        }
        return addons;
    }
}
