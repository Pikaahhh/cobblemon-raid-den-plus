package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.platform.events.PlatformEvents;
import com.cobblemon.mod.common.pokemon.*;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import kotlin.Unit;
import net.minecraft.commands.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

public final class MegaFights {
    static final double JOIN_RANGE = 32;
    static final String RECREATE_BOSS = "absol";
    static final String RECREATE_PARTNER = "lucario";
    static final String RECREATE_ITEM = "mega_showdown:lucarionite";
    static final int RECREATE_BOSS_LEVEL = 25;
    static final int RECREATE_PARTNER_LEVEL = 28;
    static final List<String> RECREATE_MOVES = List.of("aurasphere", "rocksmash", "bulletpunch", "protect");
    static final String BORROWED_KEY = "raid_den_plus_megafight_borrowed";
    static final List<MegaFight> FIGHTS = new ArrayList<>();
    static final Map<UUID, MegaFight> BY_PLAYER = new HashMap<>();
    static final Set<UUID> LIVE_ENTITIES = new HashSet<>();

    private MegaFights() {}

    public static void register() {
        MegaFightNet.register();
        PartnerSizes.register();
        MegaEntrance.register();
        MegaWin.register();
        MegaChoice.register();
        MegaDuel.register();
        Packets.registerToServer(MegaFightNet.Input.TYPE, MegaFightNet.Input.CODEC, (payload, player) -> player.server.execute(() -> {
            MegaFight fight = BY_PLAYER.get(player.getUUID());
            if (fight != null) fight.orders.handleInput(player, payload);
        }));

        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        // Has to run before Cobblemon saves their party or they come back to an older one
        PlatformEvents.SERVER_PLAYER_LOGOUT.subscribe(Priority.HIGH, event -> {
            ServerPlayer player = event.getPlayer();
            MegaFight fight = BY_PLAYER.get(player.getUUID());
            Fighter fighter = fight == null ? null : fight.fighters.get(player.getUUID());
            if (fighter != null) fight.trainers.removeFighter(fighter, player);
            return Unit.INSTANCE;
        });

        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> event.getEntity().getServer().execute(() -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (BY_PLAYER.containsKey(player.getUUID())) return;
            removeBorrowed(player);
            revertMegas(player);
            for (Pokemon pokemon : Partners.getParty(player)) if (pokemon != null) Forms.revertPokemon(pokemon);
        }));

        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, event -> {
            if (!event.getEntity().level().isClientSide() && event.getTarget().getTags().contains(MegaFight.FIGHT_TAG)) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (MegaFight fight : List.copyOf(FIGHTS)) fight.close();
            FIGHTS.clear();
            BY_PLAYER.clear();
            LIVE_ENTITIES.clear();
            MegaFight.devNoTrainerDamage = false;
        });

        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(MegaFight.FIGHT_TAG)
                    && !LIVE_ENTITIES.contains(entity.getUUID())) {
                event.setCanceled(true);
            }
        });

        if (DevBuild.isDevBuild()) {
            NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> event.getDispatcher().register(createDevCommand()));
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createDevCommand() {
        var layers = Commands.argument("layers", StringArgumentType.greedyString())
                .suggests((context, builder) ->
                        SharedSuggestionProvider.suggest(Stream.concat(EntranceLayers.ALL.stream(), Stream.of("all", "nothing")), builder))
                .executes(MegaFights::leaveOutLayers);
        var input = Commands.argument("action", IntegerArgumentType.integer(0, 11))
                .then(Commands.argument("arg", IntegerArgumentType.integer(-1, 100))
                        .executes(MegaFights::sendDevInput));
        var species = Commands.argument("species", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(getMegaSpecies(), builder))
                .executes(context -> startFight(context, -1))
                .then(Commands.argument("level", IntegerArgumentType.integer(1, 100))
                        .executes(context -> startFight(context, IntegerArgumentType.getInteger(context, "level"))));
        return Commands.literal("raiddenplus")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("megafight")
                        .then(Commands.literal("stop").executes(MegaFights::stopFight))
                        .then(Commands.literal("recreate").executes(MegaFights::startRecreation))
                        .then(Commands.literal("without").then(layers))
                        .then(TestStepPacket.command())
                        .then(MegaKnockouts.command())
                        .then(MegaFightCheck.command())
                        .then(Commands.literal("input").then(input))
                        .then(Commands.literal("use")
                                .then(Commands.argument("move", StringArgumentType.word())
                                        .executes(MegaFights::useDevMove)))
                        .then(Commands.literal("god").executes(MegaFights::toggleDamage))
                        .then(species));
    }

    private static int leaveOutLayers(CommandContext<CommandSourceStack> context) {
        EntranceLayers.setDisabled(StringArgumentType.getString(context, "layers"));
        context.getSource().sendSuccess(() -> Component.literal("[megafight] the entrance leaves out "
                + EntranceLayers.describeDisabled()), false);
        return 1;
    }

    private static int toggleDamage(CommandContext<CommandSourceStack> context) {
        MegaFight.devNoTrainerDamage = !MegaFight.devNoTrainerDamage;
        context.getSource().sendSuccess(() -> Component.literal("[megafight] trainer and partner damage "
                + (MegaFight.devNoTrainerDamage ? "off" : "on")), false);
        return 1;
    }

    private static int useDevMove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MegaFight fight = BY_PLAYER.get(player.getUUID());
        int slot = -1;
        if (fight != null) slot = fight.trainers.findMoveSlot(player, StringArgumentType.getString(context, "move"));
        if (slot < 0) return 0;
        fight.orders.handleInput(player, new MegaFightNet.Input(MegaFightNet.MOVE, slot, 0, 1));
        return 1;
    }

    private static int sendDevInput(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MegaFight fight = BY_PLAYER.get(player.getUUID());
        if (fight == null) return 0;
        int action = IntegerArgumentType.getInteger(context, "action");
        if (action > MegaFightNet.LOCK) {
            fight.runDevCommand(player, action, Math.max(0, IntegerArgumentType.getInteger(context, "arg")));
            return 1;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        fight.orders.handleInput(player, new MegaFightNet.Input(action, IntegerArgumentType.getInteger(context, "arg"), -Mth.sin(yaw),
                Mth.cos(yaw)));
        return 1;
    }

    private static void tick() {
        if (FIGHTS.isEmpty()) return;
        for (MegaFight fight : List.copyOf(FIGHTS)) {
            try {
                fight.tick();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Mega fight {} failed, ending it", fight.describe(), e);
                fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
            }
            if (fight.isCleanedUp) FIGHTS.remove(fight);
        }
    }

    private static Set<String> getMegaSpecies() {
        Set<String> names = new TreeSet<>();
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        names.addAll(List.of(ZaBosses.ZYGARDE, ZaBosses.CELLS_10, ZaBosses.CELLS_50, ZaBosses.COMPLETE, ZaBosses.ZYGARDE_MEGA));
        if (megas == null) return names;
        for (MegaGimmick mega : megas) {
            for (String name : mega.pokemons()) {
                Species species = PokemonSpecies.getByName(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""));
                if (species != null) names.add(species.getResourceIdentifier().getPath());
            }
        }
        return names;
    }

    private static int startFight(CommandContext<CommandSourceStack> context, int level) throws CommandSyntaxException {
        ServerPlayer caller = context.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(context, "species").toLowerCase(Locale.ROOT);
        String form = "";
        if (name.matches(ZaBosses.ZYGARDE + "(10|50|100|mega)")) {
            form = name.substring(ZaBosses.ZYGARDE.length());
            name = ZaBosses.ZYGARDE;
        } else if (name.equals(ZaBosses.ABSOL_Z)) {
            form = "z";
            name = ZaBosses.ABSOL;
        } else if (name.matches("[a-z]+_[xy]")) {
            form = name.substring(name.length() - 1);
            name = name.substring(0, name.length() - 2);
        }

        Species species = PokemonSpecies.getByName(name);
        if (species == null) {
            context.getSource().sendFailure(Component.literal("[megafight] no species " + name));
            return 0;
        }
        if (BY_PLAYER.containsKey(caller.getUUID())) {
            context.getSource().sendFailure(Component.literal("[megafight] you're already in a Mega fight (/raiddenplus megafight stop)"));
            return 0;
        }
        List<ServerPlayer> nearbyPlayers = new ArrayList<>(caller.serverLevel().players());
        nearbyPlayers.removeIf(player -> player.distanceToSqr(caller) > JOIN_RANGE * JOIN_RANGE || !MegaRaids.canJoin(player));
        nearbyPlayers.sort(Comparator.comparingDouble(player -> player.distanceToSqr(caller)));
        if (!nearbyPlayers.contains(caller)) {
            context.getSource().sendFailure(Component.literal("[megafight] you need a healthy Pokémon in your party, and not to be in a battle"));
            return 0;
        }
        if (nearbyPlayers.size() > MegaFight.MAX_PLAYERS) nearbyPlayers = new ArrayList<>(nearbyPlayers.subList(0, MegaFight.MAX_PLAYERS));
        if (level < 0) {
            level = 5;
            for (ServerPlayer player : nearbyPlayers) {
                for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                    if (pokemon == null || pokemon.getCurrentHealth() <= 0) continue;
                    level = Math.max(level, pokemon.getLevel());
                    break;
                }
            }
        }

        List<String> messages = new ArrayList<>();
        MegaFight fight = MegaFight.startFromCommand(caller, species, form, level, nearbyPlayers, messages);
        String message = "[megafight] " + String.join("; ", messages)
                + (fight == null ? "" : "; players: " + String.join(", ",
                nearbyPlayers.stream().map(player -> player.getName().getString()).toList()));
        if (fight == null) {
            context.getSource().sendFailure(Component.literal(message));
            return 0;
        }
        FIGHTS.add(fight);
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int startRecreation(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer caller = context.getSource().getPlayerOrException();
        if (BY_PLAYER.containsKey(caller.getUUID()) || BattleRegistry.getBattleByParticipatingPlayer(caller) != null) {
            context.getSource().sendFailure(Component.literal("[megafight] finish your fight or battle first (/raiddenplus megafight stop)"));
            return 0;
        }

        Species boss = PokemonSpecies.getByName(RECREATE_BOSS);
        if (boss == null) {
            context.getSource().sendFailure(Component.literal("[megafight] no " + RECREATE_BOSS));
            return 0;
        }
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(caller);
        removeBorrowed(caller);
        int freeSlot = -1;
        for (int i = 0; i < 6 && freeSlot < 0; i++) if (party.get(i) == null) freeSlot = i;
        if (freeSlot < 0) {
            context.getSource()
                    .sendFailure(Component.literal(
                            "[megafight] make room for one Pokémon in your party: the recreate lends you a Lucario for the fight"));
            return 0;
        }

        Pokemon lucario;
        try {
            lucario = PokemonProperties.Companion.parse(RECREATE_PARTNER + " level=" + RECREATE_PARTNER_LEVEL + " gender=male").create();
        } catch (RuntimeException e) {
            context.getSource().sendFailure(Component.literal("[megafight] couldn't make the Lucario: " + e.getMessage()));
            return 0;
        }

        for (Stats stat : new Stats[]{Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED}) {
            lucario.setIV(stat, IVs.MAX_VALUE);
        }
        lucario.getMoveSet().clear();
        for (int i = 0; i < RECREATE_MOVES.size(); i++) {
            MoveTemplate move = Moves.getByName(RECREATE_MOVES.get(i));
            if (move != null) lucario.getMoveSet().setMove(i, move.create());
        }

        Item stone = BuiltInRegistries.ITEM.get(ResourceLocation.parse(RECREATE_ITEM));
        if (stone != Items.AIR) lucario.setHeldItem$common(new ItemStack(stone));
        lucario.heal();
        lucario.getPersistentData().putInt(BORROWED_KEY, freeSlot);
        party.set(freeSlot, lucario);
        if (freeSlot != 0) party.swap(0, freeSlot);
        List<String> messages = new ArrayList<>();
        MegaFight fight = MegaFight.startFromCommand(caller, boss, "", RECREATE_BOSS_LEVEL, List.of(caller), messages);
        if (fight == null) {
            removeBorrowed(caller);
            context.getSource().sendFailure(Component.literal("[megafight] " + String.join("; ", messages)));
            return 0;
        }

        FIGHTS.add(fight);
        String message = "[megafight] recreate: Rogue Mega Absol Lv. " + RECREATE_BOSS_LEVEL + " vs your borrowed Lucario Lv. "
                + RECREATE_PARTNER_LEVEL + " (" + lucario.getMaxHealth() + " HP, " + String.join(", ", RECREATE_MOVES) + ", holding "
                + (stone != Items.AIR ? RECREATE_ITEM : "nothing") + "; Mega Evolving also needs Mega Showdown's Mega Bracelet on you); "
                + String.join("; ", messages);
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    static void removeBorrowed(ServerPlayer player) {
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(player);
        for (int i = 0; i < 6; i++) {
            Pokemon pokemon = party.get(i);
            if (pokemon == null || !pokemon.getPersistentData().contains(BORROWED_KEY)) continue;
            int originalSlot = Mth.clamp(pokemon.getPersistentData().getInt(BORROWED_KEY), 0, 5);
            if (pokemon.getEntity() != null) pokemon.recall();
            if (i != originalSlot) party.swap(i, originalSlot);
            party.remove(pokemon);
            return;
        }
    }

    private static void revertMegas(ServerPlayer player) {
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getPersistentData().contains(Partners.MEGA_MARK)) Partners.undoMega(pokemon);
        }
    }

    private static int stopFight(CommandContext<CommandSourceStack> context) {
        MegaFight fight = null;
        ServerPlayer caller = context.getSource().getPlayer();
        if (caller != null) fight = BY_PLAYER.get(caller.getUUID());
        if (fight == null) fight = findNearestFight(context.getSource());
        if (fight == null) {
            context.getSource().sendFailure(Component.literal("[megafight] no Mega fight to stop"));
            return 0;
        }
        String description = fight.describe();
        fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        context.getSource().sendSuccess(() -> Component.literal("[megafight] stopped: " + description), false);
        return 1;
    }

    private static @Nullable MegaFight findNearestFight(CommandSourceStack source) {
        return FIGHTS.stream().filter(fight -> !fight.isOver && fight.level == source.getLevel())
                .min(Comparator.comparingDouble(fight -> fight.boss.entity.position().distanceToSqr(source.getPosition()))).orElse(null);
    }
}
