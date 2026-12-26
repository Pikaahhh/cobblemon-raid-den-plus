package dev.raiddenplus.compat;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/** Keeps the game in third person while a capture scene shows the player's own model, and restores the player's view afterwards. */
final class ThirdPerson {
    private static @Nullable CameraType before;

    private ThirdPerson() {
    }

    static void hold(Minecraft mc) {
        if (!mc.options.getCameraType().isFirstPerson()) return;
        if (before == null) before = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    static void release(Minecraft mc) {
        if (before == null) return;
        mc.options.setCameraType(before);
        before = null;
    }
}
