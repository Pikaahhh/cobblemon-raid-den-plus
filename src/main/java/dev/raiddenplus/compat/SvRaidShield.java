package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.moves.*;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class SvRaidShield {
    private static final int MIN_STARS = 5;
    private static final int CHECK_INTERVAL_TICKS = 4;
    private static final int TICKS_BETWEEN_ACTS = 70;
    private static final int WAIT_AFTER_RAISE_TICKS = 110;
    private static final int WAIT_AFTER_BREAK_TICKS = 80;

    private static final int FULL_ORB_CHARGE = 3;
    private static final int STOLEN_ORB_CHARGE = 1;
    private static final int DEFAULT_DEX = 0;
    private static final String SHIELD_CONDITION = "raiddenplussvshield";
    private static final String TRANSLATION_PREFIX = "raid_den_plus.sv_raid.";

    static final int FX_RAISE = 0;
    static final int FX_HIT = 1;
    static final int FX_HIT_LAST = 2;
    static final int FX_BREAK = 3;
    static final int FX_BOSS = 4;
    static final int FX_PLAYERS = 5;
    static final int FX_ORB = 6;
    static final int FX_ORB_FULL = 7;
    static final int FX_STOP = 8;

    private static final List<String> FX_NAMES = List.of("raise", "hit", "hitlast", "break", "boss", "players", "orb", "orbfull", "stop");

    // What the raid screen needs to know about the shield and Tera Orb. bossId is sent one higher because -1 takes up 5 bytes
    public record State(float shieldLeft, int orbCharge, int maxOrbCharge, boolean hasTerastallized,
            int bossId) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_shield"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, State::shieldLeft,
                ByteBufCodecs.VAR_INT, State::orbCharge,
                ByteBufCodecs.VAR_INT, State::maxOrbCharge,
                ByteBufCodecs.BOOL, State::hasTerastallized,
                ByteBufCodecs.VAR_INT, state -> state.bossId + 1,
                (shield, orb, full, used, boss) -> new State(shield, orb, full, used, boss - 1));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Fx(int kind, int bossId) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(RaidDenPlus.id("sv_raid_shield_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Fx::kind,
                ByteBufCodecs.VAR_INT, effect -> effect.bossId + 1,
                (kind, boss) -> new Fx(kind, boss - 1));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static final class Shown {
        final Map<UUID, State> lastStates = new HashMap<>();

        void sendIfChanged(ServerPlayer player, State state) {
            if (!state.equals(lastStates.put(player.getUUID(), state))) Packets.send(player, state);
        }

        void hideFromOthers(MinecraftServer server, Set<UUID> playersInRaid) {
            for (UUID id : List.copyOf(lastStates.keySet())) {
                if (playersInRaid.contains(id)) continue;
                lastStates.remove(id);
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) Packets.send(player, NO_SHIELD);
            }
        }
    }

    private static final State NO_SHIELD = new State(0, 0, 0, false, -1);

    private record ShieldEvent(boolean isAtHp, int threshold, String action, int moveId) {}
    private record Script(int shieldAtHp, int shieldAtTime, int shieldStrength, List<ShieldEvent> acts) {}

    private static final class ShieldedRaid {
        Script script;
        String scriptSource;
        boolean wasRaised;
        boolean isUp;
        boolean isBreaking;
        boolean isForced;
        boolean hasOwnScript;
        float shieldLeft;
        final Set<Integer> actsDone = new HashSet<>();
        final ArrayDeque<ShieldEvent> actQueue = new ArrayDeque<>();
        long nextActTick;
        final Set<PokemonBattle> shieldedBattles = Collections.newSetFromMap(new WeakHashMap<>());
        final Map<UUID, Integer> orbCharges = new HashMap<>();
        final Set<UUID> terastallizedPlayers = new HashSet<>();
    }

    private record QueuedJob(long runTick, Runnable task) {}

    private static final Map<RaidInstance, ShieldedRaid> RAIDS = new WeakHashMap<>();
    private static final Shown SHOWN_STATES = new Shown();
    private static final List<QueuedJob> DELAYED_TASKS = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static @Nullable Map<Integer, Map<Integer, Script>> scripts;
    private static long currentTick;

    public static void register() {
        Packets.registerToClient(State.TYPE, State.CODEC);
        Packets.registerToClient(Fx.TYPE, Fx.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> SHOWN_STATES.lastStates.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RAIDS.clear();
            SHOWN_STATES.lastStates.clear();
            DELAYED_TASKS.clear();
        });

        SvRaidCheer.addListener((player, kind) -> chargeOrb(player));
        CobblemonEvents.TERASTALLIZATION.subscribe(event -> {
            ServerPlayer player = event.getPokemon().getEffectedPokemon().getOwnerPlayer();
            ShieldedRaid raid = player == null ? null : getOrbRaid(player);
            if (raid == null) return;
            raid.terastallizedPlayers.add(player.getUUID());
            if (ModList.get().isLoaded("mega_showdown")) {
                DELAYED_TASKS.add(new QueuedJob(currentTick + 1, () -> SvRaidOrb.repairOrb(player)));
            }
        });
        if (DevBuild.isDevBuild()) registerCommands();
    }

    private static void tick(MinecraftServer server) {
        currentTick++;
        // Goes backwards because running one can add more
        for (int i = DELAYED_TASKS.size() - 1; i >= 0; i--) {
            if (DELAYED_TASKS.get(i).runTick > currentTick) continue;
            Runnable task = DELAYED_TASKS.remove(i).task;
            try {
                task.run();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("A scheduled raid shield task failed", e);
            }
        }

        Set<UUID> playersInRaid = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            try {
                if (!usesTeraOrb(raid)) continue;
                ShieldedRaid state = getRaid(raid);
                if (hasBossActs(raid)) {
                    if (state.isBreaking) breakShield(raid, state);
                    if (currentTick % CHECK_INTERVAL_TICKS == 0) tickScript(raid, state);
                }
                PokemonEntity boss = SvRaidAccess.getBoss(raid);
                for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                    UUID id = player.getUUID();
                    playersInRaid.add(id);
                    if (currentTick % CHECK_INTERVAL_TICKS == 0) {
                        float shieldLeft = 0;
                        if (state.isUp) shieldLeft = Math.max(state.shieldLeft, 0.001f);
                        int bossId = boss != null ? boss.getId() : -1;
                        SHOWN_STATES.sendIfChanged(player, new State(shieldLeft, state.orbCharges.getOrDefault(id, 0), FULL_ORB_CHARGE,
                                state.terastallizedPlayers.contains(id), bossId));
                    }
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Raid shield update failed", e);
            }
        }
        SHOWN_STATES.hideFromOthers(server, playersInRaid);
    }

    private static boolean hasBossActs(RaidInstance raid) {
        ShieldedRaid state = RAIDS.get(raid);
        return usesTeraOrb(raid) && (SvRaidAccess.getStars(raid) >= MIN_STARS || state != null && (state.isForced || state.hasOwnScript));
    }

    private static boolean usesTeraOrb(RaidInstance raid) {
        return SvRaidAccess.isInOurDen(raid) && !MaxRaids.isMax(raid) && SvRaidAccess.isActive(raid) && !SvRaidTimer.isOutOfTime(raid);
    }

    private static @Nullable ShieldedRaid getOrbRaid(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid != null && usesTeraOrb(raid)) return getRaid(raid);
        return null;
    }

    private static ShieldedRaid getRaid(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, key -> {
            ShieldedRaid state = new ShieldedRaid();
            PokemonEntity boss = SvRaidAccess.getBoss(raid);
            Map<Integer, Script> scriptsByDex = loadScripts().getOrDefault(Math.clamp(SvRaidAccess.getStars(raid), MIN_STARS, 6), Map.of());
            int dex = DEFAULT_DEX;
            if (boss != null) dex = boss.getPokemon().getSpecies().getNationalPokedexNumber();
            if (dex != DEFAULT_DEX && scriptsByDex.containsKey(dex)) state.scriptSource = "the game's";
            else state.scriptSource = "the commonest";
            state.script = scriptsByDex.getOrDefault(dex, scriptsByDex.getOrDefault(DEFAULT_DEX, new Script(50, 30, 25, List.of())));
            RaidBoss bossFile = raid.boss();
            // The boss's file has its own script and RaidScripts runs that
            if (bossFile != null && bossFile.getScript() != null && !bossFile.getScript().isEmpty()) {
                state.script = new Script(-1, -1, state.script.shieldStrength, List.of());
                state.scriptSource = "its file's";
                state.hasOwnScript = true;
            }
            return state;
        });
    }

    private static void tickScript(RaidInstance raid, ShieldedRaid state) {
        float hp = SvRaidAccess.getHealthShare(raid) * 100;
        if (hp <= 0 || SvRaidAccess.getBattles(raid).isEmpty()) return;

        int maxTime = SvRaidAccess.getMaxTime(raid);
        float time = maxTime > 0 ? 100f * SvRaidAccess.getTime(raid) / maxTime : 100;
        for (int i = 0; i < state.script.acts.size(); i++) {
            ShieldEvent act = state.script.acts.get(i);
            if ((act.isAtHp ? hp : time) <= act.threshold && state.actsDone.add(i)) state.actQueue.add(act);
        }

        if (!state.wasRaised && (hp <= state.script.shieldAtHp || time <= state.script.shieldAtTime)) raiseShield(raid, state);
        if (state.isUp) {
            for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
                if (state.shieldedBattles.add(battle)) {
                    ShowdownScripts.runInBattle(battle, "set_shield", SHIELD_CONDITION, true);
                }
            }
        }

        if (!state.actQueue.isEmpty() && currentTick >= state.nextActTick) {
            ShieldEvent act = state.actQueue.poll();
            state.nextActTick = currentTick + TICKS_BETWEEN_ACTS;
            performAct(raid, state, act.action, act.moveId);
        }
    }

    static void setScriptShield(RaidInstance raid, boolean shouldBeUp) {
        if (MaxRaids.isMax(raid) || !SvRaidAccess.isActive(raid) || SvRaidTimer.isOutOfTime(raid)) return;
        ShieldedRaid state = getRaid(raid);
        if (shouldBeUp && !state.isUp) raiseShield(raid, state);
        else if (!shouldBeUp && state.isUp) breakShield(raid, state);
    }

    static void runScriptAct(RaidInstance raid, String action, int moveId) {
        ShieldedRaid state = getRaid(raid);
        if (hasBossActs(raid)) {
            state.actQueue.add(new ShieldEvent(true, 0, action, moveId));
            return;
        }
        DELAYED_TASKS.add(new QueuedJob(currentTick + 1, () -> {
            if (SvRaidAccess.isActive(raid)) performAct(raid, state, action, moveId);
        }));
    }

    private static void raiseShield(RaidInstance raid, ShieldedRaid state) {
        state.wasRaised = state.isUp = true;
        state.isBreaking = false;
        state.shieldLeft = state.script.shieldStrength / 100f;
        state.shieldedBattles.clear();
        state.nextActTick = Math.max(state.nextActTick, currentTick + WAIT_AFTER_RAISE_TICKS);
        Component boss = getBossName(raid);
        playAndAnnounce(raid, FX_RAISE, "shield_up");
        DELAYED_TASKS.add(new QueuedJob(currentTick + 55, () -> {
            if (state.isUp && SvRaidAccess.isActive(raid)) announce(raid, Component.translatable(TRANSLATION_PREFIX + "shield_stop", boss));
        }));
    }

    private static void breakShield(RaidInstance raid, ShieldedRaid state) {
        state.isBreaking = state.isUp = false;
        state.shieldLeft = 0;
        state.nextActTick = Math.max(state.nextActTick, currentTick + WAIT_AFTER_BREAK_TICKS);
        runInAllBattles(raid, "set_shield", SHIELD_CONDITION, false);
        state.shieldedBattles.clear();
        playAndAnnounce(raid, FX_BREAK, "shield_broke");
    }

    public static float absorbDamage(RaidInstance raid, float amount) {
        ShieldedRaid state = RAIDS.get(raid);
        float maxHealth = SvRaidAccess.getMaxHealth(raid);
        if (state == null || !state.isUp || amount <= 0 || maxHealth <= 0 || MaxRaids.isMax(raid)) return amount;
        float damageThrough = Math.min(amount, Math.max(0, SvRaidAccess.getHealth(raid) - 1));
        float fullShield = state.script.shieldStrength / 100f;
        float shieldBefore = state.shieldLeft;
        state.shieldLeft = Math.max(0, shieldBefore - amount / maxHealth);
        if (state.shieldLeft <= 0 || damageThrough < amount) {
            state.shieldLeft = 0;
            state.isBreaking = true;
        } else if (getThirdsLeft(shieldBefore, fullShield) != getThirdsLeft(state.shieldLeft, fullShield)) {
            sendEffect(raid, getThirdsLeft(state.shieldLeft, fullShield) <= 1 ? FX_HIT_LAST : FX_HIT);
        }
        return damageThrough;
    }

    private static int getThirdsLeft(float value, float fullShield) {
        return (int) Math.ceil(value / fullShield * 3);
    }

    private static void performAct(RaidInstance raid, ShieldedRaid state, String action, int moveId) {
        switch (action) {
            case "boss" -> {
                runInAllBattles(raid, "reset_boss");
                playAndAnnounce(raid, FX_BOSS, "boss_reset");
            }
            case "players" -> {
                runInAllBattles(raid, "reset_players");
                playAndAnnounce(raid, FX_PLAYERS, "players_reset");
            }
            case "orb" -> {
                for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                    state.orbCharges.merge(player.getUUID(), 0, (charge, zero) -> Math.max(0, charge - STOLEN_ORB_CHARGE));
                }
                playAndAnnounce(raid, FX_ORB, "orb_stolen");
            }
            case "move" -> {
                MoveTemplate moveTemplate = moveId > 0 ? Moves.getByNumericalId(moveId) : pickStatusMove(raid);
                if (moveTemplate == null) return;
                boolean isStatus = moveTemplate.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS();
                runInAllBattles(raid, isStatus ? "boss_status_move" : "boss_attack", moveTemplate.getName());
            }
            default -> RaidDenPlus.LOGGER.warn("Unknown raid boss action: {}", action);
        }
    }

    private static @Nullable MoveTemplate pickStatusMove(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return null;
        List<MoveTemplate> statusMoves = boss.getPokemon().getMoveSet().getMoves().stream().map(Move::getTemplate)
                .filter(move -> move.getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()).toList();
        if (statusMoves.isEmpty()) return null;
        return statusMoves.get(RANDOM.nextInt(statusMoves.size()));
    }

    private static void runInAllBattles(RaidInstance raid, String script, Object... arguments) {
        for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) ShowdownScripts.runInBattle(battle, script, arguments);
    }

    private static Component getBossName(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return Component.literal("The boss");
        return boss.getPokemon().getSpecies().getTranslatedName();
    }

    static void announce(RaidInstance raid, Component message) {
        for (PokemonBattle battle : DuelBattles.getLiveBattles(raid)) battle.broadcastChatMessage(message);
        RaidKnockouts.sendToKnockedOut(raid, message);
    }

    private static void playAndAnnounce(RaidInstance raid, int kind, String messageKey) {
        sendEffect(raid, kind);
        announce(raid, Component.translatable(TRANSLATION_PREFIX + messageKey, getBossName(raid)));
    }

    private static void sendEffect(RaidInstance raid, int kind) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) Packets.send(player, new Fx(kind, boss == null ? -1 : boss.getId()));
    }

    public static void onMove(MoveInstruction move, PokemonBattle battle) {
        try {
            BattlePokemon user = move.getMessage().battlePokemon(0, battle);
            if (user == null) return;
            if (user.getEffectedPokemon().getOwnerPlayer() != null || user.getActor() instanceof SvRaidHelperActor) {
                RaidMessages.announceAllyMove(battle, user, move);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read a raid move's user", e);
        }
    }

    public static void onActionsPicked(BattleActor actor, List<? extends ShowdownActionResponse> responses) {
        if (actor instanceof PlayerBattleActor playerActor && playerActor.getEntity() != null
                && responses.stream().anyMatch(response -> response instanceof MoveActionResponse)) {
            chargeOrb(playerActor.getEntity());
        }
    }

    private static void chargeOrb(ServerPlayer player) {
        ShieldedRaid state = getOrbRaid(player);
        int charge = state == null ? 0 : state.orbCharges.getOrDefault(player.getUUID(), 0);
        if (state == null || state.terastallizedPlayers.contains(player.getUUID()) || charge >= FULL_ORB_CHARGE) return;
        state.orbCharges.put(player.getUUID(), charge + 1);
        if (charge + 1 == FULL_ORB_CHARGE) {
            DELAYED_TASKS.add(new QueuedJob(currentTick + 40, () -> Packets.send(player, new Fx(FX_ORB_FULL, -1))));
        }
    }

    public static @Nullable Boolean canTerastallize(ServerPlayer player) {
        ShieldedRaid state = getOrbRaid(player);
        if (state == null) return null;
        return !state.terastallizedPlayers.contains(player.getUUID())
                && state.orbCharges.getOrDefault(player.getUUID(), 0) >= FULL_ORB_CHARGE;
    }

    // These are the real actions from the games, sorted by stars and then dex number
    private static Map<Integer, Map<Integer, Script>> loadScripts() {
        if (scripts != null) return scripts;

        scripts = new HashMap<>();
        try (InputStream in = SvRaidShield.class.getResourceAsStream("/data/raid_den_plus/sv_raid/boss_actions.json")) {
            if (in == null) throw new IOException("boss_actions.json isn't in the jar");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String stars : List.of("5", "6")) {
                Map<Integer, Script> scriptsByDex = new HashMap<>();
                scriptsByDex.put(DEFAULT_DEX, readScript(root.getAsJsonObject("default").getAsJsonObject(stars)));
                root.getAsJsonObject(stars).asMap().forEach((dex, bossJson) -> scriptsByDex.put(Integer.parseInt(dex),
                        readScript(bossJson.getAsJsonObject())));
                scripts.put(Integer.parseInt(stars), scriptsByDex);
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read boss_actions.json; every boss uses the default script", e);
        }
        return scripts;
    }

    private static Script readScript(JsonObject json) {
        JsonArray shield = json.getAsJsonArray("shield");
        List<ShieldEvent> acts = new ArrayList<>();
        for (JsonElement actJson : json.getAsJsonArray("acts")) {
            JsonArray actValues = actJson.getAsJsonArray();
            acts.add(new ShieldEvent(actValues.get(0).getAsString().equals("hp"), actValues.get(1).getAsInt(),
                    actValues.get(2).getAsString(), actValues.size() > 3 ? actValues.get(3).getAsInt() : 0));
        }
        return new Script(shield.get(0).getAsInt(), shield.get(1).getAsInt(), shield.get(2).getAsInt(), List.copyOf(acts));
    }

    private static void registerCommands() {
        DevCommands.register(dev -> {
            var shield = Commands.literal("shield");
            for (String what : List.of("on", "break", "state")) {
                shield.then(Commands.literal(what).executes(context -> runDevCommand(context, what, 0)));
            }
            var act = Commands.literal("act")
                    .then(Commands.argument("what", StringArgumentType.word())
                            .suggests((context, builder) ->
                                    SharedSuggestionProvider.suggest(List.of("boss", "players", "orb", "move"), builder))
                            .executes(context -> runDevCommand(context, StringArgumentType.getString(context, "what"), 0))
                            .then(Commands.argument("move", IntegerArgumentType.integer(0))
                                    .executes(context -> runDevCommand(context, StringArgumentType.getString(context, "what"),
                                    IntegerArgumentType.getInteger(context, "move")))));
            var orb = Commands.literal("orb")
                    .then(Commands.argument("charge", IntegerArgumentType.integer(0, FULL_ORB_CHARGE))
                            .executes(context -> runDevCommand(context, "setorb", IntegerArgumentType.getInteger(context, "charge"))));
            var fx = Commands.literal("fx")
                    .then(Commands.argument("kind", StringArgumentType.word())
                            .suggests((context, builder) -> SharedSuggestionProvider.suggest(FX_NAMES, builder))
                            .executes(SvRaidShield::runDevEffect));
            dev.then(Commands.literal("svraid").then(shield).then(act).then(orb).then(fx));
        });
    }

    private static int runDevCommand(CommandContext<CommandSourceStack> context, String action, int number) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null || !SvRaidAccess.isInOurDen(raid)) {
            context.getSource().sendFailure(Component.literal("You're not in a raid in one of our dens"));
            return 0;
        }

        ShieldedRaid state = getRaid(raid);
        state.isForced = true;
        switch (action) {
            case "on" -> raiseShield(raid, state);
            case "break" -> {
                if (state.isUp) breakShield(raid, state);
            }
            case "setorb" -> {
                state.terastallizedPlayers.remove(player.getUUID());
                state.orbCharges.put(player.getUUID(), number);
            }
            case "state" -> {
            }
            case "boss", "players", "orb", "move" -> performAct(raid, state, action, number);
            default -> {
                context.getSource().sendFailure(Component.literal("Boss, players, orb or move"));
                return 0;
            }
        }

        String shield;
        if (state.isUp) {
            shield = "up, " + Math.round(state.shieldLeft * 1000) / 10.0 + "% of max HP left of "
                + state.script.shieldStrength + "%";
        } else if (state.wasRaised) {
            shield = "broken";
        } else {
            shield = "not yet (at " + state.script.shieldAtHp + "% HP or "
                + state.script.shieldAtTime + "% time)";
        }

        String summary = SvRaidAccess.getStars(raid) + " stars, " + state.scriptSource + " script; HP "
                + Math.round(SvRaidAccess.getHealthShare(raid) * 100)
                + "%, shield " + shield + "; actions done " + state.actsDone.size() + " of " + state.script.acts.size() + ", waiting "
                + state.actQueue.size()
                + "; your orb " + state.orbCharges.getOrDefault(player.getUUID(), 0) + "/" + FULL_ORB_CHARGE
                + (state.terastallizedPlayers.contains(player.getUUID()) ? ", spent" : "");
        context.getSource().sendSuccess(() -> Component.literal(summary), false);
        return 1;
    }

    private static int runDevEffect(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        int kind = FX_NAMES.indexOf(StringArgumentType.getString(context, "kind"));
        if (kind < 0) {
            context.getSource().sendFailure(Component.literal("Effects: " + FX_NAMES));
            return 0;
        }

        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        PokemonEntity target = raid == null ? null : SvRaidAccess.getBoss(raid);
        if (target == null || target.isRemoved()) {
            target = player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32)).stream()
                    .min(Comparator.comparingDouble(pokemon -> pokemon.distanceToSqr(player))).orElse(null);
        }

        if (target == null) {
            context.getSource().sendFailure(Component.literal("No Pokémon near"));
            return 0;
        }
        if (kind == FX_RAISE || kind == FX_HIT || kind == FX_HIT_LAST) {
            Packets.send(player, new State(0.25f, 2, FULL_ORB_CHARGE, false, target.getId()));
        }
        if (kind == FX_BREAK || kind == FX_STOP) Packets.send(player, NO_SHIELD);
        Packets.send(player, new Fx(kind, target.getId()));
        return 1;
    }
}
