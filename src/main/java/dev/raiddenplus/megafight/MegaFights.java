package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.pokemon.IVs;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/** The Mega fights running on the server and everything around them. */
public final class MegaFights {
    static final double GATHER = 32;
    static final String RECREATE_BOSS = "absol";
    static final String RECREATE_PARTNER = "lucario";
    static final String RECREATE_ITEM = "mega_showdown:lucarionite";
    static final int RECREATE_BOSS_LEVEL = 25;
    static final int RECREATE_PARTNER_LEVEL = 28;
    static final List<String> RECREATE_MOVES = List.of("aurasphere", "rocksmash", "bulletpunch", "protect");
    static final String BORROWED = "raid_den_plus_megafight_borrowed";
    static final List<MegaFight> FIGHTS = new ArrayList<>();
    static final Map<UUID, MegaFight> BY_PLAYER = new HashMap<>();
    static final Set<UUID> LIVE = new HashSet<>();

    private MegaFights() {
    }

    public static void register() {
        MegaFightNet.register();
        PartnerSizes.register();
        MegaEntrance.register();
        MegaWin.register();
        MegaChoice.register();
        MegaDuel.register();
        Packets.onServer(MegaFightNet.Input.TYPE, (payload, from) -> {
            from.server.execute(() -> {
                MegaFight fight = BY_PLAYER.get(from.getUUID());
                if (fight != null) fight.input(from, payload);
            });
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MegaFights.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            MegaFight fight = BY_PLAYER.get(player.getUUID());
            Fighter f = fight == null ? null : fight.fighters.get(player.getUUID());
            if (f != null) fight.leave(f, player);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> event.getEntity().getServer().execute(() -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (BY_PLAYER.containsKey(player.getUUID())) return;
            removeBorrowed(player);
            undoMegas(player);
        }));
        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, event -> {
            if (!event.getEntity().level().isClientSide() && event.getTarget().getTags().contains(MegaFight.TAG)) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> ZaDamage.selfCheck());
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (MegaFight fight : List.copyOf(FIGHTS)) {
                fight.close();
            }
            FIGHTS.clear();
            BY_PLAYER.clear();
            LIVE.clear();
            MegaFight.devNoTrainerDamage = false;
        });
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(MegaFight.TAG) && !LIVE.contains(entity.getUUID())) {
                RaidDenPlus.LOGGER.debug("Removed a leftover Mega fight {} loaded from the save", entity.getName().getString());
                event.setCanceled(true);
            }
        });
        if (!DevBuild.on()) return;
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class,
                event -> event.getDispatcher()
                        .register(Commands.literal("raiddenplus")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.literal("megafight")
                                        .then(Commands.literal("stop").executes(MegaFights::stop))
                                        .then(Commands.literal("recreate").executes(MegaFights::recreate))
                                        .then(Commands.literal("without")
                                                .then(Commands.argument("layers", StringArgumentType.greedyString())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                                Stream.concat(EntranceLayers.ALL.stream(), Stream.of("all", "nothing")), b))
                                                        .executes(c -> {
                                                            EntranceLayers.without(StringArgumentType.getString(c, "layers"));
                                                            c.getSource()
                                                                    .sendSuccess(() -> Component.literal(
                                                                            "[megafight] the entrance leaves out " + EntranceLayers.left()),
                                                                            false);
                                                            return 1;
                                                        })))
                                        .then(MegaFightTell.command())
                                        .then(MegaKnockouts.command())
                                        .then(Commands.literal("input")
                                                .then(Commands.argument("action", IntegerArgumentType.integer(0, 11))
                                                        .then(Commands.argument("arg", IntegerArgumentType.integer(-1, 100))
                                                                .executes(MegaFights::devInput))))
                                        .then(Commands.literal("use")
                                                .then(Commands.argument("move", StringArgumentType.word()).executes(MegaFights::devUse)))
                                        .then(Commands.literal("god").executes(c -> {
                                            MegaFight.devNoTrainerDamage = !MegaFight.devNoTrainerDamage;
                                            c.getSource()
                                                    .sendSuccess(() -> Component.literal("[megafight] trainer and partner damage "
                                                            + (MegaFight.devNoTrainerDamage ? "off" : "on")), false);
                                            return 1;
                                        }))
                                        .then(Commands.argument("species", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(megaSpecies(), b))
                                                .executes(c -> start(c, -1))
                                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 100))
                                                        .executes(c -> start(c, IntegerArgumentType.getInteger(c, "level"))))))));
    }

    private static int devUse(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MegaFight fight = BY_PLAYER.get(p.getUUID());
        int slot = fight == null ? -1 : fight.devSlot(p, StringArgumentType.getString(c, "move"));
        if (slot < 0) return 0;
        fight.input(p, new MegaFightNet.Input(MegaFightNet.MOVE, slot, 0, 1));
        return 1;
    }

    private static int devInput(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MegaFight fight = BY_PLAYER.get(p.getUUID());
        if (fight == null) return 0;
        int action = IntegerArgumentType.getInteger(c, "action");
        if (action > MegaFightNet.LOCK) {
            fight.dev(p, action, Math.max(0, IntegerArgumentType.getInteger(c, "arg")));
            return 1;
        }
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        fight.input(p, new MegaFightNet.Input(action, IntegerArgumentType.getInteger(c, "arg"), -Mth.sin(yaw), Mth.cos(yaw)));
        return 1;
    }

    private static void tick(MinecraftServer server) {
        if (FIGHTS.isEmpty()) return;
        for (MegaFight fight : List.copyOf(FIGHTS)) {
            try {
                fight.tick();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Mega fight {} failed, ending it", fight.describe(), e);
                fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
            }
            if (fight.done) FIGHTS.remove(fight);
        }
    }

    private static Set<String> megaSpecies() {
        Set<String> out = new TreeSet<>();
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        out.addAll(List.of(ZaBosses.ZYGARDE, ZaBosses.CELLS_10, ZaBosses.CELLS_50, ZaBosses.COMPLETE, ZaBosses.ZYGARDE_MEGA));
        if (megas == null) return out;
        for (MegaGimmick g : megas) {
            for (String name : g.pokemons()) {
                Species s = PokemonSpecies.getByName(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""));
                if (s != null) out.add(s.getResourceIdentifier().getPath());
            }
        }
        return out;
    }

    private static int start(CommandContext<CommandSourceStack> c, int level) throws CommandSyntaxException {
        ServerPlayer caller = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "species").toLowerCase(Locale.ROOT);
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
            c.getSource().sendFailure(Component.literal("[megafight] no species " + name));
            return 0;
        }
        if (BY_PLAYER.containsKey(caller.getUUID())) {
            c.getSource().sendFailure(Component.literal("[megafight] you're already in a Mega fight (/raiddenplus megafight stop)"));
            return 0;
        }
        List<ServerPlayer> near = new ArrayList<>(caller.serverLevel().players());
        near.removeIf(p -> p.distanceToSqr(caller) > GATHER * GATHER || !MegaRaids.able(p));
        near.sort(Comparator.comparingDouble(p -> p.distanceToSqr(caller)));
        if (!near.contains(caller)) {
            c.getSource().sendFailure(Component.literal("[megafight] you need a healthy Pokémon in your party, and not to be in a battle"));
            return 0;
        }
        if (near.size() > MegaFight.MAX_PLAYERS) near = new ArrayList<>(near.subList(0, MegaFight.MAX_PLAYERS));
        if (level < 0) {
            level = 5;
            for (ServerPlayer p : near) {
                for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(p)) {
                    if (pokemon == null || pokemon.getCurrentHealth() <= 0) continue;
                    level = Math.max(level, pokemon.getLevel());
                    break;
                }
            }
        }
        List<String> said = new ArrayList<>();
        MegaFight fight = MegaFight.start(caller, species, form, level, near, said);
        String line = "[megafight] " + String.join("; ", said)
                + (fight == null ? "" : "; players: " + String.join(", ", near.stream().map(p -> p.getName().getString()).toList()));
        RaidDenPlus.LOGGER.debug(line);
        if (fight == null) {
            c.getSource().sendFailure(Component.literal(line));
            return 0;
        }
        FIGHTS.add(fight);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int recreate(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer caller = c.getSource().getPlayerOrException();
        if (BY_PLAYER.containsKey(caller.getUUID()) || BattleRegistry.getBattleByParticipatingPlayer(caller) != null) {
            c.getSource().sendFailure(Component.literal("[megafight] finish your fight or battle first (/raiddenplus megafight stop)"));
            return 0;
        }
        Species boss = PokemonSpecies.getByName(RECREATE_BOSS);
        if (boss == null) {
            c.getSource().sendFailure(Component.literal("[megafight] no " + RECREATE_BOSS));
            return 0;
        }
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(caller);
        removeBorrowed(caller);
        int free = -1;
        for (int i = 0; i < 6 && free < 0; i++) {
            if (party.get(i) == null) free = i;
        }
        if (free < 0) {
            c.getSource()
                    .sendFailure(Component.literal(
                            "[megafight] make room for one Pokémon in your party: the recreate lends you a Lucario for the fight"));
            return 0;
        }
        Pokemon lucario;
        try {
            lucario = PokemonProperties.Companion.parse(RECREATE_PARTNER + " level=" + RECREATE_PARTNER_LEVEL + " gender=male").create();
        } catch (RuntimeException e) {
            c.getSource().sendFailure(Component.literal("[megafight] couldn't make the Lucario: " + e.getMessage()));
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
        lucario.getPersistentData().putInt(BORROWED, free);
        party.set(free, lucario);
        if (free != 0) party.swap(0, free);
        List<String> said = new ArrayList<>();
        MegaFight fight = MegaFight.start(caller, boss, RECREATE_BOSS_LEVEL, List.of(caller), said);
        if (fight == null) {
            removeBorrowed(caller);
            c.getSource().sendFailure(Component.literal("[megafight] " + String.join("; ", said)));
            return 0;
        }
        FIGHTS.add(fight);
        String line = "[megafight] recreate: Rogue Mega Absol Lv. " + RECREATE_BOSS_LEVEL + " vs your borrowed Lucario Lv. "
                + RECREATE_PARTNER_LEVEL + " (" + lucario.getMaxHealth() + " HP, " + String.join(", ", RECREATE_MOVES) + ", holding "
                + (stone != Items.AIR ? RECREATE_ITEM : "nothing") + "; Mega Evolving also needs Mega Showdown's Mega Bracelet on you); "
                + String.join("; ", said);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    static void removeBorrowed(ServerPlayer player) {
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(player);
        for (int i = 0; i < 6; i++) {
            Pokemon p = party.get(i);
            if (p == null || !p.getPersistentData().contains(BORROWED)) continue;
            int from = Mth.clamp(p.getPersistentData().getInt(BORROWED), 0, 5);
            if (p.getEntity() != null) p.recall();
            if (i != from) party.swap(i, from);
            party.remove(p);
            RaidDenPlus.LOGGER.debug("Took the borrowed recreate {} back from {}", p.getSpecies().getName(), player.getName().getString());
            return;
        }
    }

    private static void undoMegas(ServerPlayer player) {
        for (Pokemon p : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (p != null && p.getPersistentData().contains(MegaFight.MEGA_MARK)) MegaFight.undoMega(p);
        }
    }

    private static int stop(CommandContext<CommandSourceStack> c) {
        MegaFight fight = null;
        ServerPlayer caller = c.getSource().getPlayer();
        if (caller != null) fight = BY_PLAYER.get(caller.getUUID());
        if (fight == null) fight = nearest(c.getSource());
        if (fight == null) {
            c.getSource().sendFailure(Component.literal("[megafight] no Mega fight to stop"));
            return 0;
        }
        String what = fight.describe();
        fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        c.getSource().sendSuccess(() -> Component.literal("[megafight] stopped: " + what), false);
        return 1;
    }

    private static @Nullable MegaFight nearest(CommandSourceStack source) {
        MegaFight best = null;
        double near = Double.MAX_VALUE;
        for (MegaFight f : FIGHTS) {
            if (f.over || f.level != source.getLevel()) continue;
            double d = f.boss.entity.position().distanceToSqr(source.getPosition());
            if (d < near) {
                near = d;
                best = f;
            }
        }
        return best;
    }
}
