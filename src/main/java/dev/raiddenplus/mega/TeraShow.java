package dev.raiddenplus.mega;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.cobblemon.mod.common.pokemon.properties.UnaspectPropertyType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dev-build commands for checking the Tera crown and crystal on many Pokémon at once. */
public final class TeraShow {
    static final String TAG = "raid_den_plus_tera_show";
    static final List<String> TYPES = List.of("normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison", "ground",
            "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy", "stellar");
    static final String NONE = "none";
    static final List<String> TEST_ROW = List.of("gholdengo", "miraidon", "kingambit", "sephiredge", "voltorb", "gardevoir aspect=mega",
            "phantasmare", "doduo");
    static final double SHOW_AHEAD = 3.5;
    static final double ROW_AHEAD = 6;
    static final double ROW_GAP = 3.5;
    static final int ROW_MAX = 8;
    static final int NEAR = 24;
    static final int HATS_PER_ROW = 7;
    static final double ROW_STEP = 4;
    private static final Map<UUID, List<Entity>> SHOWN = new HashMap<>();
    private static final Set<UUID> LIVE = new HashSet<>();

    private TeraShow() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            SHOWN.clear();
            LIVE.clear();
        });
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && !LIVE.contains(entity.getUUID()))
                event.setCanceled(true);
        });
        DevCommands.register(dev -> dev.then(Commands.literal("tera")
                .then(Commands.literal("show")
                        .then(type().then(Commands.argument("pokemon", StringArgumentType.greedyString())
                                .executes(c -> show(c, List.of(StringArgumentType.getString(c, "pokemon")), SHOW_AHEAD)))))
                .then(Commands.literal("row")
                        .then(type().then(Commands.argument("pokemon", StringArgumentType.greedyString())
                                .executes(c -> show(c, List.of(StringArgumentType.getString(c, "pokemon").split(",")), ROW_AHEAD)))))
                .then(Commands.literal("compare")
                        .then(type().then(Commands.argument("pokemon", StringArgumentType.greedyString())
                                .executes(c -> place(c,
                                        List.of(new String[]{NONE, StringArgumentType.getString(c, "pokemon")},
                                                new String[]{StringArgumentType.getString(c, "type").toLowerCase(Locale.ROOT),
                                                        StringArgumentType.getString(c, "pokemon")}),
                                        SHOW_AHEAD)))))
                .then(Commands.literal("testrow")
                        .executes(c -> testRow(c, "steel"))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(TYPES, b))
                                .executes(c -> testRow(c, StringArgumentType.getString(c, "type").toLowerCase(Locale.ROOT)))))
                .then(Commands.literal("allhats").then(Commands.argument("pokemon", StringArgumentType.greedyString()).executes(c -> {
                    List<String[]> wanted = new ArrayList<>();
                    for (String type : TYPES) {
                        wanted.add(new String[]{type, StringArgumentType.getString(c, "pokemon")});
                    }
                    return place(c, wanted, ROW_AHEAD, TYPES.size(), HATS_PER_ROW);
                })))
                .then(Commands.literal("clear").executes(c -> {
                    int n = clear(c.getSource().getPlayerOrException());
                    c.getSource().sendSuccess(() -> Component.literal("[tera] " + n + " display copies taken away"), false);
                    return n;
                }))
                .then(Commands.literal("nearby")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(withOff(), b))
                                .executes(c -> nearby(c, NEAR))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 128))
                                        .executes(c -> nearby(c, IntegerArgumentType.getInteger(c, "radius"))))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> type() {
        return Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(withNone(), b));
    }

    private static List<String> withNone() {
        List<String> out = new ArrayList<>(TYPES);
        out.add(NONE);
        return out;
    }

    private static int testRow(CommandContext<CommandSourceStack> c, String type) throws CommandSyntaxException {
        List<String[]> wanted = new ArrayList<>();
        for (String each : TEST_ROW) {
            wanted.add(new String[]{type, each});
        }
        return place(c, wanted, ROW_AHEAD);
    }

    private static List<String> withOff() {
        List<String> out = new ArrayList<>(TYPES);
        out.add("off");
        return out;
    }

    private static int show(CommandContext<CommandSourceStack> c, List<String> asked, double ahead) throws CommandSyntaxException {
        String type = StringArgumentType.getString(c, "type").toLowerCase(Locale.ROOT);
        List<String[]> wanted = new ArrayList<>();
        for (String each : asked) {
            if (!each.isBlank()) wanted.add(new String[]{type, each.trim()});
        }
        return place(c, wanted, ahead);
    }

    private static int place(CommandContext<CommandSourceStack> c, List<String[]> wanted, double ahead) throws CommandSyntaxException {
        return place(c, wanted, ahead, ROW_MAX, ROW_MAX);
    }

    private static int place(CommandContext<CommandSourceStack> c, List<String[]> wanted, double ahead, int most, int perRow)
            throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        for (String[] each : wanted) {
            if (!each[0].equals(NONE) && !TYPES.contains(each[0])) {
                c.getSource()
                        .sendFailure(Component.literal("[tera] not a Tera type: " + each[0] + " (" + String.join(", ", TYPES) + ", none)"));
                return 0;
            }
        }
        if (wanted.size() > most) wanted = wanted.subList(0, most);
        clear(player);
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.position();
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        List<PokemonEntity> built = new ArrayList<>();
        List<String> said = new ArrayList<>();
        for (String[] each : wanted) {
            try {
                Pokemon pokemon = PokemonProperties.Companion.parse(each[1] + " uncatchable=yes").create();
                if (!each[0].equals(NONE)) AspectPropertyType.INSTANCE.fromString("msd:tera_" + each[0]).apply(pokemon);
                built.add(new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON));
                said.add(each[0] + " " + pokemon.getSpecies().getName() + " " + pokemon.getForm().getName() + " " + pokemon.getAspects());
            } catch (RuntimeException e) {
                said.add(each[1] + ": " + e.getMessage());
                RaidDenPlus.LOGGER.warn("Couldn't make a Tera display copy of {}: {}", each[1], e.toString());
            }
        }
        double[] across = new double[built.size()];
        double[] middles = new double[built.size()];
        double widest = 0;
        for (int i = 0; i < built.size(); i++) {
            widest = Math.max(widest, built.get(i).getBbWidth());
            if (i % perRow != 0) {
                across[i] = across[i - 1] + Math.max(ROW_GAP, (built.get(i - 1).getBbWidth() + built.get(i).getBbWidth()) / 2 + 1);
            }
        }
        for (int i = 0; i < built.size(); i++) {
            middles[i] = across[Math.min(built.size() - 1, (i / perRow + 1) * perRow - 1)] / 2;
        }
        List<Entity> made = new ArrayList<>();
        for (int i = 0; i < built.size(); i++) {
            PokemonEntity entity = built.get(i);
            double behind = (i / perRow) * Math.max(ROW_STEP, widest + 2);
            Vec3 at = eye.add(forward.scale(ahead + behind + entity.getBbWidth() / 2)).add(side.scale(across[i] - middles[i]));
            BlockPos column = BlockPos.containing(at.x, at.y + 2, at.z);
            double y = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).getY();
            if (Math.abs(y - player.getY()) > 6) y = player.getY();
            entity.setPos(at.x, y, at.z);
            float yaw = (float) (Mth.atan2(eye.z - at.z, eye.x - at.x) * Mth.RAD_TO_DEG) - 90f;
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
            LIVE.add(entity.getUUID());
            if (!level.addFreshEntity(entity)) {
                LIVE.remove(entity.getUUID());
                said.add(entity.getPokemon().getSpecies().getName() + ": couldn't be put in the world");
                continue;
            }
            made.add(entity);
        }
        SHOWN.put(player.getUUID(), made);
        String line = "[tera] left to right: " + String.join("; ", said);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return made.size();
    }

    private static int clear(ServerPlayer player) {
        List<Entity> shown = SHOWN.remove(player.getUUID());
        if (shown == null) return 0;
        for (Entity entity : shown) {
            LIVE.remove(entity.getUUID());
            entity.discard();
        }
        return shown.size();
    }

    private static int nearby(CommandContext<CommandSourceStack> c, int radius) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String type = StringArgumentType.getString(c, "type").toLowerCase(Locale.ROOT);
        boolean off = type.equals("off");
        if (!off && !TYPES.contains(type)) {
            c.getSource().sendFailure(Component.literal("[tera] not a Tera type: " + type + " (" + String.join(", ", withOff()) + ")"));
            return 0;
        }
        List<String> names = new ArrayList<>();
        for (PokemonEntity entity : player.level()
                .getEntitiesOfClass(PokemonEntity.class, new AABB(player.blockPosition()).inflate(radius))) {
            Pokemon pokemon = entity.getPokemon();
            for (String aspect : List.copyOf(pokemon.getAspects())) {
                if (aspect.startsWith("msd:tera_")) UnaspectPropertyType.INSTANCE.fromString(aspect).apply(pokemon);
            }
            if (!off) AspectPropertyType.INSTANCE.fromString("msd:tera_" + type).apply(pokemon);
            names.add(pokemon.getSpecies().getName());
        }
        String line = "[tera] " + (off ? "Tera look off" : type + " Tera look") + " on " + names.size() + " Pokémon within " + radius + ": "
                + String.join(", ", names);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return names.size();
    }
}
