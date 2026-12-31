package dev.raiddenplus.dev;

import dev.raiddenplus.RaidDenPlus;
import net.neoforged.fml.ModList;

public final class DevBuild {
    private static final boolean IS_DEV_BUILD = ModList.get().getModContainerById(RaidDenPlus.NAMESPACE)
            .map(mod -> Boolean.TRUE.equals(mod.getModInfo().getModProperties().get("dev_build"))).orElse(false);

    private DevBuild() {}

    public static boolean isDevBuild() { return IS_DEV_BUILD; }
}
