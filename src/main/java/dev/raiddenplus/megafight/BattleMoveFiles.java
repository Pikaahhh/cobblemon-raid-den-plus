package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Finds files in the mod's own jar by the folder they're in, on both sides. */
final class BattleMoveFiles {
    private static List<IModInfo> addons;

    private BattleMoveFiles() {
    }

    static List<Path> in(String folder, String start) throws IOException {
        List<Path> out = new ArrayList<>(
                list(ModList.get().getModFileById(RaidDenPlus.NAMESPACE).getFile().findResource(folder.split("/")), start));
        for (IModInfo mod : addons()) {
            out.addAll(list(find(mod, folder), start));
        }
        return out;
    }

    static @Nullable Path ourFile(String path) {
        Path file = ModList.get().getModFileById(RaidDenPlus.NAMESPACE).getFile().findResource(path.split("/"));
        return Files.exists(file) ? file : null;
    }

    static List<Path> addonFiles(String path) {
        return addons().stream().map(mod -> find(mod, path)).filter(Files::exists).toList();
    }

    private static Path find(IModInfo mod, String path) {
        return mod.getOwningFile().getFile().findResource(path.split("/"));
    }

    private static List<Path> list(Path dir, String start) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> all = Files.list(dir)) {
            return all.filter(p -> p.getFileName().toString().startsWith(start) && p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
    }

    private static synchronized List<IModInfo> addons() {
        if (addons == null) addons = ModList.get().getMods().stream().filter(BattleMoveFiles::addon).toList();
        return addons;
    }

    private static boolean addon(IModInfo mod) {
        return mod.getDependencies()
                .stream()
                .anyMatch(d -> d.getType() == IModInfo.DependencyType.REQUIRED && d.getModId().equals(RaidDenPlus.NAMESPACE));
    }
}
