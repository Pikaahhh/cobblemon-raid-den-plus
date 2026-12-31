package dev.raiddenplus.compat;

import dev.raiddenplus.dev.DevCommands;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class MaxSignalDev {
    private static final double RANGE = 96;

    public static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("maxsignal").executes(context -> {
            ServerPlayer caller = context.getSource().getPlayerOrException();
            List<ServerPlayer> nearby = caller.serverLevel().getPlayers(
                    player -> player.distanceToSqr(caller) <= RANGE * RANGE && ServerPlayNetworking.canSend(player, MaxChance.Signal.TYPE));
            for (ServerPlayer player : nearby) ServerPlayNetworking.send(player, new MaxChance.Signal(caller.getId()));
            context.getSource().sendSuccess(() -> Component.literal("Dynamax signal on you, sent to " + nearby.size() + " player(s)"),
                    false);
            return nearby.size();
        })));
    }
}
