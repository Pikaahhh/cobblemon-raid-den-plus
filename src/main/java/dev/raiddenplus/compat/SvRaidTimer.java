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
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Tera raid timer. Raid Dens' own raid timer is the source of truth (a boss's "timer" script still takes priority).
 * Every raid in our dens is given seconds(stars) when its first battle starts, and SvRaidHud sends it to the raiders.
 * <ul>
 * <li>Knockouts: no life is lost. The fainted Pokémon's level comes off the timer in seconds, and REVIVE seconds later
 *     (longer with each faint) it is healed and sent out again. Only a real faint counts. A battle stopped any other way is
 *     left to Raid Dens.</li>
 * <li>Out of time: Raid Dens' failure is held back (RaidInstanceMixin) while each client shows the message and flashes
 *     white, then sends Home to be taken back. It runs, without its own message (RaidQuietMixin), when the last player
 *     leaves or after LEAVE_WAIT seconds. A boss beaten at the same moment never counts as out of time.</li>
 * <li>Max raids count turns instead. A fainted Pokémon comes back after MAX_REVIVE_TURNS of the raid's turns
 *     (MaxStorm.passed). With every raider down, the helpers' rounds count, and with no helper up either, each
 *     FALLBACK_TURN_TICKS counts as one. RaidTurns holds its round for a returning raider for up to REJOIN_HOLD.</li>
 * </ul>
 * Run gives up the raid. The client turns white first, then the battles stop, the Pokémon are recalled, Raid Dens'
 * failure runs without rewards and the player goes back where they stood. It is refused when another player is in the raid
 * or the raid is already over. Dev builds add commands to trigger Run and to show or set the time left.
 */
public final class SvRaidTimer {
    /** The time limit in seconds, as in Scarlet and Violet: 300 s for 1 to 5 stars and 450 s for 6 stars and up. */
    static int seconds(int stars) {
        return stars >= 6 ? 450 : 300;
    }

    /**
     * Seconds before a fainted Pokémon is revived, plus REVIVE for each earlier faint up to REVIVE_MAX. The warning shows at WARN of
     * the time left. Helpers' faints cost no time, as in the games.
     */
    static final float REVIVE = 5f, REVIVE_MAX = 30f, WARN = 0.1f;
    /**
     * Max raids: the raid turns a fainted Pokémon stays out for, the ticks that count as one turn when no other battle can pass
     * them, and the longest a shared round waits for a revived raider's new battle to join.
     */
    static final int MAX_REVIVE_TURNS = 2, FALLBACK_TURN_TICKS = 50, REJOIN_HOLD = 100;
    /** Ticks between stopping a battle that can't go on and starting the new one. */
    private static final int START_OVER = 20;
    public static final String WARN_LINE = "raid_den_plus.raid.time_warning";
    private static final Set<Object> WARNED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<UUID, Integer> FAINTS = new HashMap<>();
    /** Seconds the den waits for its players to read the out of time message before sending everyone left back anyway. */
    static final int LEAVE_WAIT = 90;
    public static final String LINE = "raid_den_plus.raid.out_of_time";

