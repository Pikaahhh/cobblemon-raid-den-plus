package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidBattle;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SvRaidTimer {
    static final float REVIVE_SECONDS = 5f;
    static final float MAX_REVIVE_SECONDS = 30f;
    private static final float WARNING_FRACTION = 0.1f;
    private static final int FALLBACK_TURN_TICKS = 50;
    private static final int REJOIN_WAIT_TICKS = 100;
    private static final int MAX_REJOIN_TICKS = 300;
    private static final int RESTART_DELAY_TICKS = 20;
    private static final int MAX_LEAVE_SECONDS = 90;
    private static final int MAX_TRIES = 8;
    public static final String WARNING_KEY = "raid_den_plus.raid.time_warning";
    public static final String OUT_OF_TIME_KEY = "raid_den_plus.raid.out_of_time";

    public record OutOfTime(Component boss, int bossId, double x, double y, double z) implements CustomPacketPayload {
        public static final Type<OutOfTime> TYPE = new Type<>(RaidDenPlus.id("sv_raid_out_of_time"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OutOfTime> CODEC = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, OutOfTime::boss,
                ByteBufCodecs.VAR_INT, OutOfTime::bossId,
                ByteBufCodecs.DOUBLE, OutOfTime::x,
                ByteBufCodecs.DOUBLE, OutOfTime::y,
                ByteBufCodecs.DOUBLE, OutOfTime::z,
                OutOfTime::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomePacket() implements CustomPacketPayload {
        public static final Type<HomePacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_home"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomePacket> CODEC = StreamCodec.unit(new HomePacket());

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RunPacket() implements CustomPacketPayload {
        public static final Type<RunPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RunPacket> CODEC = StreamCodec.unit(new RunPacket());

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RunAnswer(boolean accepted) implements CustomPacketPayload {
        public static final Type<RunAnswer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RunAnswer> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, RunAnswer::accepted,
                RunAnswer::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private record OutOfTimeRaid(RaidInstance raid, long closesAt, Set<UUID> waitingPlayers) {}
    private record Fainted(UUID pokemon, int level, PokemonBattle battle) {}
    private record Revive(RaidInstance raid, @Nullable UUID pokemon, long dueAt, int tries) {}
    private record Rejoin(RaidInstance raid, long startedAt) {}

    private static final class MaxWait {
        final RaidInstance raid;
        final int returnTurn;
        long stalledAt = -1;

        MaxWait(RaidInstance raid, int returnTurn) {
            this.raid = raid;
            this.returnTurn = returnTurn;
        }
    }

    private static final Set<RaidInstance> WARNED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<RaidInstance, OutOfTimeRaid> OUT_OF_TIME = new IdentityHashMap<>();
    private static final Map<UUID, Fainted> FAINTED = new HashMap<>();
    private static final Map<UUID, Integer> FAINT_COUNTS = new HashMap<>();
    private static final Map<UUID, Revive> REVIVING = new HashMap<>();
    private static final Map<UUID, MaxWait> WAITING_TURNS = new HashMap<>();
    private static final Map<UUID, Rejoin> REJOINING = new HashMap<>();
    private static final Map<UUID, RaidInstance> STRANDED = new HashMap<>();
    private static final Set<UUID> HELD_PLAYERS = new LinkedHashSet<>();

    private static @Nullable RaidInstance releasing;
    private static boolean stoppingQuietly;
    private static long now;
    private static @Nullable MinecraftServer server;

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> clear());
        RaidKnockouts.register();
        Packets.registerToClient(OutOfTime.TYPE, OutOfTime.CODEC);
        Packets.registerToClient(RunAnswer.TYPE, RunAnswer.CODEC);
        Packets.registerToServer(HomePacket.TYPE, HomePacket.CODEC, (payload, player) -> leaveOutOfTime(player));
        Packets.registerToServer(RunPacket.TYPE, RunPacket.CODEC, (payload, player) -> giveUp(player));
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> {
            dev.then(Commands.literal("raidrun").executes(context -> {
                Packets.send(context.getSource().getPlayerOrException(), new RunAnswer(true));
                return 1;
            }));
            dev.then(Commands.literal("raidstrand")
                    .executes(context -> strandPlayer(context.getSource().getPlayerOrException(), false))
                    .then(Commands.literal("lost")
                            .executes(context -> strandPlayer(context.getSource().getPlayerOrException(), true))));
            dev.then(Commands.literal("raidtimer")
                    .executes(context -> timerCommand(context.getSource(), -1))
                    .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                            .executes(context -> timerCommand(context.getSource(), IntegerArgumentType.getInteger(context, "seconds")))));
        });
    }

    private static void clear() {
        for (Map<?, ?> map : List.of(OUT_OF_TIME, FAINTED, FAINT_COUNTS, REVIVING, WAITING_TURNS, REJOINING, STRANDED)) map.clear();
        WARNED.clear();
        HELD_PLAYERS.clear();
        RaidKnockouts.clear();
        releasing = null;
        stoppingQuietly = false;
        server = null;
    }

    private static @Nullable ServerPlayer getPlayer(UUID id) {
        if (server == null) return null;
        return server.getPlayerList().getPlayer(id);
    }

    private static int strandPlayer(ServerPlayer player, boolean hasFailed) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        if (raid == null || battle == null) return 0;
        detachBattle(player, raid, battle);
        if (hasFailed) raid.session().failedPlayers().add(player.getUUID());
        return 1;
    }

    private static void detachBattle(ServerPlayer player, RaidInstance raid, PokemonBattle battle) {
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        try {
            battle.getDispatches().clear();
            if (!battle.getEnded()) battle.stop();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop {}'s raid battle cleanly", player.getName().getString(), e);
        }
    }

    private static int timerCommand(CommandSourceStack source, int seconds) throws CommandSyntaxException {
        RaidInstance raid = SvRaidAccess.getRaidOf(source.getPlayerOrException());
        if (raid == null || !SvRaidAccess.isActive(raid)) {
            source.sendFailure(Component.literal("You aren't in a raid"));
            return 0;
        }
        if (seconds >= 0) {
            if (SvRaidAccess.getMaxTime(raid) <= 0) SvRaidAccess.initTimer(raid, Math.max(1, seconds));
            SvRaidAccess.setTime(raid, seconds * 20);
        }
        String message = Math.max(0, SvRaidAccess.getTime(raid)) / 20 + " of " + SvRaidAccess.getMaxTime(raid) / 20 + " s left"
                + (SvRaidAccess.isInOurDen(raid) ? "" : " (not one of our dens)");
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    public static void startTimer(RaidInstance raid) {
        if (!SvRaidAccess.isInOurDen(raid) || SvRaidAccess.getMaxTime(raid) > 0) return;
        SvRaidAccess.initTimer(raid, SvRaidWin.getRaidStars(raid) >= 6 ? 450 : 300);
        WARNED.remove(raid);
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) FAINT_COUNTS.remove(player.getUUID());
    }

    public static void saveFainted(RaidInstance raid, ServerPlayer player, @Nullable PokemonBattle battle, boolean ignoreLives) {
        FAINTED.remove(player.getUUID());
        if (ignoreLives || battle == null || !SvRaidAccess.isInOurDen(raid) && !MegaRaids.canRevive(raid)) return;
        BattleActor actor = battle.getActor(player);
        if (actor == null) return;
        for (BattlePokemon battlePokemon : actor.getPokemonList()) {
            if (battlePokemon.getHealth() > 0) continue;
            Pokemon fainted = battlePokemon.getOriginalPokemon();
            FAINTED.put(player.getUUID(), new Fainted(fainted.getUuid(), fainted.getLevel(), battle));
            return;
        }
    }

    public static boolean handleKnockout(RaidInstance raid, UUID playerId) {
        Fainted fainted = FAINTED.remove(playerId);
        boolean isMega = MegaRaids.canRevive(raid);
        if (fainted == null || !SvRaidAccess.isInOurDen(raid) && !isMega || OUT_OF_TIME.containsKey(raid)
                || SvRaidAccess.isFinished(raid)) {
            return false;
        }
        if (!isMega && SvRaidAccess.getMaxTime(raid) <= 0 || SvRaidAccess.getHealthShare(raid) <= 0) return false;

        boolean isMax = MaxRaids.isMax(raid);
        boolean waitsTurns = isMax || isMega;
        if (isMax) MaxStorm.addFaint(raid);
        if (!waitsTurns) SvRaidAccess.setTime(raid, SvRaidAccess.getTime(raid) - fainted.level() * 20);
        int faints = FAINT_COUNTS.merge(playerId, 1, Integer::sum);
        ServerPlayer player = getPlayer(playerId);
        RaidKnockouts.onKnockedOut(player, raid, fainted.battle(), true);
        HELD_PLAYERS.add(playerId);
        // Max raids make you sit out turns instead of time so the timer never runs out for these
        if (waitsTurns) {
            WAITING_TURNS.put(playerId, new MaxWait(raid, MaxStorm.getReviveTurn(raid)));
            REVIVING.put(playerId, new Revive(raid, fainted.pokemon(), Long.MAX_VALUE, 0));
            return true;
        }

        float reviveSeconds = Math.min(MAX_REVIVE_SECONDS, REVIVE_SECONDS * faints);
        REVIVING.put(playerId, new Revive(raid, fainted.pokemon(), now + Math.round(reviveSeconds * 20), 0));
        if (player != null) {
            SvRaidFx.playScene(player, SvRaidFx.REVIVE, null, player.position(), "normal", Component.empty(), Math.round(reviveSeconds));
        }
        return true;
    }

    private static void warnLowTime() {
        for (RaidInstance raid : SvRaidAccess.getRaids()) {
            if (WARNED.contains(raid) || MaxRaids.isMax(raid) || !SvRaidAccess.isInOurDen(raid) || OUT_OF_TIME.containsKey(raid)
                    || !SvRaidAccess.isActive(raid)) {
                continue;
            }
            int maxTime = SvRaidAccess.getMaxTime(raid);
            int timeLeft = SvRaidAccess.getTime(raid);
            if (maxTime <= 0 || timeLeft <= 0 || timeLeft > maxTime * WARNING_FRACTION) continue;
            WARNED.add(raid);
            for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) battle.broadcastChatMessage(Component.translatable(WARNING_KEY));
            RaidKnockouts.sendToKnockedOut(raid, Component.translatable(WARNING_KEY));
        }
    }

    public static boolean holdStop(RaidInstance raid, boolean success) {
        if (raid == releasing || !SvRaidAccess.isInOurDen(raid)) return false;
        if (SvRaidAccess.isFinished(raid)) return true;
        return !success && (OUT_OF_TIME.containsKey(raid) || SvRaidAccess.getHealthShare(raid) <= 0
                || SvRaidAccess.getMaxTime(raid) > 0 && SvRaidAccess.getTime(raid) <= 0 && startOutOfTime(raid));
    }

    public static boolean isStoppingQuietly() { return stoppingQuietly; }
    public static boolean isOutOfTime(RaidInstance raid) { return OUT_OF_TIME.containsKey(raid); }
    public static boolean isReviving(ServerPlayer player) { return REVIVING.containsKey(player.getUUID()); }

    static @Nullable RaidInstance getRaid(ServerPlayer player) {
        RaidInstance duel = MegaRaids.getDuelRaid(player);
        if (duel != null) return duel;
        return SvRaidAccess.getRaidOf(player);
    }

    static @Nullable ServerPlayer findDownedPlayer(RaidInstance raid, UUID hostId) {
        if (OUT_OF_TIME.containsKey(raid)) return null;
        ServerPlayer downedPlayer = null;
        for (Map.Entry<UUID, Revive> entry : REVIVING.entrySet()) {
            ServerPlayer player = entry.getValue().raid() == raid ? getPlayer(entry.getKey()) : null;
            if (player == null || player.isRemoved()) continue;
            if (player.getUUID().equals(hostId)) return player;
            if (downedPlayer == null) downedPlayer = player;
        }
        return downedPlayer;
    }

    static boolean canContinue(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        return raid != null && SvRaidAccess.isInOurDen(raid) && SvRaidAccess.isActive(raid) && !OUT_OF_TIME.containsKey(raid)
                && SvRaidAccess.getHealthShare(raid) > 0;
    }

    private static boolean startOutOfTime(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return false;

        OutOfTimeRaid outOfTime = new OutOfTimeRaid(raid, now + MAX_LEAVE_SECONDS * 20L, new LinkedHashSet<>());
        OUT_OF_TIME.put(raid, outOfTime);
        Set<ServerPlayer> everyone = new LinkedHashSet<>(SvRaidAccess.getPlayers(raid));
        everyone.addAll(boss.level().getEntitiesOfClass(ServerPlayer.class, boss.getBoundingBox().inflate(64)));
        for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) if (!battle.getEnded()) battle.stop();
        Component name = boss.getPokemon().getSpecies().getTranslatedName();
        for (ServerPlayer player : everyone) {
            if (player.hasDisconnected() || player.level() != boss.level()) continue;
            Revive revive = REVIVING.remove(player.getUUID());
            WAITING_TURNS.remove(player.getUUID());
            if (revive != null) healFainted(player, revive.pokemon());
            outOfTime.waitingPlayers.add(player.getUUID());
            RaidKnockouts.release(player, "out of time");
            Packets.send(player, new OutOfTime(name, boss.getId(), boss.getX(), boss.getY(), boss.getZ()));
        }
        if (outOfTime.waitingPlayers.isEmpty()) closeRaid(outOfTime);
        return true;
    }

    private static void leaveOutOfTime(ServerPlayer player) {
        for (OutOfTimeRaid outOfTime : List.copyOf(OUT_OF_TIME.values())) {
            if (!outOfTime.waitingPlayers.remove(player.getUUID())) continue;
            if (outOfTime.waitingPlayers.isEmpty()) closeRaid(outOfTime);
            sendHome(player);
            return;
        }
    }

    private static void giveUp(ServerPlayer player) {
        if (MegaRaids.runFromDuel(player)) return;

        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null || !SvRaidAccess.isActive(raid) || !SvRaidAccess.isInOurDen(raid) || OUT_OF_TIME.containsKey(raid)
                || SvRaidAccess.getHealthShare(raid) <= 0 || !isAlone(player, raid)) {
            Packets.send(player, new RunAnswer(false));
            return;
        }

        OutOfTimeRaid outOfTime = new OutOfTimeRaid(raid, now, new LinkedHashSet<>());
        OUT_OF_TIME.put(raid, outOfTime);
        List<UUID> faintedPokemon = new ArrayList<>();
        Revive revive = REVIVING.remove(player.getUUID());
        WAITING_TURNS.remove(player.getUUID());
        if (revive != null) faintedPokemon.add(revive.pokemon());
        for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
            BattleActor actor = battle.getActor(player);
            if (actor != null) {
                for (BattlePokemon battlePokemon : actor.getPokemonList()) {
                    if (battlePokemon.getHealth() <= 0) faintedPokemon.add(battlePokemon.getOriginalPokemon().getUuid());
                }
            }
            if (!battle.getEnded()) battle.stop();
        }

        FAINTED.remove(player.getUUID());
        RaidKnockouts.release(player, "they gave up");
        recallAll(player);
        SvRaidHelpers.recallQuietly(player.getUUID());
        for (UUID id : faintedPokemon) healFainted(player, id);
        closeRaid(outOfTime);
        sendHome(player);
    }

    private static boolean isAlone(ServerPlayer player, RaidInstance raid) {
        return SvRaidAccess.getPlayers(raid).stream().allMatch(other -> other.getUUID().equals(player.getUUID()));
    }

    private static void recallAll(ServerPlayer player) {
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity entity = pokemon == null ? null : pokemon.getEntity();
            if (entity != null && !entity.isRemoved()) pokemon.recall();
        }
    }

    static void onStartFailed(ServerPlayer player) {
        if (MegaRaids.failDuel(player)) return;
        player.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid != null && isAlone(player, raid)) {
            Packets.send(player, new RunAnswer(true));
        } else {
            MinecraftServer server = player.level().getServer();
            server.tell(new TickTask(server.getTickCount(), () -> sendHome(player)));
        }
    }

    static boolean isBusy(ServerPlayer player, RaidInstance raid) {
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null || isReviving(player) || isOutOfTime(raid);
    }

    static void handleStranded(ServerPlayer player, RaidInstance raid, boolean raidGoesOn) {
        String playerName = player.getName().getString();
        if (raidGoesOn && STRANDED.put(player.getUUID(), raid) != raid) {
            RaidDenPlus.LOGGER.warn("{} was left in a raid with no battle, starting one", playerName);
            REVIVING.put(player.getUUID(), new Revive(raid, null, now, 0));
            HELD_PLAYERS.add(player.getUUID());
            return;
        }

        STRANDED.remove(player.getUUID());
        RaidDenPlus.LOGGER.warn("{} was left in a raid {}, sending them home", playerName,
                raidGoesOn ? "with no battle" : "that is over for them");
        if (isAlone(player, raid) && SvRaidAccess.isActive(raid)) giveUp(player);
        if (SvRaidReturn.isInRaid(player.level())) {
            BattleHold.unlock(player);
            HELD_PLAYERS.remove(player.getUUID());
            SvRaidAccess.removeFromRaid(player);
        }
    }

    private static void sendHome(ServerPlayer player) {
        RaidKnockouts.release(player, "sent home");
        if (!isInRaidWorld(player)) return;
        BattleHold.unlock(player);
        HELD_PLAYERS.remove(player.getUUID());
        SvRaidAccess.returnHome(player);
    }

    private static void closeRaid(OutOfTimeRaid outOfTime) {
        OUT_OF_TIME.remove(outOfTime.raid);
        if (!SvRaidAccess.isActive(outOfTime.raid)) return;
        releasing = outOfTime.raid;
        stoppingQuietly = true;
        try {
            SvRaidAccess.stopRaid(outOfTime.raid, false);
        } finally {
            stoppingQuietly = false;
            releasing = null;
        }
    }

    static void tick(MinecraftServer server, long tick) {
        now = tick;
        SvRaidTimer.server = server;
        if (tick % 10 == 0) warnLowTime();
        for (OutOfTimeRaid outOfTime : List.copyOf(OUT_OF_TIME.values())) {
            outOfTime.waitingPlayers.removeIf(id -> getPlayer(id) == null);
            if (!outOfTime.waitingPlayers.isEmpty() && now < outOfTime.closesAt) continue;
            List<ServerPlayer> latePlayers = outOfTime.waitingPlayers.stream().map(SvRaidTimer::getPlayer).toList();
            outOfTime.waitingPlayers.clear();
            closeRaid(outOfTime);
            latePlayers.forEach(SvRaidTimer::sendHome);
        }

        WAITING_TURNS.keySet().retainAll(REVIVING.keySet());
        REJOINING.values().removeIf(rejoin -> now > rejoin.startedAt + MAX_REJOIN_TICKS + 20);
        new HashMap<>(REVIVING).forEach(SvRaidTimer::revive);
        HELD_PLAYERS.removeIf(id -> {
            ServerPlayer player = getPlayer(id);
            if (player == null) return true;
            boolean inDen = (SvRaidDens.isInOurDen(player.level(), player.position()) || MegaRaids.isInDuel(player))
                    && isInRaidWorld(player);
            if (inDen && (REVIVING.containsKey(id) || BattleRegistry.getBattleByParticipatingPlayer(player) != null)) {
                BattleHold.lock(player);
                return false;
            }
            BattleHold.unlock(player);
            return true;
        });
    }

    private static boolean isInRaidWorld(ServerPlayer player) {
        return RaidUtils.isRaidDimension(player.level());
    }

    private static void revive(UUID id, Revive revive) {
        ServerPlayer player = getPlayer(id);
        RaidInstance raid = revive.raid();
        MaxWait turnWait = WAITING_TURNS.get(id);
        boolean canReturn = player != null && SvRaidAccess.isActive(raid) && !OUT_OF_TIME.containsKey(raid) && getRaid(player) == raid;
        if (canReturn && ((turnWait != null ? !updateTurnWait(player, turnWait) : now < revive.dueAt())
                || SvRaidAccess.getHealthShare(raid) <= 0)) {
            return;
        }
        REVIVING.remove(id);
        WAITING_TURNS.remove(id);
        if (player == null) return;
        Pokemon lead = healFainted(player, revive.pokemon());
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (!canReturn || boss == null || player.level() != boss.level() || BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            return;
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (lead == null && pokemon != null && !pokemon.isFainted() && !LevelCap.isAboveCap(pokemon)) lead = pokemon;
        }
        if (lead == null) {
            onStartFailed(player);
            return;
        }
        BattleHold.lock(player);
        HELD_PLAYERS.add(id);
        if (revive.tries() == 0) {
            SvRaidFx.playScene(player, SvRaidFx.RESEND, null, boss.position(), "normal", lead.getSpecies().getTranslatedName(), 0);
        }
        if (SvRaidIntro.resumeBattle(player, boss, lead)) {
            if (RaidTurns.takesTurns(raid)) REJOINING.put(id, new Rejoin(raid, now));
        } else if (revive.tries() < MAX_TRIES) REVIVING.put(id, new Revive(raid, lead.getUuid(), now + 20, revive.tries() + 1));
        else onStartFailed(player);
    }

    private static boolean updateTurnWait(ServerPlayer player, MaxWait turnWait) {
        if (hasOtherBattle(turnWait.raid, player)) {
            turnWait.stalledAt = -1;
        } else if (turnWait.stalledAt < 0) {
            turnWait.stalledAt = now;
        } else if (now - turnWait.stalledAt >= FALLBACK_TURN_TICKS) {
            // Nobody's up to take a turn so they go by on their own
            turnWait.stalledAt = now;
            MaxStorm.addStandInTurn(turnWait.raid, "nobody is up");
        }
        return MaxStorm.getTurnsWaited(turnWait.raid) >= turnWait.returnTurn;
    }

    static boolean missesTurn(ServerPlayer player) {
        MaxWait turnWait = WAITING_TURNS.get(player.getUUID());
        return turnWait != null && MaxStorm.getTurnsWaited(turnWait.raid) < turnWait.returnTurn;
    }

    private static boolean hasOtherBattle(RaidInstance raid, ServerPlayer player) {
        return SvRaidHelpers.isAnyoneJoining(raid) || SvRaidAccess.getBattles(raid).stream().anyMatch(battle -> !battle.getEnded()
                && battle.getActor(player) == null && (!SvRaidHelpers.isHelperBattle(battle) || RaidTurns.isShared(battle)));
    }

    static boolean updateRejoining(RaidInstance raid, Set<UUID> seated) {
        REJOINING.entrySet().removeIf(entry -> {
            Rejoin rejoin = entry.getValue();
            boolean tooLate = now > rejoin.startedAt + REJOIN_WAIT_TICKS
                    && (now > rejoin.startedAt + MAX_REJOIN_TICKS || !isBattleStarting(entry.getKey()));
            return rejoin.raid == raid && (seated.contains(entry.getKey()) || tooLate);
        });
        return REJOINING.values().stream().anyMatch(rejoin -> rejoin.raid == raid);
    }

    private static boolean isBattleStarting(UUID id) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayerId(id);
        return battle != null && !battle.getEnded() && (!battle.getDispatches().isEmpty() || !battle.getDispatchResult().canProceed());
    }

    static void restartBattle(ServerPlayer player, RaidInstance raid, PokemonBattle battle, String reason) {
        UUID id = player.getUUID();
        if (REVIVING.containsKey(id)) return;

        BattleActor actor = battle.getActor(player);
        UUID lead = null;
        if (actor != null) {
            for (ActiveBattlePokemon activePokemon : actor.getActivePokemon()) {
                if (activePokemon.getBattlePokemon() != null) lead = activePokemon.getBattlePokemon().getOriginalPokemon().getUuid();
            }
            if (lead == null && !actor.getPokemonList().isEmpty()) lead = actor.getPokemonList().getFirst().getOriginalPokemon().getUuid();
        }

        RaidDenPlus.LOGGER.warn("Restarting {}'s raid battle: {}", player.getName().getString(), reason);
        RaidKnockouts.onKnockedOut(player, raid, battle, false);
        detachBattle(player, raid, battle);
        recallAll(player);
        FAINTED.remove(id);
        REVIVING.put(id, new Revive(raid, lead, now + RESTART_DELAY_TICKS, 0));
        HELD_PLAYERS.add(id);
        BattleHold.lock(player);
        if (MaxRaids.isMax(raid)) REJOINING.put(id, new Rejoin(raid, now + RESTART_DELAY_TICKS));
    }

    private static @Nullable Pokemon healFainted(ServerPlayer player, @Nullable UUID id) {
        Pokemon pokemon = null;
        if (id != null) pokemon = Cobblemon.INSTANCE.getStorage().getParty(player).get(id);
        if (pokemon != null && pokemon.isFainted()) pokemon.heal();
        return pokemon;
    }
}
