package dev.raiddenplus.dev;

import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;

/**
 * Whether this jar is a dev build, from the dev_build property in neoforge.mods.toml. The build sets it to false with -Pshare. Test and
 * debug commands only register in a dev build.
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
