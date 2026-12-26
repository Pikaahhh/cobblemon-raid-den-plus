package dev.raiddenplus.dev;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.function.Consumer;

/** The server's test commands, all under /crd dev. */
public final class DevCommands {
    private DevCommands() {
    }

    public static void register(Consumer<LiteralArgumentBuilder<CommandSourceStack>> children) {
        if (!DevBuild.on()) return;
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> {
            LiteralArgumentBuilder<CommandSourceStack> dev = Commands.literal("dev").requires(source -> source.hasPermission(2));
            children.accept(dev);
            event.getDispatcher().register(Commands.literal("crd").then(dev));
        });
    }
}
