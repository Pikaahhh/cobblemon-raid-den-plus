package dev.raiddenplus.megafight;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

final class TestStepClient {
    private static ServerData server;
    private static int rejoinTicks = -1;

    private TestStepClient() {}

    static void register() {
        Packets.setClientHandler(TestStepPacket.TYPE, payload -> Minecraft.getInstance()
                .execute(() -> runStep(Minecraft.getInstance(), payload.step().trim())));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            if (rejoinTicks >= 0 && --rejoinTicks < 0) {
                ConnectScreen.startConnecting(new TitleScreen(), Minecraft.getInstance(), ServerAddress.parseString(server.ip), server,
                        false, null);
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
