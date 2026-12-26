package dev.raiddenplus.dev;

import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;

/** The check for dev-only commands: the jar is a dev build, marked by the custom value raid_den_plus:dev_build in fabric.mod.json. */
public final class DevBuild {
    private static final String KEY = "dev_build";
    private static final boolean ON = ModList.get()
            .getModContainerById(RaidDenPlus.NAMESPACE)
            .map(mod -> Boolean.TRUE.equals(mod.getModInfo().getModProperties().get(KEY)))
            .orElse(false);

    private DevBuild() {
    }

    public static boolean on() {
        return ON;
    }
}
