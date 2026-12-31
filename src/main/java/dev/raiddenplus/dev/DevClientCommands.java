package dev.raiddenplus.dev;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;

public final class DevClientCommands {
    private DevClientCommands() {}

    public static void register(ClientCommandRegistrationCallback callback) {
        if (DevBuild.isDevBuild()) ClientCommandRegistrationCallback.EVENT.register(callback);
    }
}
