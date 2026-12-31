package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

final class MoveScreenshots {
    private static final int TICKS_APART = DevBuild.isDevBuild() ? Math.max(0, Integer.getInteger("raiddenplus.fxshots", 0)) : 0;
    private static final int RECORDED_TICKS = 78;
    private static String name;
    private static int ticksSinceUse;
    private static boolean listening;

    private MoveScreenshots() {}

    static void onMoveUsed(String move, int num, boolean boss) {
        if (TICKS_APART == 0) return;
        if (!listening) ClientTickEvents.END_CLIENT_TICK.register(MoveScreenshots::tick);
        listening = true;
        if (boss && name != null && !name.endsWith("_boss") && ticksSinceUse < RECORDED_TICKS) return;
        name = "fx_" + move + "_" + num + (boss ? "_boss" : "");
        ticksSinceUse = 0;
        RaidDenPlus.LOGGER.info("Mega fight pictures: {}", name);
    }

    private static void tick(Minecraft mc) {
        if (name == null || mc.level == null || ticksSinceUse > RECORDED_TICKS) return;
        if (ticksSinceUse % TICKS_APART == 0) {
            Screenshot.grab(mc.gameDirectory, "%s_%03d.png".formatted(name, ticksSinceUse), mc.getMainRenderTarget(), message -> {
            });
        }
        ticksSinceUse++;
    }
}
