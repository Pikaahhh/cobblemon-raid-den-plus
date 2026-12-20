package dev.raiddenplus.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;

/**
 * Dev builds: /graphics sets Minecraft's graphics mode, and with Iris installed /shaderpack switches packs by part of the
 * file name, or turns them off with "off".
 */
final class ShaderPacksDev {
    private ShaderPacksDev() {}

    static void register() {
        DevClientCommands.register((dispatcher, context) -> {
            var graphics = ClientCommandManager.literal("graphics");
            for (GraphicsStatus to : GraphicsStatus.values())
                graphics.then(ClientCommandManager.literal(to.name().toLowerCase(Locale.ROOT)).executes(c -> graphics(c.getSource(), to)));
            dispatcher.register(graphics);
        });
        if (!ShaderPacks.IRIS) return;
        DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("shaderpack")
                .then(ClientCommandManager.literal("off").executes(c -> use(c.getSource(), null)))
                .then(ClientCommandManager.argument("name", StringArgumentType.greedyString())
                        .executes(c -> use(c.getSource(), StringArgumentType.getString(c, "name"))))));
    }

    private static int graphics(FabricClientCommandSource source, GraphicsStatus to) {
        Minecraft mc = source.getClient();
        mc.options.graphicsMode().set(to);
        mc.levelRenderer.allChanged();
        source.sendFeedback(Component.literal("Graphics: " + mc.options.graphicsMode().get().name().toLowerCase(Locale.ROOT)));
        return 1;
    }

    private static int use(FabricClientCommandSource source, @Nullable String name) {
        long from = System.nanoTime();
        try {
            String now = IrisLink.use(name);
            String line = "Shader pack: " + now + ", " + (System.nanoTime() - from) / 1_000_000 + " ms";
            RaidDenPlus.LOGGER.info(line);
            source.sendFeedback(Component.literal(line));
            return 1;
        } catch (IOException | RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Couldn't switch the shader pack", e);
            source.sendError(Component.literal("Couldn't switch: " + e.getMessage()));
            return 0;
        }
    }
}