    /**
     * Server to client: out of time. Show the message with this boss's name, flash white, then reply with Home. bossId and x, y, z
     * are the boss entity and its feet, for the defeat scenes (SvRaidFxClient).
     */
    public record OutOfTime(Component boss, int bossId, double x, double y, double z) implements CustomPacketPayload {
        public static final Type<OutOfTime> TYPE = new Type<>(RaidDenPlus.id("sv_raid_out_of_time"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OutOfTime> CODEC = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, OutOfTime::boss, ByteBufCodecs.VAR_INT, OutOfTime::bossId,
                ByteBufCodecs.DOUBLE, OutOfTime::x, ByteBufCodecs.DOUBLE, OutOfTime::y,
                ByteBufCodecs.DOUBLE, OutOfTime::z, OutOfTime::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the screen is white, send the player back. */
    public record Home() implements CustomPacketPayload {
        public static final Type<Home> TYPE = new Type<>(RaidDenPlus.id("sv_raid_home"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Home> CODEC = StreamCodec.unit(new Home());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the screen is white, give up the raid (the raid menu's Run). */
    public record Run() implements CustomPacketPayload {
        public static final Type<Run> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Run> CODEC = StreamCodec.unit(new Run());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: false means the Run was refused (the white fades and the raid goes on); true starts one (dev command). */
    public record RunAnswer(boolean go) implements CustomPacketPayload {
        public static final Type<RunAnswer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_run_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RunAnswer> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, RunAnswer::go, RunAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Out {
        final RaidInstance raid;
        final Set<UUID> waiting = new LinkedHashSet<>();
        final long until;

        Out(RaidInstance raid, long until) {
            this.raid = raid;
            this.until = until;
        }
    }

    /** tries counts how often the new battle was requested and refused. */
    private record Revive(RaidInstance raid, @Nullable UUID pokemon, long due, int tries) {
    }

    private static final int MOST_TRIES = 8;

    /**
     * A Max raid revival. at is the raid's passed turns at the faint, stall the tick it was left with no battle to pass
     * them (-1 when it has one) and shown the turns left last logged.
     */
    private static final class MaxWait {
        final RaidInstance raid;
        final int at;
        int shown = -1;
        long stall = -1;

        MaxWait(RaidInstance raid, int at) {
            this.raid = raid;
            this.at = at;
        }
    }

    private static final Map<UUID, MaxWait> MAX_WAIT = new HashMap<>();

    /** A revived Max raider's new battle that has started but isn't in the shared round yet (RaidTurns holds the round for it). */
    private static final class Rejoin {
        final RaidInstance raid;
        final long until;
        boolean told;

        Rejoin(RaidInstance raid, long until) {
            this.raid = raid;
            this.until = until;
        }
    }

    private static final Map<UUID, Rejoin> REJOINING = new HashMap<>();

    private static final Map<RaidInstance, Out> OUT = new IdentityHashMap<>();
    private static final Map<UUID, Revive> REVIVING = new HashMap<>();
    /** Players held in place while reviving, released once they are neither battling nor waiting, or have left the den. */
    private static final Set<UUID> HELD = new LinkedHashSet<>();
    /**
     * The Pokémon knocked out in each player's ending battle, noted at the start of RaidSession.removePlayer for the
     * loseLife it calls.
     */
    private record Fainted(UUID pokemon, int level) {
    }

    private static final Map<UUID, Fainted> FAINTED = new HashMap<>();
    private static @Nullable Object releasing;
    private static boolean quiet;
    private static long now;
    private static @Nullable MinecraftServer server;

    private SvRaidTimer() {
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> clear());
        PayloadTypeRegistry.playS2C().register(OutOfTime.TYPE, OutOfTime.CODEC);
        PayloadTypeRegistry.playC2S().register(Home.TYPE, Home.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Home.TYPE, (payload, context) -> home(context.player()));
        PayloadTypeRegistry.playC2S().register(Run.TYPE, Run.CODEC);
        PayloadTypeRegistry.playS2C().register(RunAnswer.TYPE, RunAnswer.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Run.TYPE, (payload, context) -> giveUp(context.player()));
        DevCommands.register(dev -> dev
                .then(Commands.literal("raidrun").executes(c -> {
                    ServerPlayNetworking.send(c.getSource().getPlayerOrException(), new RunAnswer(true));
                    return 1;
                }))
                .then(Commands.literal("raidtimer")
                        .executes(c -> command(c.getSource(), -1))
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                                .executes(c -> command(c.getSource(), IntegerArgumentType.getInteger(c, "seconds"))))));
    }

    /** Forgets every raid and player when the server stops, so nothing carries into the next world. */
    private static void clear() {
        WARNED.clear();
        FAINTS.clear();
        MAX_WAIT.clear();
        REJOINING.clear();
        OUT.clear();
        REVIVING.clear();
        HELD.clear();
        FAINTED.clear();
        releasing = null;
        quiet = false;
        server = null;
    }

    private static int command(CommandSourceStack source, int seconds) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !SvRaidAccess.active(raid)) {
            source.sendFailure(Component.literal("You aren't in a raid"));
            return 0;
        }
        if (seconds >= 0) {
            if (SvRaidAccess.maxTime(raid) <= 0) SvRaidAccess.initTimer(raid, Math.max(1, seconds));
            SvRaidAccess.setTime(raid, seconds * 20);
            RaidDenPlus.LOGGER.debug("{} set the time left to {} s", player.getName().getString(), seconds);
        }
        int left = SvRaidAccess.time(raid), max = SvRaidAccess.maxTime(raid);
        source.sendSuccess(() -> Component.literal(Math.max(0, left) / 20 + " of " + max / 20 + " s left"
                + (SvRaidAccess.ours(raid) ? "" : " (not one of our dens)")), false);
        return 1;
    }

    /** Called from RaidInstanceMixin when a battle joins the raid; the first one in our dens starts the timer. */
    public static void battleAdded(RaidInstance raid) {
        if (!SvRaidAccess.ours(raid) || SvRaidAccess.maxTime(raid) > 0) return;
        int stars = SvRaidWin.raidStars(raid), seconds = seconds(stars);
        SvRaidAccess.initTimer(raid, seconds);
        WARNED.remove(raid);
        for (ServerPlayer player : SvRaidAccess.players(raid)) FAINTS.remove(player.getUUID());
        RaidDenPlus.LOGGER.debug("Raid timer started: {} s ({} stars)", seconds, stars);
    }

    /** Called from RaidSessionMixin at the start of removePlayer. Notes the Pokémon if it really fainted. */
    public static void leaving(RaidInstance raid, ServerPlayer player, @Nullable PokemonBattle battle, boolean ignoreLives) {
        FAINTED.remove(player.getUUID());
        if (ignoreLives || battle == null || !SvRaidAccess.ours(raid)) return;
        BattleActor actor = battle.getActor(player);
        if (actor == null) return;
        for (BattlePokemon each : actor.getPokemonList()) {
            if (each.getHealth() <= 0) {
                FAINTED.put(player.getUUID(), new Fainted(each.getOriginalPokemon().getUuid(), each.getOriginalPokemon().getLevel()));
                return;
            }
        }
    }

    /**
     * Called from RaidSessionMixin at the start of RaidSession.loseLife. Returns true (no life lost) for a faint in our dens while
     * the timer runs, takes the Pokémon's level off the timer in seconds and schedules its revival.
     */
    public static boolean knockedOut(RaidInstance raid, UUID player) {
        Fainted fainted = FAINTED.remove(player);
        if (fainted == null || !SvRaidAccess.ours(raid) || OUT.containsKey(raid) || SvRaidAccess.finished(raid)) return false;
        int max = SvRaidAccess.maxTime(raid);
        if (max <= 0 || SvRaidAccess.hp(raid) <= 0) return false;
        boolean storm = MaxRaids.isMax(raid);   // a Max raid's faints grow its storm instead (MaxStorm)
        if (storm) MaxStorm.fainted(raid);
        int off = storm ? 0 : fainted.level() * 20;
        int left = SvRaidAccess.time(raid) - off;
        if (!storm) SvRaidAccess.setTime(raid, left);
        int before = FAINTS.merge(player, 1, Integer::sum) - 1;
        if (storm) {
            // Max raids count turns instead of seconds; see maxDue
            int at = MaxStorm.passed(raid);
            MAX_WAIT.put(player, new MaxWait(raid, at));
            REVIVING.put(player, new Revive(raid, fainted.pokemon(), Long.MAX_VALUE, 0));
            HELD.add(player);
            RaidDenPlus.LOGGER.debug("A Pokémon of {} fainted (Lv. {}, faint {}) in turn {} of the raid: back after {} turns, at the start of turn {}",
                    name(player), fainted.level(), before + 1, at + 1, MAX_REVIVE_TURNS, at + 1 + MAX_REVIVE_TURNS);
            return true;
        }
        float back = Math.min(REVIVE_MAX, REVIVE * (1 + before));
        REVIVING.put(player, new Revive(raid, fainted.pokemon(), now + Math.round(back * 20), 0));
        HELD.add(player);
        // the game's revival countdown (SvRaidFx.REVIVE, drawn by the player's client)
        ServerPlayer who = server == null ? null : server.getPlayerList().getPlayer(player);
        if (who != null) SvRaidFx.play(who, SvRaidFx.REVIVE, null, who.position(), "normal", Component.empty(), Math.round(back));
        RaidDenPlus.LOGGER.debug("A Pokémon of {} fainted (Lv. {}, faint {}): {} s off, {} s left; back in {} s", name(player), fainted.level(),
                before + 1, off / 20, Math.max(0, left) / 20, back);
        return true;
    }

    /** Shows the game's warning in each battle's log once per raid, when the time left drops to WARN. */
    private static void warn() {
        for (RaidInstance raid : SvRaidAccess.raids()) {
            if (WARNED.contains(raid) || MaxRaids.isMax(raid) || !SvRaidAccess.ours(raid) || OUT.containsKey(raid) || !SvRaidAccess.active(raid)) continue;
            int max = SvRaidAccess.maxTime(raid), left = SvRaidAccess.time(raid);
            if (max <= 0 || left <= 0 || left > max * WARN) continue;
            WARNED.add(raid);
            for (PokemonBattle battle : SvRaidAccess.battles(raid)) battle.broadcastChatMessage(Component.translatable(WARN_LINE));
            RaidDenPlus.LOGGER.debug("{} s left of {}: the warning line", left / 20, max / 20);
        }
    }

    /**
     * Called from RaidInstanceMixin at the start of stopInstance: whether to hold this stop back (our out of time, or a failure while
     * a win is queued). A fight that is already over is never ended again: Raid Dens closes its session a tick later, and a second
     * queued win, or a raider leaving the den in that tick (RaidUtils.leaveRaid), would otherwise run its win or failure twice.
     */
    public static boolean holdStop(RaidInstance raid, boolean success) {
        if (raid != releasing && SvRaidAccess.finished(raid) && SvRaidAccess.ours(raid)) return true;
        if (raid == releasing || success || !SvRaidAccess.ours(raid)) return false;
        if (OUT.containsKey(raid)) return true;
        if (SvRaidAccess.hp(raid) <= 0) return true;
        return SvRaidAccess.maxTime(raid) > 0 && SvRaidAccess.time(raid) <= 0 && start(raid);
    }

    /** Whether Raid Dens' failure message should be suppressed, which is while we run its failure after the players have gone (RaidQuietMixin). */
    public static boolean quiet() {
        return quiet;
    }

    public static boolean outOfTime(RaidInstance raid) {
        return OUT.containsKey(raid);
    }

    public static boolean reviving(ServerPlayer player) {
        return REVIVING.containsKey(player.getUUID());
    }

    /** A raider of this raid who is knocked out and waiting to revive (the host if they are), or null. */
    static @Nullable ServerPlayer downIn(RaidInstance raid, UUID host) {
        if (REVIVING.isEmpty() || server == null || OUT.containsKey(raid)) return null;
        ServerPlayer pick = null;
        for (Map.Entry<UUID, Revive> each : REVIVING.entrySet()) {
            if (each.getValue().raid() != raid) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(each.getKey());
            if (player == null || player.isRemoved()) continue;
            if (player.getUUID().equals(host)) return player;
            if (pick == null) pick = player;
        }
        return pick;
    }

    /** Whether the player's raid in one of our dens is still going: not won, lost or out of time. */
    static boolean goesOn(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        return raid != null && SvRaidAccess.ours(raid) && SvRaidAccess.active(raid) && !SvRaidAccess.finished(raid) && !OUT.containsKey(raid) && SvRaidAccess.hp(raid) > 0;
    }

    /** Starts the out of time sequence: stops the battles and sends the message. False when the boss is gone, leaving the failure to Raid Dens. */
    private static boolean start(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return false;
        Out out = new Out(raid, now + LEAVE_WAIT * 20L);
        OUT.put(raid, out);
        Set<ServerPlayer> everyone = new LinkedHashSet<>(SvRaidAccess.players(raid));
        everyone.addAll(boss.level().getEntitiesOfClass(ServerPlayer.class, boss.getBoundingBox().inflate(64)));
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            if (!battle.getEnded()) battle.stop();
        }
        Component name = boss.getPokemon().getSpecies().getTranslatedName();
        for (ServerPlayer player : everyone) {
            if (player.hasDisconnected() || player.level() != boss.level()) continue;
            Revive waiting = REVIVING.remove(player.getUUID());
            MAX_WAIT.remove(player.getUUID());
            if (waiting != null) heal(player, waiting.pokemon());
            out.waiting.add(player.getUUID());
            ServerPlayNetworking.send(player, new OutOfTime(name, boss.getId(), boss.getX(), boss.getY(), boss.getZ()));
        }
        RaidDenPlus.LOGGER.debug("Out of time against {}: battles stopped, {} player(s) told: {}", name.getString(), out.waiting.size(),
                everyone.stream().map(p -> p.getName().getString()).toList());
        if (out.waiting.isEmpty()) release(out);
        return true;
    }

    private static void home(ServerPlayer player) {
        for (Out out : List.copyOf(OUT.values())) {
            if (!out.waiting.remove(player.getUUID())) continue;
            RaidDenPlus.LOGGER.debug("{} read the line: back where they stood", player.getName().getString());
            if (out.waiting.isEmpty()) release(out);
            sendBack(player);
            return;
        }
    }

    /** Run from the raid menu, with the player's screen already white: gives up the raid within this tick. */
    private static void giveUp(ServerPlayer player) {
        String who = player.getName().getString();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        String no = null;
        if (raid == null || !SvRaidAccess.active(raid) || !SvRaidAccess.ours(raid)) no = "they're in no raid of ours that's on";
        else if (OUT.containsKey(raid)) no = "it's out of time already";
        else if (SvRaidAccess.hp(raid) <= 0) no = "the boss is beaten";
        else if (SvRaidAccess.players(raid).stream().anyMatch(p -> !p.getUUID().equals(player.getUUID()))) no = "other players are in it";
        if (no != null) {
            RaidDenPlus.LOGGER.debug("{} can't give up: {}", who, no);
            ServerPlayNetworking.send(player, new RunAnswer(false));
            return;
        }
        // Mark the raid as out while the battles stop, so Raid Dens doesn't fail it at the first one (holdStop) and a faint now
        // doesn't start a revival (knockedOut).
        Out out = new Out(raid, now);
        OUT.put(raid, out);
        List<UUID> down = new ArrayList<>();
        Revive waiting = REVIVING.remove(player.getUUID());
        MAX_WAIT.remove(player.getUUID());
        if (waiting != null && waiting.pokemon() != null) down.add(waiting.pokemon());
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            BattleActor actor = battle.getActor(player);
            if (actor != null) for (BattlePokemon each : actor.getPokemonList()) if (each.getHealth() <= 0) down.add(each.getOriginalPokemon().getUuid());
            if (!battle.getEnded()) battle.stop();
        }
        FAINTED.remove(player.getUUID());
        // recall theirs and the helpers' straight away with no beam, like SvRaidWin.quietRecall
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity there = pokemon == null ? null : pokemon.getEntity();
            if (there != null && !there.isRemoved()) pokemon.recall();
        }
        SvRaidHelpers.quietRecall(player.getUUID());
        for (UUID id : down) heal(player, id);
        release(out);
        sendBack(player);
        RaidDenPlus.LOGGER.debug("{} gave up: back where they stood", who);
    }

    /**
     * Called by SvRaidIntro when this player's battle couldn't be started. They are told and sent back where they stood: through
     * the white like Run if they're alone in the raid (which ends it), otherwise on their own a tick later, since the intro is
     * still ticking.
     */
    static void failedStart(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
        RaidInstance raid = SvRaidAccess.raidOf(player);
        boolean alone = raid != null && SvRaidAccess.players(raid).stream().noneMatch(p -> !p.getUUID().equals(player.getUUID()));
        RaidDenPlus.LOGGER.debug("{}'s battle couldn't start: sent home ({})", player.getName().getString(), alone ? "the raid given up" : "the others stay");
        if (alone) ServerPlayNetworking.send(player, new RunAnswer(true));
        else {
            MinecraftServer s = player.level().getServer();
            s.tell(new TickTask(s.getTickCount(), () -> sendBack(player)));
        }
    }

    private static void sendBack(ServerPlayer player) {
        if (!player.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension")) return;
        BattleHold.unlock(player);
        HELD.remove(player.getUUID());
        SvRaidAccess.returnHome(player);
    }

    /** Runs Raid Dens' own failure now the players are out or leaving, for its end events and clean-up, with its message suppressed. */
    private static void release(Out out) {
        OUT.remove(out.raid);
        if (!SvRaidAccess.active(out.raid)) return;
        releasing = out.raid;
        quiet = true;
        try {
            SvRaidAccess.stopRaid(out.raid, false);
        } finally {
            quiet = false;
            releasing = null;
        }
        RaidDenPlus.LOGGER.debug("Raid Dens' failure run, the raid is over");
    }

    /** Called from SvRaidHud's server tick. */
    static void tick(MinecraftServer server, long tick) {
        now = tick;
        SvRaidTimer.server = server;
        if (tick % 10 == 0) warn();
        for (Out out : List.copyOf(OUT.values())) {
            out.waiting.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
            if (now >= out.until && !out.waiting.isEmpty()) {
                List<ServerPlayer> late = new ArrayList<>();
                for (UUID id : out.waiting) {
                    ServerPlayer player = server.getPlayerList().getPlayer(id);
                    if (player != null) late.add(player);
                }
                out.waiting.clear();
                RaidDenPlus.LOGGER.debug("{} s gone: sending the rest back ({})", LEAVE_WAIT, late.stream().map(p -> p.getName().getString()).toList());
                release(out);
                late.forEach(SvRaidTimer::sendBack);
            } else if (out.waiting.isEmpty()) {
                release(out);
            }
        }
        MAX_WAIT.keySet().retainAll(REVIVING.keySet());
        REJOINING.values().removeIf(r -> now > r.until + 20);
        if (!REVIVING.isEmpty()) {
            for (Map.Entry<UUID, Revive> each : List.copyOf(REVIVING.entrySet())) {
                Revive revive = each.getValue();
                ServerPlayer player = server.getPlayerList().getPlayer(each.getKey());
                if (player == null) {
                    REVIVING.remove(each.getKey());
                    MAX_WAIT.remove(each.getKey());
                    continue;
                }
                boolean on = SvRaidAccess.active(revive.raid()) && !OUT.containsKey(revive.raid());
                MaxWait wait = MAX_WAIT.get(each.getKey());
                if (on && (wait != null ? !maxDue(player, wait) : now < revive.due())) continue;
                // the boss is beaten (the helpers' hits can do it while they wait) and the win is on its way: no new battle
                if (on && SvRaidAccess.hp(revive.raid()) <= 0) continue;
                REVIVING.remove(each.getKey());
                if (wait != null) {
                    MAX_WAIT.remove(each.getKey());
                    if (!on) RaidDenPlus.LOGGER.debug("{}'s revival dropped: the raid is over", player.getName().getString());
                }
                Pokemon healed = heal(player, revive.pokemon());
                if (!on) continue;
                PokemonEntity boss = SvRaidAccess.boss(revive.raid());
                if (boss == null || player.level() != boss.level() || BattleRegistry.getBattleByParticipatingPlayer(player) != null) continue;
                Pokemon lead = healed;
                if (lead == null) {
                    for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                        if (pokemon != null && !pokemon.isFainted()) {
                            lead = pokemon;
                            break;
                        }
                    }
                }
                if (lead == null) continue;
                BattleHold.lock(player);
                HELD.add(player.getUUID());
                // the game's re-send scene (ej_raid_resortie): a close-up of the trainer throwing, then their Pokémon landing
                if (revive.tries() == 0) SvRaidFx.play(player, SvRaidFx.RESEND, null, boss.position(), "normal", lead.getSpecies().getTranslatedName(), 0);
                boolean again = SvRaidIntro.resume(player, boss, lead);
                if (again && MaxRaids.isMax(revive.raid())) REJOINING.put(each.getKey(), new Rejoin(revive.raid(), now + REJOIN_HOLD));
                // refused: ask again a second later, and stay knocked out until then
                if (!again && revive.tries() < MOST_TRIES) REVIVING.put(each.getKey(), new Revive(revive.raid(), lead.getUuid(), now + 20, revive.tries() + 1));
                RaidDenPlus.LOGGER.debug("{}'s {} is back up: battle {}", player.getName().getString(), lead.getSpecies().getName(),
                        again ? "started again" : revive.tries() < MOST_TRIES ? "refused by Raid Dens, asked again in a second" : "refused by Raid Dens (they throw to go on)");
            }
        }
        if (!HELD.isEmpty()) {
            HELD.removeIf(id -> {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player == null) return true;
                boolean inDen = SvRaidDens.isOurs(player.level(), player.position())
                        && player.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension");
                if (inDen && (REVIVING.containsKey(id) || BattleRegistry.getBattleByParticipatingPlayer(player) != null)) {
                    BattleHold.lock(player);
                    return false;
                }
                BattleHold.unlock(player);
                return true;
            });
        }
    }

