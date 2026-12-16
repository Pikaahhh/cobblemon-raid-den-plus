package dev.raiddenplus.dev;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/**
 * Client-side dev commands (SvDenRenderer's /denfog). They register only in a dev game (DevBuild.on), so a shared build has none.
 */
public final class DevClientCommands {
    private DevClientCommands() {
    }

    /** Registers a dev-only client command: commands gets the client's command dispatcher. */
    public static void register(Consumer<CommandDispatcher<CommandSourceStack>> commands) {
        if (DevBuild.on()) NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> commands.accept(event.getDispatcher()));
    }
}
