package dev.raiddenplus.dev;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;

/**
 * Client-side dev commands (SvDenRenderer's /denfog). They register only in a dev game (DevBuild.on), so a shared build has none.
 */
public final class DevClientCommands {
    private DevClientCommands() {
    }

    /** In place of ClientCommandRegistrationCallback.EVENT.register for a dev-only client command. */
    public static void register(ClientCommandRegistrationCallback callback) {
        if (DevBuild.on()) ClientCommandRegistrationCallback.EVENT.register(callback);
    }
}