    /**
     * Whether a Max raid revival is due, after MAX_REVIVE_TURNS of the raid's turns. With no battle to pass turns, each
     * FALLBACK_TURN_TICKS counts as one.
     */
    private static boolean maxDue(ServerPlayer player, MaxWait wait) {
        String who = player.getName().getString();
        if (otherBattle(wait.raid, player)) {
            if (wait.stall >= 0) {
                wait.stall = -1;
                RaidDenPlus.LOGGER.debug("{}: another battle of the raid is on, its turns count again", who);
            }
        } else if (wait.stall < 0) {
            wait.stall = now;
            RaidDenPlus.LOGGER.debug("{}: no other battle on in the raid, so its turns can't pass: one turn each {} s instead", who,
                    FALLBACK_TURN_TICKS / 20f);
        } else if (now - wait.stall >= FALLBACK_TURN_TICKS) {
            wait.stall = now;
            MaxStorm.standIn(wait.raid, "nobody is up");
        }
        int raidTurns = MaxStorm.turns(wait.raid), gone = MaxStorm.passed(wait.raid);
        int left = Math.max(0, wait.at + MAX_REVIVE_TURNS - gone);
        if (left != wait.shown) {
            wait.shown = left;
            if (left > 0) {
                RaidDenPlus.LOGGER.debug("{}: {} {} until revival (raid turns gone {}, {} stood in for)", who, left,
                        left == 1 ? "turn" : "turns", raidTurns, gone - raidTurns);
            } else {
                RaidDenPlus.LOGGER.debug("{}: {} turns since the faint (raid turns gone {}, {} stood in for): back up for turn {}",
                        who, MAX_REVIVE_TURNS, raidTurns, gone - raidTurns, raidTurns + 1);
            }
        }
        return left <= 0;
    }

