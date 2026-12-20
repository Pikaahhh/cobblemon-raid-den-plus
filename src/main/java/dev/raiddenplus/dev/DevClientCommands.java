package dev.raiddenplus.dev;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/**
 * Client-side dev commands, such as SvDenRenderer's /denfog. They only register in a dev build (DevBuild.on).
 */
public final class DevClientCommands {
    private DevClientCommands() {
    }

    /** Passes the client's command dispatcher to {@code commands} in a dev build. */
    public static void register(Consumer<CommandDispatcher<CommandSourceStack>> commands) {
        if (DevBuild.on()) NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> commands.accept(event.getDispatcher()));
    }
}
