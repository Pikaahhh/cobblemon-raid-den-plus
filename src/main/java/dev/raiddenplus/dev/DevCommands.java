package dev.raiddenplus.dev;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.function.Consumer;

public final class DevCommands {
    private DevCommands() {}

    public static void register(Consumer<LiteralArgumentBuilder<CommandSourceStack>> addCommands) {
        if (!DevBuild.isDevBuild()) return;
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> {
            LiteralArgumentBuilder<CommandSourceStack> dev = Commands.literal("dev").requires(source -> source.hasPermission(2));
            addCommands.accept(dev);
            event.getDispatcher().register(Commands.literal("crd").then(dev));
        });
    }
}
