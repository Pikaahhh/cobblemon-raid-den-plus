package dev.raiddenplus.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

/**
 * Dev-build command for looking round a raid den without a raid. {@code svden <type>} places that type's den structure
 * (data/raid_den_plus/structure/raid_den/sv_&lt;type&gt;.nbt) at a grid point of Raid Dens' raid dimension far from any real raid
 * (DEV_GRID) and puts you on the players' spot facing the boss's plinth. Running it again with another type swaps the den in place.
 * {@code svden spot boss|line|side|final} moves you to fixed viewpoints: the battle side view, the trainer line's and the final shot's.
 */
final class SvDenDev {
    private static final ResourceKey<Level> RAID = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("cobblemonraiddens:raid_dimension"));
    private static final BlockPos DEV_GRID = new BlockPos(-2000 * 300, 0, 2000 * 300);
    /** A second grid point ("/crd dev svden &lt;type&gt; second"), so two dens can stand at once. */
    private static final BlockPos SECOND_GRID = DEV_GRID.offset(2000, 0, 0);
    private static final List<String> KINDS = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel",
            "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy", "stellar", "none");

    private SvDenDev() {}

    static void register() {
        DevCommands.register(dev -> dev
                .then(Commands.literal("svden")
                        .then(Commands.literal("spot").then(Commands.argument("where", StringArgumentType.word())
                                .suggests((ctx, b) -> { for (String s : List.of("players", "boss", "line", "side", "final")) b.suggest(s); return b.buildFuture(); })
                                .executes(SvDenDev::spot)))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((ctx, b) -> { KINDS.forEach(b::suggest); return b.buildFuture(); })
                                .executes(ctx -> den(ctx, DEV_GRID))
                                .then(Commands.literal("second").executes(ctx -> den(ctx, SECOND_GRID))))));
        DevCommands.register(dev -> dev.then(Commands.literal("wearheld").executes(ctx -> CarriedBalls.devWearHeld(ctx.getSource().getPlayerOrException()))));
    }

    private static int den(CommandContext<CommandSourceStack> ctx, BlockPos grid) {
        ServerPlayer player = ctx.getSource().getPlayer();
        String type = StringArgumentType.getString(ctx, "type");
        if (player == null) return 0;
        if (!KINDS.contains(type)) {
            ctx.getSource().sendFailure(Component.literal("No den of type " + type + " (" + String.join(", ", KINDS) + ")."));
            return 0;
        }
        ServerLevel level = player.level().getServer().getLevel(RAID);
        if (level == null) {
            ctx.getSource().sendFailure(Component.literal("Raid Dens' raid dimension isn't loaded."));
            return 0;
        }
        ResourceLocation id = RaidDenPlus.id("raid_den/sv_" + type);
        StructureTemplate template = level.getServer().getStructureManager().get(id).orElse(null);
        double[] offset = offset(type);
        if (template == null || offset == null) {
            ctx.getSource().sendFailure(Component.literal("Den structure " + id + " missing."));
            return 0;
        }
        BlockPos at = grid.offset((int) Math.round(offset[0]), (int) Math.round(offset[1]), (int) Math.round(offset[2]));
        template.placeInWorld(level, at, at, new StructurePlaceSettings().setIgnoreEntities(true), RandomSource.create(0L), Block.UPDATE_CLIENTS);
        player.teleportTo(level, grid.getX() + 0.5, grid.getY(), grid.getZ() - 0.5, Set.<RelativeMovement>of(), 180f, 0f);
        ctx.getSource().sendSuccess(() -> Component.literal("Scarlet/Violet den: " + type + " (look round; /crd dev svden spot boss|line|side|final)"), false);
        return 1;
    }

    /** Fixed viewpoints round the den. The boss's centre on the floor is the grid point + (0.5, 0, -14.5). */
    private static int spot(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || player.level().dimension() != RAID) return 0;
        double bx = DEV_GRID.getX() + 0.5, bz = DEV_GRID.getZ() - 14.5;
        double[] p = switch (StringArgumentType.getString(ctx, "where")) {
            case "boss" -> new double[]{bx, 1.0, bz + 3.5, 0, 0};                // in front of the boss on its plinth, looking out at the players' side
            case "line" -> new double[]{bx, 0.0, bz + 4.3, 0, 0};                 // between the boss and the trainers' line, looking at it
            case "side" -> new double[]{bx - 6.0, 1.8, bz + 25.0, 160, 6};        // the battle side view
            case "final" -> new double[]{bx, 0.0, bz - 11.6, 0, -4};              // behind the boss, low, as the intro's last shot
            default -> new double[]{bx, 0.0, bz + 14.0, 180, 0};                  // the players' spot
        };
        player.teleportTo((ServerLevel) player.level(), p[0], DEV_GRID.getY() + p[1], p[2], Set.<RelativeMovement>of(), (float) p[3], (float) p[4]);
        return 1;
    }

    /** The template's corner relative to the grid point, read from the structure's raid_pois tag. */
    private static double[] offset(String type) {
        try (InputStream in = SvDenDev.class.getResourceAsStream("/data/raid_den_plus/structure/raid_den/sv_" + type + ".nbt")) {
            if (in == null) return null;
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            CompoundTag pois = tag.getCompound("raid_pois");
            return new double[]{pois.getDouble("offset_x"), pois.getDouble("offset_y"), pois.getDouble("offset_z")};
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read den structure sv_{}: {}", type, e.toString());
            return null;
        }
    }
}
