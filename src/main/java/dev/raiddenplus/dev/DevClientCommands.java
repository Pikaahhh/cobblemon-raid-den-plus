package dev.raiddenplus.dev;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/** Client-side dev commands. */
public final class DevClientCommands {
    private DevClientCommands() {
    }

    public static void register(Consumer<CommandDispatcher<CommandSourceStack>> commands) {
        if (DevBuild.on()) {
            NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> commands.accept(event.getDispatcher()));
        }
    }
}
