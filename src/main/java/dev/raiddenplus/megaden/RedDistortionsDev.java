package dev.raiddenplus.megaden;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.TreeMap;

final class RedDistortionsDev {
    static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("distortion")
                .then(Commands.literal("on").executes(context -> turn(context, true)))
                .then(Commands.literal("off").executes(context -> turn(context, false)))
                .then(Commands.literal("count").executes(RedDistortionsDev::count))
                .then(Commands.literal("list").executes(RedDistortionsDev::list))
                .then(Commands.literal("wall").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(RedDistortionsDev::findWall)))));
    }

    private static int turn(CommandContext<CommandSourceStack> context, boolean on) {
        RaidsConfig.useRedDistortions(on);
        return sendLine(context, "red distortions " + (on ? "on" : "off"));
    }

    private static int count(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        DenRecords records = DenRecords.get(level);
        Map<String, Integer> kinds = new TreeMap<>();
        int distortions = 0;
        int offWall = 0;
        for (MapDens.Den den : records.getDens()) {
            String kind = den.max() ? "Max" : den.type().equals(MegaDens.MAP_CARD) ? "Mega" : "Tera";
            kinds.merge(kind, 1, Integer::sum);
            if (!level.isLoaded(den.pos())) continue;
            RedDistortions.Distortion distortion = RedDistortions.get(level.getBlockEntity(den.pos()));
            if (distortion == null) continue;
            distortions++;
            if (!DenWalls.isWhole(level, den.pos(), distortion.facing())) offWall++;
        }
        return sendLine(context, records.getDens().size() + " dens " + kinds + ", " + distortions + " distortions, " + offWall
                + " of them off a wall, " + records.getMovedDens().size() + " moved");
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        DenRecords records = DenRecords.get(context.getSource().getLevel());
        for (BlockPos pos : records.getMovedDens()) {
            sendLine(context, pos.toShortString() + " from " + records.getFirstSpot(pos).toShortString()
                    + (records.hasDen(pos) ? ", on the maps" : ", not on the maps"));
        }
        return 1;
    }

    private static int findWall(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        long start = System.nanoTime();
        DenWalls.Wall wall = DenWalls.findNearest(context.getSource().getLevel(), pos);
        long micros = (System.nanoTime() - start) / 1000;
        return sendLine(context, "nearest wall " + (wall == null ? "none" : wall.pos().toShortString() + " " + wall.facing())
                + ", took " + micros + " us");
    }

    private static int sendLine(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal("[distortion] " + message), false);
        return 1;
    }
}
