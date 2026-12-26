package dev.raiddenplus.compat;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidResetContext;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import dev.raiddenplus.compat.mixin.RaidCrystalResetAccessor;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Dev commands for standard dens. */
final class StandardDensDev {
    private static final int NEAR = 24;

    private StandardDensDev() {
    }

    static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("den")
                .then(Commands.literal("near").executes(StandardDensDev::near))
                .then(Commands.literal("win").executes(StandardDensDev::win))
                .then(Commands.literal("home").executes(context -> {
                    ((IRaidTeleporter) context.getSource().getPlayerOrException()).crd_returnHome();
                    return 1;
                }))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(StandardDensDev::tell)
                        .then(Commands.literal("reset").executes(StandardDensDev::reset)))));
    }

    private static int tell(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        DenRecords records = DenRecords.get(level);
        BlockState state = level.getBlockState(pos);
        if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) {
            return say(context, at(pos) + ": no den. A natural one here would be " + place(level, pos)
                    + (records.has(pos) ? ". Still on the maps!" : ""));
        }
        boolean standard = StandardDens.is(crystal);
        boolean natural = StandardDens.natural(state);
        DenRecords.Next picked = records.next(pos);
        String next;
        if (!MaxRaids.value(state, "can_reset").equals("true") || CobblemonRaidDens.CONFIG.reset_time <= 0) {
            next = "never resets";
        } else if (picked != null) {
            next = "next is the boss already picked for it, " + picked.boss();
        } else {
            next = "next "
                    + (StandardDens.next(records, pos, natural) ? "standard"
                            : MaxRaids.planned(level, pos, state) ? "Max" : MegaDens.next(records, pos, natural) ? "Mega" : "Tera")
                    + " in " + crystal.getTicksUntilNextReset() / 20 + " s";
        }
        boolean raid = RaidHelper.ACTIVE_RAIDS.containsKey(crystal.getUuid());
        return say(context,
                at(pos) + ": " + (standard ? "standard" : MaxRaids.isMax(state) ? "Max" : MegaDens.is(crystal) ? "Mega" : "Tera")
                        + ", boss " + crystal.getRaidBossLocation() + ", " + MaxRaids.value(state, "raid_tier") + ", "
                        + MaxRaids.value(state, "raid_type") + ", "
                        + (MaxRaids.value(state, "is_active").equals("true") ? "active" : "inactive") + (natural ? ", natural" : ", placed")
                        + (raid ? ", raid on" : "") + (SvRaidLobby.hasLobby(crystal) ? ", lobby open" : "") + "; " + next + "; "
                        + (records.has(pos) ? "on the maps" : "not on the maps")
                        + (records.standard().containsKey(pos) ? ", noted as standard" : "") + "; rule "
                        + (RaidRules.preserveStandardRaids(level.getServer()) ? "on" : "off") + ", both pools "
                        + (StandardDens.loaded() ? "loaded" : "not loaded"));
    }

    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) {
            return say(context, at(pos) + ": no den");
        }
        long ago = CobblemonRaidDens.CONFIG.reset_time + 1L;
        long cycle = new RaidResetContext(level.getGameTime()).globalCycle();
        ((RaidCrystalResetAccessor) crystal).raid_den_plus$setLastReset(
                new RaidResetContext(level.getGameTime() - ago * 20, System.currentTimeMillis() - ago * 1000, cycle - 1));
        crystal.setChanged();
        return say(context, at(pos) + ": reset due now");
    }

    private static int win(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        RaidJoinHelper.Participant in = RaidJoinHelper.getParticipant(context.getSource().getPlayerOrException());
        RaidSession raid = in == null ? null : RaidHelper.ACTIVE_RAIDS.get(in.raid());
        if (!StandardDens.is(raid) || raid.getActive() == null) return say(context, "you're in no standard raid with its boss out");
        raid.getActive().stopInstance(true);
        return say(context, "the standard raid ends as won");
    }

    private static int near(CommandContext<CommandSourceStack> context) {
        BlockPos from = BlockPos.containing(context.getSource().getPosition());
        String[] kinds = {"standard", "Max", "Mega", "Tera"};
        StringBuilder out = new StringBuilder("Nearest places for natural dens, with the rule on:");
        for (String kind : kinds) {
            BlockPos best = null;
            for (int dx = -NEAR; dx <= NEAR; dx++) {
                for (int dz = -NEAR; dz <= NEAR; dz++) {
                    BlockPos pos = from.offset(dx, 0, dz);
                    if (place(context.getSource().getLevel(), pos).equals(kind) && (best == null || pos.distSqr(from) < best.distSqr(from)))
                        best = pos;
                }
            }
            out.append(' ').append(kind).append(' ').append(best == null ? "none" : at(best)).append(';');
        }
        return say(context, out.toString());
    }

    private static String place(ServerLevel level, BlockPos pos) {
        return StandardDens.spot(pos) ? "standard"
                : MaxRaids.spot(pos) ? "Max" : MegaDens.share(DenRecords.get(level), pos) ? "Mega" : "Tera";
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static int say(CommandContext<CommandSourceStack> context, String line) {
        context.getSource().sendSuccess(() -> Component.literal("[den] " + line), false);
        return 1;
    }
}
