package dev.raiddenplus.megafight;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Finds files in the mod's own jar by the folder they're in, on both sides. */
final class BattleMoveFiles {
    private BattleMoveFiles() {
    }

    static List<Path> in(String folder, String start) throws IOException {
        Path dir = FabricLoader.getInstance().getModContainer("raid_den_plus").flatMap(mod -> mod.findPath(folder)).orElse(null);
        if (dir == null || !Files.isDirectory(dir)) return List.of();
        try (Stream<Path> all = Files.list(dir)) {
            return all.filter(p -> p.getFileName().toString().startsWith(start) && p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
    }
}
