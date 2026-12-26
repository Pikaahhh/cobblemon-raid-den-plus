package dev.raiddenplus.dev;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;

/** Client-side dev commands. */
public final class DevClientCommands {
    private DevClientCommands() {
    }

    public static void register(ClientCommandRegistrationCallback callback) {
        if (DevBuild.on()) ClientCommandRegistrationCallback.EVENT.register(callback);
    }
}
