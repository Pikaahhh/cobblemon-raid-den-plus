package dev.raiddenplus.dev;

import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;

/**
 * The check for dev-only commands: the jar is a dev build, marked by the mod property dev_build in neoforge.mods.toml (the build sets
 * it true for a plain build and false with -Pshare). Every test and debug command root registers only when on() is true, server and
 * client alike, so a shared build doesn't even suggest them.
 */
public final class DevBuild {
    private static final String KEY = "dev_build";
    private static final boolean ON = ModList.get().getModContainerById(RaidDenPlus.NAMESPACE)
            .map(mod -> Boolean.TRUE.equals(mod.getModInfo().getModProperties().get(KEY)))
            .orElse(false);

    private DevBuild() {
    }

    /** Whether this jar is a dev build. */
    public static boolean on() {
        return ON;
    }
}
