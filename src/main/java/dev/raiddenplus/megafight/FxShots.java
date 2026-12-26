package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Takes pictures of the moves for checking them. */
final class FxShots {
    private static final int EVERY = DevBuild.on() ? Math.max(0, Integer.getInteger("raiddenplus.fxshots", 0)) : 0;
    private static final int LASTS = 78;
    private static String name;
    private static int since;
    private static boolean listening;

    private FxShots() {
    }

    static void used(String move, int num, boolean boss) {
        if (EVERY == 0) return;
        if (!listening) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> FxShots.tick(Minecraft.getInstance()));
        }
        listening = true;
        if (boss && name != null && !name.endsWith("_boss") && since < LASTS) return;
        name = "fx_" + move + "_" + num + (boss ? "_boss" : "");
        since = 0;
        RaidDenPlus.LOGGER.info("Mega fight pictures: {}", name);
    }

    private static void tick(Minecraft mc) {
        if (name == null || mc.level == null || since > LASTS) return;
        if (since % EVERY == 0) {
            Screenshot.grab(mc.gameDirectory, "%s_%03d.png".formatted(name, since), mc.getMainRenderTarget(), said -> {
            });
        }
        since++;
    }
}
