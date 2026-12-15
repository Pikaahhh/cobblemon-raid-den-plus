package dev.raiddenplus.compat;

import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.dev.DevCommands;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dev builds only: /crd dev svui lobby|first|group|six|seven|rewards|defeated opens the Tera Raid screens (screen.RaidLobbyScreen,
 * screen.RaidInviteScreen, screen.RaidRewardsScreen) with sample data and no real raid: an Alakazam boss with a Water Tera type,
 * 3 stars (6 or 7 for six and seven), the player and three helpers (Garchomp, Lapras, Kingambit, Arcanine), and a 3 star roll's
 * rewards. group opens a group lobby with only the player, so Invite Others can be tried. Nothing is given and the server has no
 * such lobby, so picking an option closes the sample lobby, an invite sent from it is refused, and Continue on the sample rewards
 * only flashes.
 */
public final class SvRaidUiDev {
    private static final String BOSS = "cobblemon:alakazam", TERA = "water";
    private static final String[][] HELPERS = {{"Trainer George", "cobblemon:lapras"}, {"Trainer Emma", "cobblemon:kingambit"},
            {"Trainer Adam", "cobblemon:arcanine"}};

    private SvRaidUiDev() {
    }

    static void register() {
        DevCommands.register(dev -> dev
                .then(Commands.literal("svui")
                        .then(Commands.literal("lobby").executes(ctx -> lobby(ctx, SvRaidLobby.OPEN, 3)))
                        .then(Commands.literal("group").executes(ctx -> group(ctx, 3)))
                        .then(Commands.literal("first").executes(ctx -> lobby(ctx, SvRaidLobby.CHOOSE, 3)))
                        .then(Commands.literal("six").executes(ctx -> lobby(ctx, SvRaidLobby.OPEN, 6)))
                        .then(Commands.literal("seven").executes(ctx -> lobby(ctx, SvRaidLobby.OPEN, 7)))
                        .then(Commands.literal("rewards").executes(ctx -> rewards(ctx, true)))
                        .then(Commands.literal("defeated").executes(ctx -> rewards(ctx, false)))));
    }

    private static int lobby(CommandContext<CommandSourceStack> ctx, int phase, int stars) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || !ServerPlayNetworking.canSend(player, SvRaidLobby.State.TYPE)) return 0;
        List<SvRaidLobby.Seat> seats = new ArrayList<>();
        // the host is ready, so the top option reads All Ready To Go!
        seats.add(new SvRaidLobby.Seat(player.getUUID(), player.getName().getString(), true, true, phase == SvRaidLobby.OPEN, "cobblemon:garchomp",
                List.of(), "", 50, false));
        if (phase == SvRaidLobby.OPEN) {
            for (String[] helper : HELPERS) {
                seats.add(new SvRaidLobby.Seat(UUID.nameUUIDFromBytes(helper[0].getBytes(StandardCharsets.UTF_8)), helper[0], false, false, true, helper[1],
                        List.of(), "", 50, false));
            }
        }
        ServerPlayNetworking.send(player, new SvRaidLobby.State(UUID.randomUUID(), phase, true, false, BOSS, List.of(), stars, TERA, seats, ""));
        return 1;
    }

    private static int group(CommandContext<CommandSourceStack> ctx, int stars) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || !ServerPlayNetworking.canSend(player, SvRaidLobby.State.TYPE)) return 0;
        List<SvRaidLobby.Seat> seats = List.of(new SvRaidLobby.Seat(player.getUUID(), player.getName().getString(), true, true, false, "cobblemon:garchomp",
                List.of(), "", 50, false));
        ServerPlayNetworking.send(player, new SvRaidLobby.State(UUID.randomUUID(), SvRaidLobby.OPEN, true, true, BOSS, List.of(), stars, TERA, seats, ""));
        return 1;
    }

    private static int rewards(CommandContext<CommandSourceStack> ctx, boolean caught) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || !ServerPlayNetworking.canSend(player, SvRaidWin.Rewards.TYPE)) return 0;
        SvRaidRewards.Got got = SvRaidRewards.roll(player, 3, TERA, null, true, false);
        ServerPlayNetworking.send(player, new SvRaidWin.Rewards(Component.translatable("cobblemon.species.alakazam.name"), 3, TERA, got.items(), true, caught, BOSS,
                List.of()));
        return 1;
    }
}
