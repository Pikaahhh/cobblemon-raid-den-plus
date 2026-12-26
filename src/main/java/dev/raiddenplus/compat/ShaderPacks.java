package dev.raiddenplus.compat;

import net.fabricmc.loader.api.FabricLoader;

/** Whether a shader pack is in use, and whether its shadow map is being drawn. */
public final class ShaderPacks {
    public static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");

    private ShaderPacks() {
    }

    public static boolean on() {
        return IRIS && IrisLink.packOn();
    }

    public static boolean shadowPass() {
        return IRIS && IrisLink.shadowPass();
    }
}