    /** Whether another battle in the raid can pass its turns: another raider's, or a helper's in the shared round. */
    private static boolean otherBattle(RaidInstance raid, ServerPlayer player) {
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            if (!battle.getEnded() && battle.getActor(player) == null && (!SvRaidHelpers.helps(battle) || RaidTurns.shared(battle))) return true;
        }
        return false;
    }

    /**
     * Called by RaidTurns before it decides a shared round. True (wait) while a revived Max raider's new battle has started but
     * isn't among the round's battles yet (seated holds the players whose battles are), for at most REJOIN_HOLD, so they make it
     * back for this turn.
     */
    static boolean rejoining(RaidInstance raid, Set<UUID> seated) {
        if (REJOINING.isEmpty()) return false;
        boolean hold = false;
        for (Iterator<Map.Entry<UUID, Rejoin>> it = REJOINING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Rejoin> each = it.next();
            Rejoin r = each.getValue();
            if (r.raid != raid) continue;
            if (seated.contains(each.getKey())) {
                it.remove();
                RaidDenPlus.LOGGER.debug("{}'s new battle joined the shared round", name(each.getKey()));
                continue;
            }
            if (now > r.until) {
                it.remove();
                RaidDenPlus.LOGGER.debug("{}'s new battle didn't join the shared round within {} s: the round goes on without it", name(each.getKey()),
                        REJOIN_HOLD / 20);
                continue;
            }
            if (!r.told) {
                r.told = true;
                RaidDenPlus.LOGGER.debug("The round waits for {}'s new battle to join", name(each.getKey()));
            }
            hold = true;
        }
        return hold;
    }

