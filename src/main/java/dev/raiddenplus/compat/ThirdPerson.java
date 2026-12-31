package dev.raiddenplus.compat;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

final class ThirdPerson {
    private static boolean wasFirstPerson;

    static void hold(Minecraft mc) {
        if (!mc.options.getCameraType().isFirstPerson()) return;
        wasFirstPerson = true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    static void release(Minecraft mc) {
        if (wasFirstPerson) mc.options.setCameraType(CameraType.FIRST_PERSON);
        wasFirstPerson = false;
    }
}
