package dev.raiddenplus.compat;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.Packets;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenKind;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class SvRaidUiDev {
    private static final String BOSS = "cobblemon:alakazam";
    private static final String TERA = "water";
    private static final String[][] TRAINERS = {{"Trainer George", "cobblemon:lapras"}, {"Trainer Emma", "cobblemon:kingambit"},
            {"Trainer Adam", "cobblemon:arcanine"}};

    static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("svui")
                .then(lobbyCommand("lobby", SvRaidLobby.PHASE_OPEN, false, 3))
                .then(lobbyCommand("group", SvRaidLobby.PHASE_OPEN, true, 3))
                .then(lobbyCommand("first", SvRaidLobby.PHASE_CHOOSING, false, 3))
                .then(lobbyCommand("six", SvRaidLobby.PHASE_OPEN, false, 6))
                .then(lobbyCommand("seven", SvRaidLobby.PHASE_OPEN, false, 7))
                .then(Commands.literal("rewards").executes(context -> sendRewards(context, true)))
                .then(Commands.literal("defeated").executes(context -> sendRewards(context, false)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> lobbyCommand(String name, int phase, boolean group, int stars) {
        return Commands.literal(name).executes(context -> {
            ServerPlayer player = context.getSource().getPlayer();
            if (player == null || !Packets.canSend(player, SvRaidLobby.State.TYPE)) return 0;
            boolean isFull = phase == SvRaidLobby.PHASE_OPEN && !group;
            List<SvRaidLobby.Seat> seats = new ArrayList<>();
            seats.add(new SvRaidLobby.Seat(player.getUUID(), player.getName().getString(), true, true, isFull, "cobblemon:garchomp",
                    List.of(), "", 50, false));
            if (isFull) {
                for (String[] trainer : TRAINERS) {
                    seats.add(new SvRaidLobby.Seat(UUID.nameUUIDFromBytes(trainer[0].getBytes(StandardCharsets.UTF_8)), trainer[0], false,
                            false, true, trainer[1], List.of(), "", 50, false));
                }
            }
            PacketDistributor.sendToPlayer(player, new SvRaidLobby.State(UUID.randomUUID(), phase, true, group, BOSS, List.of(), 75, stars,
                    TERA, seats, true, "", 0));
            return 1;
        });
    }

    private static int sendRewards(CommandContext<CommandSourceStack> context, boolean caught) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null || !Packets.canSend(player, SvRaidWin.Rewards.TYPE)) return 0;
        SvRaidRewards.EarnedRewards loot = SvRaidRewards.roll(player, DenKind.TERA, 3, TERA, null, true);
        PacketDistributor.sendToPlayer(player, new SvRaidWin.Rewards(Component.translatable("cobblemon.species.alakazam.name"), 3, TERA,
                loot.items(), true, caught, BOSS, List.of()));
        return 1;
    }
}
