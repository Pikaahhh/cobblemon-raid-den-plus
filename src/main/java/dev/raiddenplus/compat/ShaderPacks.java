package dev.raiddenplus.compat;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Whether a shader pack is in use, and whether its shadow map is being drawn. Iris is optional, and everything that touches
 * its classes is in {@link IrisLink}.
 */
public final class ShaderPacks {
    /** Whether Iris is installed. A pack may still be off. */
    public static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");

    private ShaderPacks() {}

    /** Whether a shader pack is drawing the world. Read each frame, since packs can be switched at any time. */
    public static boolean on() {
        return IRIS && IrisLink.packOn();
    }

    /**
     * Whether the pack's shadow map is being drawn. Entities are drawn from the sun's view then, so nothing should measure
     * their pose or draw extra copies of them.
     */
    public static boolean shadowPass() {
        return IRIS && IrisLink.shadowPass();
    }
}
