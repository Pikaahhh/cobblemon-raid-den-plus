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
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

final class StandardDensDev {
    static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("den")
                .then(Commands.literal("near").executes(StandardDensDev::findNearest))
                .then(Commands.literal("win").executes(StandardDensDev::win))
                .then(Commands.literal("home").executes(context -> {
                    ((IRaidTeleporter) context.getSource().getPlayerOrException()).crd_returnHome();
                    return 1;
                }))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(StandardDensDev::describeDen)
                        .then(Commands.literal("reset").executes(StandardDensDev::reset)))));
    }

    private static int describeDen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        DenRecords records = DenRecords.get(level);
        BlockState state = level.getBlockState(pos);
        if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) {
            return sendLine(context, formatPos(pos) + ": no den. A natural one here would be " + getKindAt(level, pos)
                    + (records.hasDen(pos) ? ". Still on the maps!" : ""));
        }
        boolean natural = StandardDens.isNatural(state);
        DenRecords.NextBoss pickedBoss = records.getNextBoss(pos);
        String nextBoss;
        if (!MaxRaids.getPropertyValue(state, "can_reset").equals("true") || CobblemonRaidDens.CONFIG.reset_time <= 0) {
            nextBoss = "never resets";
        } else if (pickedBoss != null) nextBoss = "next is the boss already picked for it, " + pickedBoss.boss();
        else {
            if (StandardDens.isStandardNext(records, pos, natural)) nextBoss = "next standard";
            else if (MaxRaids.isNextBossMax(level, pos, state)) nextBoss = "next Max";
            else if (MegaDens.isMegaNext(records, pos, natural)) nextBoss = "next Mega";
            else nextBoss = "next Tera";
            nextBoss += " in " + crystal.getTicksUntilNextReset() / 20 + " s";
        }

        String kind;
        if (StandardDens.isStandard(crystal)) kind = "standard";
        else if (MaxRaids.isMax(state)) kind = "Max";
        else if (MegaDens.isMega(crystal)) kind = "Mega";
        else kind = "Tera";
        String activeNote = MaxRaids.getPropertyValue(state, "is_active").equals("true") ? ", active" : ", inactive";
        String origin = natural ? ", natural" : ", placed";
        String raidNote = RaidHelper.ACTIVE_RAIDS.containsKey(crystal.getUuid()) ? ", raid on" : "";
        String lobbyNote = SvRaidLobby.hasLobby(crystal) ? ", lobby open" : "";
        boolean isCleared = context.getSource().getPlayer() != null && SvRaidAccess.hasCleared(context.getSource().getPlayer(), crystal);
        String clearedNote = isCleared ? ", cleared by you" : "";
        String mapNote = records.hasDen(pos) ? "on the maps" : "not on the maps";
        DenKind keptKind = records.getKeptKind(pos);
        String keptNote = keptKind == null ? "" : ", keeps " + keptKind.getSerializedName();
        String standardNote = records.getStandardUntil().containsKey(pos) ? ", noted as standard" : "";
        return sendLine(context, formatPos(pos) + ": " + kind + ", boss " + crystal.getRaidBossLocation() + ", "
                + MaxRaids.getPropertyValue(state, "raid_tier") + ", "
                + MaxRaids.getPropertyValue(state, "raid_type") + activeNote + origin + raidNote + lobbyNote + clearedNote + "; " + nextBoss + "; "
                + mapNote + standardNote + keptNote
                + "; split " + RaidRules.originalRaidSplitPercentage(level.getServer()) + ", both pools "
                + (StandardDens.isLoaded() ? "loaded" : "not loaded"));
    }

    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerLevel level = context.getSource().getLevel();
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) return sendLine(context, formatPos(pos) + ": no den");
        long secondsAgo = CobblemonRaidDens.CONFIG.reset_time + 1L;
        long cycle = new RaidResetContext(level.getGameTime()).globalCycle();
        ((RaidCrystalResetAccessor) crystal).raid_den_plus$setLastReset(
                new RaidResetContext(level.getGameTime() - secondsAgo * 20, System.currentTimeMillis() - secondsAgo * 1000, cycle - 1));
        crystal.setChanged();
        return sendLine(context, formatPos(pos) + ": reset due now");
    }

    private static int win(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(context.getSource().getPlayerOrException());
        RaidSession raid = null;
        if (participant != null) raid = RaidHelper.ACTIVE_RAIDS.get(participant.raid());
        if (!StandardDens.isStandard(raid) || raid.getActive() == null) {
            return sendLine(context, "you're in no standard raid with its boss out");
        }
        raid.getActive().stopInstance(true);
        return sendLine(context, "the standard raid ends as won");
    }

    private static int findNearest(CommandContext<CommandSourceStack> context) {
        BlockPos start = BlockPos.containing(context.getSource().getPosition());
        StringBuilder text = new StringBuilder("Nearest places for natural dens with this split:");
        for (String kind : new String[]{"standard", "Max", "Mega", "Tera"}) {
            BlockPos nearest = null;
            for (BlockPos pos : BlockPos.betweenClosed(start.offset(-24, 0, -24), start.offset(24, 0, 24))) {
                if (getKindAt(context.getSource().getLevel(), pos).equals(kind)
                        && (nearest == null || pos.distSqr(start) < nearest.distSqr(start))) {
                    nearest = pos.immutable();
                }
            }
            text.append(' ').append(kind).append(' ').append(nearest == null ? "none" : formatPos(nearest)).append(';');
        }
        return sendLine(context, text.toString());
    }

    private static String getKindAt(ServerLevel level, BlockPos pos) {
        DenRecords records = DenRecords.get(level);
        int percentage = RaidRules.originalRaidSplitPercentage(level.getServer());
        if (StandardDens.isStandardSpot(records.getFirstSpot(pos), percentage)) return "standard";
        if (MaxRaids.canHoldMaxDen(records, pos)) return "Max";
        if (MegaDens.canBeMega(records, pos)) return "Mega";
        return "Tera";
    }

    private static String formatPos(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    private static int sendLine(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal("[den] " + message), false);
        return 1;
    }
}
