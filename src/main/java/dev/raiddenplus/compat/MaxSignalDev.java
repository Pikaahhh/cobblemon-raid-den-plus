package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

public final class MaxSignalDev {
    private static final double RANGE = 96;

    public static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("maxsignal").executes(context -> {
            ServerPlayer caller = context.getSource().getPlayerOrException();
            List<ServerPlayer> nearby = caller.serverLevel().getPlayers(
                    player -> player.distanceToSqr(caller) <= RANGE * RANGE && Packets.canSend(player, MaxChance.Signal.TYPE));
            for (ServerPlayer player : nearby) PacketDistributor.sendToPlayer(player, new MaxChance.Signal(caller.getId()));
            context.getSource().sendSuccess(() -> Component.literal("Dynamax signal on you, sent to " + nearby.size() + " player(s)"),
                    false);
            return nearby.size();
        })));
    }
}
