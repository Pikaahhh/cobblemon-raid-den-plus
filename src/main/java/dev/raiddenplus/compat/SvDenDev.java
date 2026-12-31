package dev.raiddenplus.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

final class SvDenDev {
    private static final ResourceKey<Level> RAID_DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse("cobblemonraiddens:raid_dimension"));
    private static final BlockPos FIRST_DEN = new BlockPos(-2000 * 300, 0, 2000 * 300);
    private static final BlockPos SECOND_DEN = FIRST_DEN.offset(2000, 0, 0); // Raids never get that far out
    private static final List<String> TYPES = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel",
            "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy", "stellar", "none");

    static void register() {
        DevCommands.register(dev -> dev.then(Commands.literal("svden")
                .then(Commands.literal("spot").then(createArgument("where", List.of("players", "boss", "line", "side", "final"))
                .executes(SvDenDev::teleportToSpot))).then(createArgument("type", TYPES).executes(context -> placeDen(context, FIRST_DEN))
                .then(Commands.literal("second").executes(context -> placeDen(context, SECOND_DEN))))));
        DevCommands.register(dev -> dev.then(Commands.literal("wearheld")
                .executes(context -> CarriedBalls.devWearHeld(context.getSource().getPlayerOrException()))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> createArgument(String name, List<String> options) {
        return Commands.argument(name, StringArgumentType.word()).suggests((context, suggestions) -> {
            options.forEach(suggestions::suggest);
            return suggestions.buildFuture();
        });
    }

    private static int placeDen(CommandContext<CommandSourceStack> context, BlockPos centre) {
        ServerPlayer player = context.getSource().getPlayer();
        String type = StringArgumentType.getString(context, "type");
        if (player == null) return 0;
        if (!TYPES.contains(type)) return fail(context, "No den of type " + type + " (" + String.join(", ", TYPES) + ").");

        ServerLevel level = player.level().getServer().getLevel(RAID_DIMENSION);
        if (level == null) return fail(context, "Raid Dens' raid dimension isn't loaded.");
        ResourceLocation id = RaidDenPlus.id("raid_den/sv_" + type);
        StructureTemplate template = level.getServer().getStructureManager().get(id).orElse(null);
        BlockPos offset = readOffset(type);
        if (template == null || offset == null) return fail(context, "Den structure " + id + " missing.");
        BlockPos pos = centre.offset(offset);
        template.placeInWorld(level, pos, pos, new StructurePlaceSettings().setIgnoreEntities(true), RandomSource.create(0L),
                Block.UPDATE_CLIENTS);
        player.teleportTo(level, centre.getX() + 0.5, centre.getY(), centre.getZ() - 0.5, Set.of(), 180f, 0f);
        context.getSource().sendSuccess(() -> Component.literal("Scarlet/Violet den: " + type
                + " (look round; /crd dev svden spot boss|line|side|final)"), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> context, String reason) {
        context.getSource().sendFailure(Component.literal(reason));
        return 0;
    }

    private static int teleportToSpot(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null || player.level().dimension() != RAID_DIMENSION) return 0;
        double[] spot = switch (StringArgumentType.getString(context, "where")) {
            case "boss" -> new double[]{0, 1.0, 3.5, 0, 0};
            case "line" -> new double[]{0, 0.0, 4.3, 0, 0};
            case "side" -> new double[]{-6.0, 1.8, 25.0, 160, 6};
            case "final" -> new double[]{0, 0.0, -11.6, 0, -4};
            default -> new double[]{0, 0.0, 14.0, 180, 0};
        };
        player.teleportTo((ServerLevel) player.level(), FIRST_DEN.getX() + 0.5 + spot[0], FIRST_DEN.getY() + spot[1],
                FIRST_DEN.getZ() - 14.5 + spot[2], Set.of(), (float) spot[3], (float) spot[4]);
        return 1;
    }

    // Reads how far the den goes from the middle of its region. Raid Dens saves that in the structure file
    private static @Nullable BlockPos readOffset(String type) {
        try (InputStream input = SvDenDev.class.getResourceAsStream("/data/raid_den_plus/structure/raid_den/sv_" + type + ".nbt")) {
            if (input == null) return null;
            CompoundTag pois = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap()).getCompound("raid_pois");
            return new BlockPos((int) Math.round(pois.getDouble("offset_x")), (int) Math.round(pois.getDouble("offset_y")),
                    (int) Math.round(pois.getDouble("offset_z")));
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read den structure sv_{}: {}", type, e.toString());
            return null;
        }
    }
}
