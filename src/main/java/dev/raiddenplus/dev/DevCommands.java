package dev.raiddenplus.dev;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.function.Consumer;

/** The server's test commands, all under /crd dev. */
public final class DevCommands {
    private DevCommands() {
    }

    public static void register(Consumer<LiteralArgumentBuilder<CommandSourceStack>> children) {
        if (!DevBuild.on()) return;
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> dev = Commands.literal("dev").requires(source -> source.hasPermission(2));
            children.accept(dev);
            dispatcher.register(Commands.literal("crd").then(dev));
        });
    }
}
