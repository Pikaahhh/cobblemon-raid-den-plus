package dev.raiddenplus.compat;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.tree.CommandNode;
import com.necro.raid.dens.common.commands.RaidDenCommands;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Adds "max" or "tera" to the end of Raid Dens' own /crd dens boss command. */
final class DenCommand {
    private static final DynamicCommandExceptionType NOT_MAX = new DynamicCommandExceptionType(
            boss -> Component.translatableEscape("raid_den_plus.den_command.not_max", boss));
    private static final DynamicCommandExceptionType NOT_TERA = new DynamicCommandExceptionType(
            boss -> Component.translatableEscape("raid_den_plus.den_command.not_tera", boss));
    private static final DynamicCommandExceptionType NEITHER = new DynamicCommandExceptionType(
            boss -> Component.translatableEscape("raid_den_plus.den_command.neither", boss));

    private DenCommand() {
    }

    static void register() {
        ResourceLocation late = RaidDenPlus.id("late");
        CommandRegistrationCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        CommandRegistrationCallback.EVENT.register(late, (dispatcher, registries, environment) -> add(dispatcher));
    }

    private static void add(CommandDispatcher<CommandSourceStack> dispatcher) {
        CommandNode<CommandSourceStack> position = child(dispatcher.getRoot(), "crd", "dens", "position");
        CommandNode<CommandSourceStack> here = child(position, "boss", "boss");
        CommandNode<CommandSourceStack> there = child(position, "dimension", "boss", "boss");
        if (here == null) {
            RaidDenPlus.LOGGER.warn("Raid Dens' /crd dens isn't as expected: max and tera can't follow its boss");
        }
        for (CommandNode<CommandSourceStack> boss : new CommandNode[]{here, there}) {
            if (boss == null) continue;
            boss.addChild(word(boss, true).build());
            boss.addChild(word(boss, false).build());
        }
    }

    private static @Nullable CommandNode<CommandSourceStack> child(@Nullable CommandNode<CommandSourceStack> node, String... names) {
        for (String name : names) {
            node = node == null ? null : node.getChild(name);
        }
        return node;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> word(CommandNode<CommandSourceStack> boss, boolean max) {
        return Commands.literal(max ? "max" : "tera")
                .executes(c -> place(c, boss, max))
                .then(Commands.argument("cycle_mode", StringArgumentType.word())
                        .suggests(RaidDenCommands.CYCLE_MODE)
                        .executes(c -> place(c, child(boss, "cycle_mode"), max))
                        .then(Commands.argument("can_reset", BoolArgumentType.bool())
                                .executes(c -> place(c, child(boss, "cycle_mode", "can_reset"), max))));
    }

    private static int place(CommandContext<CommandSourceStack> context, @Nullable CommandNode<CommandSourceStack> as, boolean max)
            throws CommandSyntaxException {
        ResourceLocation boss = ResourceLocationArgument.getId(context, "boss");
        if (MegaDens.is(boss) || StandardDens.is(boss)) throw NEITHER.create(boss);
        if (!SvRaidCycle.canBe(boss, max)) throw (max ? NOT_MAX : NOT_TERA).create(boss);
        Command<CommandSourceStack> own = as == null ? null : as.getCommand();
        int done = own == null ? 0 : own.run(context);
        if (done > 0) {
            BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "position");
            DenRecords.get(level(context)).keep(pos, max);
            RaidDenPlus.LOGGER.debug("Den at {} is to stay a {} den", pos.toShortString(), max ? "Max" : "Tera");
        }
        return done;
    }

    private static ServerLevel level(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        boolean named = context.getNodes().stream().anyMatch(each -> each.getNode().getName().equals("dimension"));
        return named ? DimensionArgument.getDimension(context, "dimension") : context.getSource().getLevel();
    }
}
