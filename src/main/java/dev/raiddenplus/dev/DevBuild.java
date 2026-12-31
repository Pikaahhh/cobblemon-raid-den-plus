package dev.raiddenplus.dev;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.CustomValue;

// Only dev builds have the dev commands (it's set in fabric.mod.json)
public final class DevBuild {
    private static final boolean IS_DEV_BUILD = FabricLoader.getInstance().getModContainer("raid_den_plus").map(mod -> {
        CustomValue value = mod.getMetadata().getCustomValue("raid_den_plus:dev_build");
        return value != null && value.getType() == CustomValue.CvType.BOOLEAN && value.getAsBoolean();
    }).orElse(false);

    private DevBuild() {}

    public static boolean isDevBuild() { return IS_DEV_BUILD; }
}
