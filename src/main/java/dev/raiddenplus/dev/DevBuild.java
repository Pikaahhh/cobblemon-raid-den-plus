package dev.raiddenplus.dev;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.CustomValue;

/**
 * The check for dev-only commands: the jar is a dev build, marked by the custom value raid_den_plus:dev_build in fabric.mod.json
 * (processResources sets it true for a plain build and false with -Pshare). Every test and debug command root registers only when on()
 * is true, server and client alike, so a shared build doesn't even suggest them.
 */
public final class DevBuild {
    private static final String KEY = "raid_den_plus:dev_build";
    private static final boolean ON = FabricLoader.getInstance().getModContainer("raid_den_plus").map(mod -> {
        CustomValue value = mod.getMetadata().getCustomValue(KEY);
        return value != null && value.getType() == CustomValue.CvType.BOOLEAN && value.getAsBoolean();
    }).orElse(false);

    private DevBuild() {
    }

    /** Whether this jar is a dev build. */
    public static boolean on() {
        return ON;
    }
}
