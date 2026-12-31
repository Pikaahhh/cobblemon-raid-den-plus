package dev.raiddenplus.mega;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.cobblemon.mod.common.pokemon.properties.UnaspectPropertyType;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.*;
import java.util.stream.Stream;

public final class TeraDisplayCommands {
    private static final String TAG = "raid_den_plus_tera_show";
    private static final String NO_TYPE = "none";
    private static final List<String> TERA_TYPES = List.of("normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison",
            "ground", "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy", "stellar");
    private static final String[] TEST_ROW = {"gholdengo", "miraidon", "kingambit", "sephiredge", "voltorb", "gardevoir aspect=mega",
            "phantasmare", "doduo"};
    private static final double SHOW_DISTANCE = 3.5;
    private static final double ROW_DISTANCE = 6;
    private static final double MIN_GAP = 3.5;
    private static final double MIN_ROW_SPACING = 4;
    private static final int MAX_IN_ROW = 8;
    private static final int NEARBY_RADIUS = 24;
    private static final int HATS_PER_ROW = 7;
    private static final Map<UUID, List<Entity>> DISPLAYED = new HashMap<>();
    private static final Set<UUID> LIVE_COPIES = new HashSet<>();

    private record DisplayCopy(String type, String pokemon) {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            DISPLAYED.clear();
            LIVE_COPIES.clear();
        });
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && !LIVE_COPIES.contains(entity.getUUID())) {
                event.setCanceled(true);
            }
        });

        DevCommands.register(dev -> dev.then(Commands.literal("tera")
                .then(createDisplayCommand("show", context -> place(context, createWanted(getType(context), getPokemon(context)),
                SHOW_DISTANCE)))
                .then(createDisplayCommand("row", context -> place(context, createWanted(getType(context), getPokemon(context).split(",")),
                ROW_DISTANCE)))
                .then(createDisplayCommand("compare", context -> place(context,
                List.of(new DisplayCopy(NO_TYPE, getPokemon(context)), new DisplayCopy(getType(context), getPokemon(context))),
                SHOW_DISTANCE)))
                .then(Commands.literal("testrow")
                        .executes(context -> place(context, createWanted("steel", TEST_ROW), ROW_DISTANCE))
                        .then(typeArgument()
                                .executes(context -> place(context, createWanted(getType(context), TEST_ROW), ROW_DISTANCE))))
                .then(Commands.literal("allhats")
                        .then(Commands.argument("pokemon", StringArgumentType.greedyString())
                                .executes(context -> place(context, TERA_TYPES.stream()
                                .map(type -> new DisplayCopy(type, getPokemon(context))).toList(), ROW_DISTANCE, TERA_TYPES.size(),
                                HATS_PER_ROW))))
                .then(Commands.literal("clear").executes(context -> {
                    int count = clear(context.getSource().getPlayerOrException());
                    context.getSource().sendSuccess(() -> Component.literal("[tera] " + count + " display copies taken away"), false);
                    return count;
                }))
                .then(Commands.literal("nearby")
                        .then(typeArgument("off")
                                .executes(context -> setNearbyType(context, NEARBY_RADIUS))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 128))
                                        .executes(context -> setNearbyType(context,
                                        IntegerArgumentType.getInteger(context, "radius"))))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createDisplayCommand(String name, Command<CommandSourceStack> command) {
        return Commands.literal(name)
                .then(typeArgument(NO_TYPE)
                        .then(Commands.argument("pokemon", StringArgumentType.greedyString()).executes(command)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> typeArgument(String... extraTypes) {
        return Commands.argument("type", StringArgumentType.word())
                .suggests((context, builder) ->
                        SharedSuggestionProvider.suggest(Stream.concat(TERA_TYPES.stream(), Stream.of(extraTypes)), builder));
    }

    private static String getType(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "type").toLowerCase(Locale.ROOT);
    }

    private static String getPokemon(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "pokemon");
    }

    private static List<DisplayCopy> createWanted(String type, String... pokemon) {
        return Stream.of(pokemon).filter(name -> !name.isBlank()).map(name -> new DisplayCopy(type, name.trim())).toList();
    }

    private static int place(CommandContext<CommandSourceStack> context, List<DisplayCopy> wanted,
            double distance) throws CommandSyntaxException {
        return place(context, wanted, distance, MAX_IN_ROW, MAX_IN_ROW);
    }

    private static int place(CommandContext<CommandSourceStack> context, List<DisplayCopy> wanted, double distance, int limit, int perRow)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        for (DisplayCopy copy : wanted) {
            if (!copy.type.equals(NO_TYPE) && !TERA_TYPES.contains(copy.type)) return sendUnknownType(context, copy.type, NO_TYPE);
        }
        clear(player);
        ServerLevel level = player.serverLevel();
        Vec3 playerPos = player.position();
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        List<PokemonEntity> entities = new ArrayList<>();
        List<String> messages = new ArrayList<>();
        for (DisplayCopy copy : wanted.subList(0, Math.min(limit, wanted.size()))) {
            try {
                Pokemon pokemon = PokemonProperties.Companion.parse(copy.pokemon + " uncatchable=yes").create();
                if (!copy.type.equals(NO_TYPE)) AspectPropertyType.INSTANCE.fromString("msd:tera_" + copy.type).apply(pokemon);
                entities.add(new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON));
                messages.add(copy.type + " " + pokemon.getSpecies().getName() + " " + pokemon.getForm().getName() + " "
                        + pokemon.getAspects());
            } catch (RuntimeException e) {
                messages.add(copy.pokemon + ": " + e.getMessage());
                RaidDenPlus.LOGGER.warn("Couldn't make a Tera display copy of {}: {}", copy.pokemon, e.toString());
            }
        }

        double[] offsets = new double[entities.size()];
        double widest = 0;
        for (int i = 0; i < entities.size(); i++) {
            widest = Math.max(widest, entities.get(i).getBbWidth());
            if (i % perRow != 0) {
                offsets[i] = offsets[i - 1] + Math.max(MIN_GAP, (entities.get(i - 1).getBbWidth() + entities.get(i).getBbWidth()) / 2 + 1);
            }
        }

        List<Entity> spawned = new ArrayList<>();
        for (int i = 0; i < entities.size(); i++) {
            PokemonEntity entity = entities.get(i);
            double rowOffset = i / perRow * Math.max(MIN_ROW_SPACING, widest + 2);
            double rowCentre = offsets[Math.min(entities.size(), (i / perRow + 1) * perRow) - 1] / 2;
            Vec3 pos = playerPos.add(forward.scale(distance + rowOffset + entity.getBbWidth() / 2)).add(side.scale(offsets[i] - rowCentre));
            BlockPos column = BlockPos.containing(pos.x, pos.y + 2, pos.z);
            double y = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).getY();
            if (Math.abs(y - player.getY()) > 6) y = player.getY();
            entity.setPos(pos.x, y, pos.z);
            float yaw = (float) (Mth.atan2(playerPos.z - pos.z, playerPos.x - pos.x) * Mth.RAD_TO_DEG) - 90f;
            entity.setYRot(yaw);
            entity.yRotO = yaw;
            entity.setYBodyRot(yaw);
            entity.yBodyRotO = yaw;
            entity.setYHeadRot(yaw);
            entity.setNoAi(true);
            entity.setInvulnerable(true);
            entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
            entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
            entity.addTag(TAG);
            LIVE_COPIES.add(entity.getUUID());
            if (level.addFreshEntity(entity)) {
                spawned.add(entity);
            } else {
                LIVE_COPIES.remove(entity.getUUID());
                messages.add(entity.getPokemon().getSpecies().getName() + ": couldn't be put in the world");
            }
        }

        DISPLAYED.put(player.getUUID(), spawned);
        context.getSource().sendSuccess(() -> Component.literal("[tera] left to right: " + String.join("; ", messages)), false);
        return spawned.size();
    }

    private static int sendUnknownType(CommandContext<CommandSourceStack> context, String type, String extraType) {
        context.getSource().sendFailure(Component.literal("[tera] not a Tera type: " + type + " (" + String.join(", ", TERA_TYPES) + ", "
                + extraType + ")"));
        return 0;
    }

    private static int clear(ServerPlayer player) {
        List<Entity> shown = DISPLAYED.remove(player.getUUID());
        if (shown == null) return 0;
        for (Entity entity : shown) {
            LIVE_COPIES.remove(entity.getUUID());
            entity.discard();
        }
        return shown.size();
    }

    private static int setNearbyType(CommandContext<CommandSourceStack> context, int radius) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String type = getType(context);
        boolean turnOff = type.equals("off");
        if (!turnOff && !TERA_TYPES.contains(type)) return sendUnknownType(context, type, "off");

        List<String> names = new ArrayList<>();
        for (PokemonEntity entity : player.level()
                .getEntitiesOfClass(PokemonEntity.class, new AABB(player.blockPosition()).inflate(radius))) {
            Pokemon pokemon = entity.getPokemon();
            for (String aspect : List.copyOf(pokemon.getAspects())) {
                if (aspect.startsWith("msd:tera_")) UnaspectPropertyType.INSTANCE.fromString(aspect).apply(pokemon);
            }
            if (!turnOff) AspectPropertyType.INSTANCE.fromString("msd:tera_" + type).apply(pokemon);
            names.add(pokemon.getSpecies().getName());
        }

        String message = "[tera] " + (turnOff ? "Tera look off" : type + " Tera look") + " on " + names.size() + " Pokémon within "
                + radius + ": "
                + String.join(", ", names);
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return names.size();
    }
}
