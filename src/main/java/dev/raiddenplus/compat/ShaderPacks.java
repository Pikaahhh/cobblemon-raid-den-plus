package dev.raiddenplus.compat;

import net.fabricmc.loader.api.FabricLoader;

public final class ShaderPacks {
    public static final boolean IRIS_INSTALLED = FabricLoader.getInstance().isModLoaded("iris");

    public static boolean isPackOn() { return IRIS_INSTALLED && IrisLink.isPackOn(); }
    public static boolean isShadowPass() { return IRIS_INSTALLED && IrisLink.isShadowPass(); }
}
