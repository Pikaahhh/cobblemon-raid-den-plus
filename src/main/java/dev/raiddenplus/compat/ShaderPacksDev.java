package dev.raiddenplus.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

final class ShaderPacksDev {
    static void register() {
        DevClientCommands.register((dispatcher, context) -> {
            var graphics = literal("graphics");
            for (GraphicsStatus mode : GraphicsStatus.values()) {
                graphics.then(literal(mode.name().toLowerCase(Locale.ROOT)).executes(command -> setGraphics(command.getSource(), mode)));
            }
            dispatcher.register(graphics);
            if (!ShaderPacks.IRIS_INSTALLED) return;
            dispatcher.register(literal("shaderpack")
                    .then(literal("off").executes(command -> usePack(command.getSource(), null)))
                    .then(argument("name", StringArgumentType.greedyString())
                            .executes(command -> usePack(command.getSource(), StringArgumentType.getString(command, "name")))));
        });
    }

    private static int setGraphics(FabricClientCommandSource source, GraphicsStatus mode) {
        Minecraft mc = source.getClient();
        mc.options.graphicsMode().set(mode);
        mc.levelRenderer.allChanged();
        source.sendFeedback(Component.literal("Graphics: " + mc.options.graphicsMode().get().name().toLowerCase(Locale.ROOT)));
        return 1;
    }

    private static int usePack(FabricClientCommandSource source, @Nullable String name) {
        long startedAt = System.nanoTime();
        try {
            String message = "Shader pack: " + IrisLink.usePack(name) + ", " + (System.nanoTime() - startedAt) / 1_000_000 + " ms";
            RaidDenPlus.LOGGER.info(message);
            source.sendFeedback(Component.literal(message));
            return 1;
        } catch (IOException | RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Couldn't switch the shader pack", e);
            source.sendError(Component.literal("Couldn't switch: " + e.getMessage()));
            return 0;
        }
    }
}