    /**
     * Restarts a raider's battle that can't go on (RaidBattleWatch). It is stopped without counting a faint, time or storm,
     * and the same Pokémon is sent out into a new one START_OVER ticks later. A shared round waits for it.
     */
    static void startOver(ServerPlayer player, RaidInstance raid, PokemonBattle battle, String why) {
        UUID id = player.getUUID();
        if (REVIVING.containsKey(id)) return;
        BattleActor actor = battle.getActor(player);
        UUID lead = null;
        if (actor != null) {
            for (ActiveBattlePokemon each : actor.getActivePokemon()) if (each.getBattlePokemon() != null) lead = each.getBattlePokemon().getOriginalPokemon().getUuid();
            if (lead == null && !actor.getPokemonList().isEmpty()) lead = actor.getPokemonList().getFirst().getOriginalPokemon().getUuid();
        }
        RaidDenPlus.LOGGER.warn("Restarting {}'s raid battle: {}", player.getName().getString(), why);
        // removed from the raid first, so Raid Dens doesn't count it as a loss
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        try {
            battle.getDispatches().clear();
            if (!battle.getEnded()) battle.stop();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop {}'s raid battle cleanly", player.getName().getString(), e);
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            PokemonEntity there = pokemon == null ? null : pokemon.getEntity();
            if (there != null && !there.isRemoved()) pokemon.recall();
        }
        FAINTED.remove(id);
        REVIVING.put(id, new Revive(raid, lead, now + START_OVER, 0));
        HELD.add(id);
        BattleHold.lock(player);
        if (MaxRaids.isMax(raid)) REJOINING.put(id, new Rejoin(raid, now + START_OVER + REJOIN_HOLD));
    }

    /** Heals the party Pokémon a faint took out, as the games do; null when it isn't in the party. */
    private static @Nullable Pokemon heal(ServerPlayer player, @Nullable UUID id) {
        if (id == null) return null;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getUuid().equals(id)) {
                if (pokemon.isFainted()) pokemon.heal();
                return pokemon;
            }
        }
        return null;
    }

    private static String name(UUID id) {
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
        return player == null ? id.toString() : player.getName().getString();
    }
}
