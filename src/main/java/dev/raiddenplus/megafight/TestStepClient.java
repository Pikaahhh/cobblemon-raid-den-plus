package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

final class TestStepClient {
    private static ServerData server;
    private static int rejoinTicks = -1;

    private TestStepClient() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TestStepPacket.TYPE,
                (payload, context) -> context.client().execute(() -> runStep(context.client(), payload.step().trim())));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (rejoinTicks >= 0 && --rejoinTicks < 0) {
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(server.ip), server, false, null);
            }
        });
    }

    private static void runStep(Minecraft mc, String step) {
        if (!Boolean.getBoolean("horizons.autotest")) return;

        String[] words = step.split("\\s+", 2);
        switch (words[0]) {
            case "shot" -> Screenshot.grab(mc.gameDirectory, words[1] + ".png", mc.getMainRenderTarget(), message -> {
            });
            case "roll" -> MegaFightClient.devDodge = true;
            case "move" -> MegaFightClient.devMove = Integer.parseInt(words[1]) - 1;
            case "rejoin" -> {
                server = mc.getCurrentServer();
                if (server == null || mc.level == null) return;
                mc.level.disconnect();
                mc.disconnect(new TitleScreen());
                rejoinTicks = Integer.parseInt(words[1]);
            }
            default -> {
                try {
                    Files.writeString(mc.gameDirectory.toPath().resolve("autotest-queue.txt"), step + "\n", StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND);
                } catch (IOException e) {
                    RaidDenPlus.LOGGER.warn("Couldn't pass a test step on", e);
                }
            }
        }
    }
}
