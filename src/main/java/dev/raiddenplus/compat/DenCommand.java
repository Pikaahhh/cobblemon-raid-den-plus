package dev.raiddenplus.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.tree.CommandNode;
import com.necro.raid.dens.common.commands.RaidDenCommands;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class DenCommand {
    private static final String KEEP_RAID_TYPE = "KEEP_RAID_TYPE";

    private static @Nullable DenKind wantedKind;
    private static boolean keepsKind;

    private DenCommand() {}

    static void register() {
        ResourceLocation afterRaidDens = RaidDenPlus.id("late");
        CommandRegistrationCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, afterRaidDens);
        CommandRegistrationCallback.EVENT.register(afterRaidDens, (dispatcher, registries, environment) -> addToDispatcher(dispatcher));
    }

    // Adds max and tera to the end of Raid Dens' own /crd dens
    private static void addToDispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
        CommandNode<CommandSourceStack> position = findChild(dispatcher.getRoot(), "crd", "dens", "position");
        CommandNode<CommandSourceStack> bossHere = findChild(position, "boss", "boss");
        if (bossHere == null) RaidDenPlus.LOGGER.warn("Raid Dens' /crd dens isn't as expected: max and tera can't follow its boss");
        else addDenTypes(bossHere);
        CommandNode<CommandSourceStack> bossInDimension = findChild(position, "dimension", "boss", "boss");
        if (bossInDimension != null) addDenTypes(bossInDimension);
        if (position != null) addKeepMode(dispatcher, position);
    }

    // Adds KEEP_RAID_TYPE next to Raid Dens' own modes. Theirs are an enum we can't add to so ours is a separate word
    private static void addKeepMode(CommandDispatcher<CommandSourceStack> dispatcher, CommandNode<CommandSourceStack> node) {
        for (CommandNode<CommandSourceStack> child : List.copyOf(node.getChildren())) addKeepMode(dispatcher, child);
        if (node.getChild("cycle_mode") == null) return;
        node.addChild(Commands.literal(KEEP_RAID_TYPE)
                .executes(context -> placeKeptDen(dispatcher, context))
                .then(Commands.argument("can_reset", BoolArgumentType.bool())
                        .executes(context -> placeKeptDen(dispatcher, context))).build());
    }

    private static int placeKeptDen(CommandDispatcher<CommandSourceStack> dispatcher, CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        String command = context.getInput().substring(context.getRange().getStart());
        keepsKind = true;
        try {
            return dispatcher.execute(command.replace(KEEP_RAID_TYPE, RaidCycleMode.ALL.name()), context.getSource());
        } finally {
            keepsKind = false;
        }
    }

    public static void onDenPlaced(ServerLevel level, BlockPos pos, RaidCycleMode cycleMode, @Nullable ResourceLocation boss) {
        if (boss != null) {
            StandardDens.loadForCommand(boss);
            if (!CustomRaidRegistries.RAID_REGISTRY.exists(boss)) return;
        }
        DenRecords records = DenRecords.get(level);
        records.setNextBoss(pos, null);
        records.setPlacedKind(pos, null);
        if (boss == null) return;

        boolean isKept = keepsKind || !cycleMode.canCycleType();
        if (wantedKind != null) records.setPlacedKind(pos, new DenRecords.PlacedKind(wantedKind, isKept));
        else if (keepsKind || isKept && StandardDens.isStandard(boss)) {
            records.setPlacedKind(pos, new DenRecords.PlacedKind(getKind(level, pos, boss), true));
        }
    }

    private static DenKind getKind(ServerLevel level, BlockPos pos, ResourceLocation boss) {
        if (StandardDens.isStandard(boss)) return DenKind.STANDARD;
        if (MegaDens.isMega(boss)) return DenKind.MEGA;
        if (!SvRaidCycle.canBeInDen(boss, true)) return DenKind.TERA;
        if (!SvRaidCycle.canBeInDen(boss, false) || MaxRaids.isNextBossMax(level, pos, level.getBlockState(pos))) return DenKind.MAX;
        return DenKind.TERA;
    }

    private static void addDenTypes(CommandNode<CommandSourceStack> boss) {
        boss.addChild(createDenType(boss, true).build());
        boss.addChild(createDenType(boss, false).build());
    }

    private static @Nullable CommandNode<CommandSourceStack> findChild(@Nullable CommandNode<CommandSourceStack> node, String... names) {
        for (String name : names) {
            node = node == null ? null : node.getChild(name);
        }
        return node;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createDenType(CommandNode<CommandSourceStack> boss, boolean isMax) {
        return Commands.literal(isMax ? "max" : "tera")
                .executes(context -> placeDen(context, boss, isMax))
                .then(Commands.argument("cycle_mode", StringArgumentType.word())
                        .suggests(RaidDenCommands.CYCLE_MODE)
                        .executes(context -> placeDen(context, findChild(boss, "cycle_mode"), isMax))
                        .then(Commands.argument("can_reset", BoolArgumentType.bool())
                                .executes(context -> placeDen(context, findChild(boss, "cycle_mode", "can_reset"), isMax))));
    }

    private static int placeDen(CommandContext<CommandSourceStack> context, @Nullable CommandNode<CommandSourceStack> originalCommand,
            boolean isMax) throws CommandSyntaxException {
        ResourceLocation boss = ResourceLocationArgument.getId(context, "boss");
        StandardDens.loadForCommand(boss);
        if (MegaDens.isMega(boss) || StandardDens.isStandard(boss)) throw createError("raid_den_plus.den_command.neither", boss);
        if (!SvRaidCycle.canBeInDen(boss, isMax)) {
            throw createError(isMax ? "raid_den_plus.den_command.not_max" : "raid_den_plus.den_command.not_tera", boss);
        }
        if (originalCommand == null || originalCommand.getCommand() == null) return 0;
        wantedKind = isMax ? DenKind.MAX : DenKind.TERA;
        try {
            return originalCommand.getCommand().run(context);
        } finally {
            wantedKind = null;
        }
    }

    private static CommandSyntaxException createError(String key, ResourceLocation boss) {
        return new DynamicCommandExceptionType(id -> Component.translatableEscape(key, id)).create(boss);
    }
}
