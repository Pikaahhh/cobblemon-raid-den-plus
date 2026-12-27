package dev.raiddenplus.megafight;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Finds files in the mod's own jar by the folder they're in, on both sides. */
final class BattleMoveFiles {
    private static final String MOD_ID = "raid_den_plus";
    private static List<ModContainer> addons;

    private BattleMoveFiles() {
    }

    static List<Path> in(String folder, String start) throws IOException {
        List<Path> out = new ArrayList<>(
                list(FabricLoader.getInstance().getModContainer(MOD_ID).flatMap(mod -> mod.findPath(folder)), start));
        for (ModContainer mod : addons()) {
            out.addAll(list(mod.findPath(folder), start));
        }
        return out;
    }

    static @Nullable Path ourFile(String path) {
        return FabricLoader.getInstance().getModContainer(MOD_ID).flatMap(mod -> mod.findPath(path)).orElse(null);
    }

    static List<Path> addonFiles(String path) {
        return addons().stream().map(mod -> mod.findPath(path)).flatMap(Optional::stream).toList();
    }

    private static List<Path> list(Optional<Path> dir, String start) throws IOException {
        if (dir.isEmpty() || !Files.isDirectory(dir.get())) return List.of();
        try (Stream<Path> all = Files.list(dir.get())) {
            return all.filter(p -> p.getFileName().toString().startsWith(start) && p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
    }

    private static synchronized List<ModContainer> addons() {
        if (addons == null) {
            addons = FabricLoader.getInstance().getAllMods().stream().filter(BattleMoveFiles::isAddon).toList();
        }
        return addons;
    }

    private static boolean isAddon(ModContainer mod) {
        return mod.getMetadata()
                .getDependencies()
                .stream()
                .anyMatch(d -> d.getKind() == ModDependency.Kind.DEPENDS && d.getModId().equals(MOD_ID));
    }
}
