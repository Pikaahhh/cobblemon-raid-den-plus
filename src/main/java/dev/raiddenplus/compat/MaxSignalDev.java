package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Dev-build command that plays the "Dynamax Energy gathered" scene (MaxChance.Signal, MaxSignalShow) on the caller for every player
 * within RANGE, in a battle or not. Needs MaxChance's payload registered first (MaxChance.register).
 */
public final class MaxSignalDev {
    static final double RANGE = 96;

    private MaxSignalDev() {
    }

    public static void register() {
        if (!DevBuild.on()) return;
        DevCommands.register(dev -> dev
                        .then(Commands.literal("maxsignal").executes(c -> {
                            ServerPlayer caller = c.getSource().getPlayerOrException();
                            int sent = send(caller);
                            c.getSource().sendSuccess(() -> Component.literal("Dynamax signal on you, sent to " + sent + " player(s)"), false);
                            return sent;
                        })));
    }

    /** Sends the scene for this trainer to every nearby player and returns how many got it. */
    public static int send(ServerPlayer trainer) {
        int sent = 0;
        for (ServerPlayer p : trainer.serverLevel().players()) {
            if (p.distanceToSqr(trainer) > RANGE * RANGE || !Packets.canSend(p, MaxChance.Signal.TYPE)) continue;
            PacketDistributor.sendToPlayer(p, new MaxChance.Signal(trainer.getId()));
            sent++;
        }
        RaidDenPlus.LOGGER.debug("Dynamax signal on {} sent to {} player(s)", trainer.getName().getString(), sent);
        return sent;
    }
}
