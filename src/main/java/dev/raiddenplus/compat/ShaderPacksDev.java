package dev.raiddenplus.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevClientCommands;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class ShaderPacksDev {
    static void register() {
        DevClientCommands.register(dispatcher -> {
            var graphics = literal("graphics");
            for (GraphicsStatus mode : GraphicsStatus.values()) {
                graphics.then(literal(mode.name().toLowerCase(Locale.ROOT)).executes(context -> setGraphics(context.getSource(), mode)));
            }
            dispatcher.register(graphics);
            if (!ShaderPacks.IRIS_INSTALLED) return;
            dispatcher.register(literal("shaderpack")
                    .then(literal("off").executes(context -> usePack(context.getSource(), null)))
                    .then(argument("name", StringArgumentType.greedyString())
                            .executes(context -> usePack(context.getSource(), StringArgumentType.getString(context, "name")))));
        });
    }

    private static int setGraphics(CommandSourceStack source, GraphicsStatus mode) {
        Minecraft mc = Minecraft.getInstance();
        mc.options.graphicsMode().set(mode);
        mc.levelRenderer.allChanged();
        source.sendSystemMessage(Component.literal("Graphics: " + mc.options.graphicsMode().get().name().toLowerCase(Locale.ROOT)));
        return 1;
    }

    private static int usePack(CommandSourceStack source, @Nullable String name) {
        long startedAt = System.nanoTime();
        try {
            String message = "Shader pack: " + IrisLink.usePack(name) + ", " + (System.nanoTime() - startedAt) / 1_000_000 + " ms";
            RaidDenPlus.LOGGER.info(message);
            source.sendSystemMessage(Component.literal(message));
            return 1;
        } catch (IOException | RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Couldn't switch the shader pack", e);
            source.sendFailure(Component.literal("Couldn't switch: " + e.getMessage()));
            return 0;
        }
    }
}
