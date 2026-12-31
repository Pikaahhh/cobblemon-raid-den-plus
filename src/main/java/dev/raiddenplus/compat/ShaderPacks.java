package dev.raiddenplus.compat;

import net.neoforged.fml.ModList;

public final class ShaderPacks {
    public static final boolean IRIS_INSTALLED = ModList.get().isLoaded("iris");

    public static boolean isPackOn() { return IRIS_INSTALLED && IrisLink.isPackOn(); }
    public static boolean isShadowPass() { return IRIS_INSTALLED && IrisLink.isShadowPass(); }
}
