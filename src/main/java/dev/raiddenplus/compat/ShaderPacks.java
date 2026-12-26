package dev.raiddenplus.compat;

import net.neoforged.fml.ModList;

/** Whether a shader pack is in use, and whether its shadow map is being drawn. */
public final class ShaderPacks {
    public static final boolean IRIS = ModList.get().isLoaded("iris");

    private ShaderPacks() {
    }

    public static boolean on() {
        return IRIS && IrisLink.packOn();
    }

    public static boolean shadowPass() {
        return IRIS && IrisLink.shadowPass();
    }
}
