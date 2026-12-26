package dev.raiddenplus.dev;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.CustomValue;

/** The check for dev-only commands: the jar is a dev build, marked by the custom value raid_den_plus:dev_build in fabric.mod.json. */
public final class DevBuild {
    private static final String KEY = "raid_den_plus:dev_build";
    private static final boolean ON = FabricLoader.getInstance().getModContainer("raid_den_plus").map(mod -> {
        CustomValue value = mod.getMetadata().getCustomValue(KEY);
        return value != null && value.getType() == CustomValue.CvType.BOOLEAN && value.getAsBoolean();
    }).orElse(false);

    private DevBuild() {
    }

    public static boolean on() {
        return ON;
    }
}
