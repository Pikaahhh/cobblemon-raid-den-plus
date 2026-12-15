package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.DefaultActionResponse;
import com.cobblemon.mod.common.battles.InBattleMove;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.PassActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionRequest;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.exception.IllegalActionChoiceException;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMakeChoicePacket;
import com.cobblemon.mod.common.net.messages.client.battle.BattleQueueRequestPacket;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.util.IRaidBattle;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Plays a Max raid with two or more players as one shared 4v1 battle, where raiders wait for each other and moves run in order.
 * Cobblemon Raid Dens gives each raider their own battle against the same boss, sharing only its HP and stat stages; this joins
 * those battles into one. The Showdown side is RaidShowdown.
 * <ul>
 * <li>Applies to Max raids in our dens (MaxRaids.isMax) with two or more players. Helper trainers aren't in any battle. A Tera raid
 *     is never shared: as in Scarlet and Violet, each raider's battle runs by itself, sharing only the boss's HP, so a raider's turns
 *     and a Terastallisation with its scene play at once without waiting for the others to pick. A one-player raid isn't shared and
 *     runs as normal apart from the boss's targeting (soloHold, below). A dev command can share a solo Max raid.</li>
 * <li>The boss waits: in a raid battle its actor doesn't choose when Showdown asks (RaidBossChoiceMixin on
 *     AIBattleActor.onChoiceRequested), and the battle joins the raid's pool (RaidShowdown.attach).</li>
 * <li>Once every raider in a running battle has picked, the boss's single attack for the round is decided. In each battle the raid
 *     AI's own plan is scored by how much of that battle's Pokémon it would take (knockouts first) and used in the battle where it
 *     does the most, with ties rotating between raiders. The boss passes in every other battle. A move that hits every foe
 *     (allAdjacentFoes / allAdjacent) runs in every battle at once with the spread damage reduction, and the boss's own stat
 *     changes count once. In a Max raid the boss attacks a random raider each round instead; spread moves still hit everyone.
 *     Helpers with a Pokémon out are also in the roll: a helper picked takes a damaging move outside the battle
 *     (SvRaidHelpers.bossHit) while every battle's boss passes, and the round waits until that move has played (holdUntil). Spread
 *     moves hit the helpers too (SvRaidHelpers.spreadPending). Status moves always go in a battle.</li>
 * <li>The round's actions, every raider's and the boss's, then run one at a time across all battles in Showdown's own order
 *     (priority, Speed, random ties; RaidShowdown.step). Each waits until every battle has finished showing the last one
 *     (SETTLE_TICKS with no battle busy), and the round ends in all of them together (finish), which sends everyone's next choices.
 *     A battle that needs a mid-round choice (a replacement after a faint, U-turn) holds the others until it has it. Nothing more
 *     runs once the boss's HP is 0.</li>
 * <li>Every line one raider's battle shows, except its own "Turn N", is copied into the other logs (RaidLogShareMixin) ECHO_TICKS
 *     later, unless the same text already showed there within ECHO_TICKS. A line every battle shows at once therefore appears
 *     only once in each.</li>
 * <li>A raider who has picked while others haven't sees a wait hint under Cobblemon's battle hint (RaidTurnsClient).</li>
 * <li>In Max raids the Dynamax chance moves on at the end of each round (MaxChance.roundOver).</li>
 * </ul>
 * A battle that ends (a faint, Run) is left out from then on and taken out of the shared battle on the next tick (dropEnded: out of
 * attached and Showdown's pool, so the counts are the live battles'); a new one after a revival joins at its boss's first choice, so
 * at the next round, and the other raiders' requests are left as they are. With fewer than two players left the pool is released
 * (RaidShowdown.release) and the last battle runs on its own. Any Showdown error does the same, so a raid never gets stuck.
 * <p>
 * The net: a round waiting to be decided (every action of the last one played, nothing held) is watched (stall). After NET_TICKS, a
 * battle that has ended in Showdown or is no longer in its pool is dropped (detach: out of the round, its boss choosing by itself, its
 * own turns from then on). With every live raider picked, a boss that isn't waiting with a request is held again, or dropped if it
 * has no choice to make. A raider who can't pick (no choice asked of them and none given, their request lost) is asked again while
 * Showdown's request is known, else dropped. After MENU_TICKS, and every MENU_TICKS more, a raider still choosing is sent their
 * request and move menu again, which brings back a menu their client lost; a raider who simply hasn't picked is never dropped.
 * Dev builds add commands to show the state, share solo raids and auto-pick for other raiders, and a system property that
 * auto-picks for named players.
 * <p>
 * A solo raid with helpers also holds the boss's choice (soloHold) until the player has picked. The boss's move then goes at the
 * player or, rolled across the player and helpers with a Pokémon out, at a helper (the boss passes once that move has played). A
 * lone player with three helpers is hit about one round in four, as in Sword. Anything else, such as a forced switch or no helper
 * out, is left to the raid AI.
 */
public final class RaidTurns {
    static final int SETTLE_TICKS = 8, ECHO_TICKS = 30, AUTOPLAY_TICKS = 30;
    /** The net (stall): how long a round waits to be decided before a battle that can't go on is dropped, and before a raider still
     *  choosing is sent their menu again (then every MENU_TICKS; long enough that it rarely lands mid-pick, where Cobblemon's client
     *  takes the new request over the half-made choice and the pick is made twice). */
    static final int NET_TICKS = 200, MENU_TICKS = 600;
    static final double STATUS_SCORE = 0.3;
    private static final Map<RaidInstance, Shared> RAIDS = new LinkedHashMap<>();
    private static final Map<PokemonBattle, Shared> BATTLES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<AIBattleActor> WAITING = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));
    /** Raids whose shared battle was released. They are never shared again; their battles run on their own to the end. */
    private static final Set<Object> CLOSED = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean solo, autoplay, quiet;
    private static @Nullable UUID autoplayExcept;
    private static final Set<String> AUTOBATTLE = new HashSet<>();

    /**
     * A solo raider's battle whose boss waits for them to pick (soloHold). then is the boss's response, sent once its move on a
     * helper has played out (until).
     */
    private static final class Solo {
        final Seat seat;
        final RaidInstance raid;
        /** The turn the boss's choice is held for, so the boss acts once per turn. */
        final int turn;
        @Nullable ShowdownActionResponse then;
        long until;
        boolean askedAgain;

        Solo(Seat seat, RaidInstance raid) {
            this.seat = seat;
            this.raid = raid;
            this.turn = seat.battle.getTurn();
        }
    }

    private static final Map<AIBattleActor, Solo> SOLO = Collections.synchronizedMap(new WeakHashMap<>());
    private static long now;
    /** Set when a solo hold fails; after that the raid AI chooses normally for the rest of the session. */
    private static boolean soloBroken;

    /** Server to a raider: whether their locked battle menu is waiting for the others' picks (PICKS) or not (NONE). */
    public record Wait(int state) implements CustomPacketPayload {
        public static final int NONE = 0, PICKS = 1;
        public static final Type<Wait> TYPE = new Type<>(RaidDenPlus.id("raid_turn_wait"));
        public static final StreamCodec<ByteBuf, Wait> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Wait::state, Wait::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Seat {
        final PokemonBattle battle;
        final PlayerBattleActor side;
        final AIBattleActor boss;
        final String name;
        final String id;

        Seat(PokemonBattle battle, PlayerBattleActor side, AIBattleActor boss) {
            this.battle = battle;
            this.side = side;
            this.boss = boss;
            this.name = battle.getPlayers().isEmpty() ? side.getName().getString() : battle.getPlayers().getFirst().getName().getString();
            this.id = battle.getBattleId().toString();
        }
    }

    private static final class Line {
        final PokemonBattle from;
        final Component message;
        final String text;
        final int at;
        final Set<UUID> sentTo = new HashSet<>();
        boolean done;

        Line(PokemonBattle from, Component message, int at) {
            this.from = from;
            this.message = message;
            this.text = message.getString();
            this.at = at;
        }
    }

    private static final class Shared {
        /** Whether the finishing blow at 1 HP has been requested yet (only once). */
        boolean finishing;
        final RaidInstance raid;
        final String id;
        final String bossName;
        final Set<PokemonBattle> attached = Collections.newSetFromMap(new WeakHashMap<>());
        /** Battles the net took out (detach): they run on their own and never join again. */
        final Set<PokemonBattle> dropped = Collections.newSetFromMap(new WeakHashMap<>());
        final List<Line> heard = new ArrayList<>();
        final Map<UUID, Integer> waitShown = new HashMap<>();
        @Nullable UUID last;
        int ticks, idleTicks, rounds;
        /** Ticks the round has waited to be decided (the net); reset whenever anything plays or a round is decided. */
        int stall;
        /** The round's actions wait until this tick while the boss's move on a helper plays out. */
        int holdUntil;

        Shared(RaidInstance raid, String id, String bossName) {
            this.raid = raid;
            this.id = id;
            this.bossName = bossName;
        }
    }

    private RaidTurns() {
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Wait.TYPE, Wait.CODEC);
        String names = System.getProperty("raid_den_plus.raid.autobattle", "");
        for (String n : names.split(",")) if (!n.isBlank()) AUTOBATTLE.add(n.trim().toLowerCase(Locale.ROOT));
        if (!AUTOBATTLE.isEmpty()) RaidDenPlus.LOGGER.debug("The server picks for {} in raids", AUTOBATTLE);
        ServerTickEvents.END_SERVER_TICK.register(RaidTurns::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RAIDS.clear();
            SOLO.clear();
            CLOSED.clear();
            BATTLES.clear();
            WAITING.clear();
        });
        DevCommands.register(dev -> dev
                        .then(Commands.literal("raidturns")
                                .executes(c -> {
                                    c.getSource().sendSuccess(() -> Component.literal(describe()), false);
                                    return 1;
                                })
                                .then(Commands.literal("solo")
                                        .then(Commands.literal("on").executes(c -> {
                                            solo = true;
                                            c.getSource().sendSuccess(() -> Component.literal("Raids of one player are shared battles too (from the boss's next choice)"), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("off").executes(c -> {
                                            solo = false;
                                            c.getSource().sendSuccess(() -> Component.literal("Raids of one player run as before"), false);
                                            return 1;
                                        })))
                                .then(Commands.literal("autoplay")
                                        .then(Commands.literal("on").executes(c -> {
                                            autoplay = true;
                                            autoplayExcept = c.getSource().getPlayer() == null ? null : c.getSource().getPlayer().getUUID();
                                            c.getSource().sendSuccess(() -> Component.literal("The server picks for every other raider"), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("off").executes(c -> {
                                            autoplay = false;
                                            autoplayExcept = null;
                                            c.getSource().sendSuccess(() -> Component.literal("Raiders pick for themselves"), false);
                                            return 1;
                                        })))));
    }

    // ------------------------------------------------------------------ the boss's choice (RaidBossChoiceMixin)

    /** Whether this AI actor's choice is held for the raid's round; true means it doesn't choose now. */
    public static boolean holdChoice(AIBattleActor actor) {
        if (!(actor instanceof PokemonBattleActor)) return false;
        PokemonBattle battle;
        try {
            battle = actor.getBattle();
        } catch (RuntimeException e) {
            return false;
        }
        if (battle == null || battle.getEnded() || battle.getSide2().getActors().length == 0 || battle.getSide2().getActors()[0] != actor) return false;
        RaidInstance raid = raidOf(battle);
        if (raid == null) return false;
        Shared s = shared(raid);
        if (s == null) return soloHold(actor, battle, raid);
        if (s.dropped.contains(battle)) return false;   // the net took it out: its own turns from then on
        if (!s.attached.contains(battle)) {
            if (!RaidShowdown.attach(battle.getBattleId().toString(), s.id)) {
                RaidDenPlus.LOGGER.warn("Raid {}: couldn't hold a battle ({}), so it runs on its own", s.bossName, battle.getBattleId());
                return false;
            }
            s.attached.add(battle);
            BATTLES.put(battle, s);
            RaidDenPlus.LOGGER.debug("{}: {}'s battle joins the shared battle (turn {}, {} battles)", s.bossName, seatName(battle),
                    battle.getTurn(), s.attached.size());
        }
        WAITING.add(actor);
        return true;
    }

    /**
     * In a solo raid with helpers out, holds the boss's choice until the player has picked (soloTick). Returns false, letting the
     * raid AI choose now, in any other case.
     */
    private static boolean soloHold(AIBattleActor actor, PokemonBattle battle, RaidInstance raid) {
        // Asked again for a turn already held (the battle AI can be asked again): keep the existing hold rather than rolling again,
        // or the boss would hit a helper each time and then the player as well in the same turn.
        Solo had = SOLO.get(actor);
        if (had != null && had.seat.battle == battle && had.turn == battle.getTurn() && !battle.getEnded()) {
            if (!had.askedAgain) RaidDenPlus.LOGGER.debug("{}: turn {}: the boss was asked again for its choice; its hold (one action this turn) stands",
                    seatName(battle), had.turn);
            had.askedAgain = true;
            return true;
        }
        if (had != null) SOLO.remove(actor);
        if (soloBroken || !MaxRaids.isMax(raid) || CLOSED.contains(raid) || !SvRaidAccess.ours(raid) || SvRaidAccess.finished(raid) || SvRaidAccess.players(raid).size() > 1) return false;
        if (SvRaidAccess.health(raid) <= 0 || SvRaidHelpers.targets(raid).isEmpty()) return false;
        PlayerBattleActor side = null;
        for (BattleActor a : battle.getSide1().getActors()) if (a instanceof PlayerBattleActor p) side = p;
        if (side == null) return false;
        ShowdownActionRequest request = actor.getRequest();
        if (request == null || request.getWait() || request.getActive() == null || request.getActive().isEmpty() || actor.getActivePokemon().isEmpty()
                || request.getForceSwitch().stream().anyMatch(b -> b)) return false;
        SOLO.put(actor, new Solo(new Seat(battle, side, actor), raid));
        return true;
    }

    private static void soloTick() {
        List<Solo> all;
        synchronized (SOLO) {
            all = new ArrayList<>(SOLO.values());
        }
        for (Solo o : all) {
            Seat t = o.seat;
            if (t.battle.getEnded() || !SvRaidAccess.active(o.raid)) {
                SOLO.remove(t.boss);
                continue;
            }
            if (o.then != null) {
                // the boss only passes once its hit on the helper has landed, so the player's next menu comes after it
                if (now < o.until || SvRaidHelpers.pending(o.raid)) continue;
                SOLO.remove(t.boss);
                choose(t, o.then);
                RaidDenPlus.LOGGER.debug("{}: turn {}: the boss's hit on a helper has landed; it passes in the battle and the turn plays out", t.name, o.turn);
                continue;
            }
            if (!picked(t) || busy(t) || SvRaidHelpers.pending(o.raid)) continue;
            ShowdownActionResponse plan = plan(t);
            String bossName = SvRaidAccess.boss(o.raid) == null ? "the boss" : SvRaidAccess.boss(o.raid).getPokemon().getSpecies().getName();
            if (plan instanceof MoveActionResponse move && damaging(move.getMoveName())) {
                if (spread(move.getMoveName())) {
                    SvRaidHelpers.spreadPending(o.raid, move.getMoveName());
                } else {
                    List<UUID> helpers = SvRaidHelpers.targets(o.raid);
                    int roll = helpers.isEmpty() ? 0 : ThreadLocalRandom.current().nextInt(1 + helpers.size());
                    int hold = roll < 1 ? -1 : SvRaidHelpers.bossHit(o.raid, helpers.get(roll - 1), move.getMoveName(), true);
                    if (hold >= 0) {
                        o.then = PassActionResponse.INSTANCE;
                        o.until = now + hold;
                        RaidDenPlus.LOGGER.debug("{}: turn {}: {} has picked; the boss's one action (picked at random from {} and {} helper(s)): a helper with {}, then it passes in the battle",
                                bossName, o.turn, t.name, t.name, helpers.size(), move.getMoveName());
                        continue;
                    }
                }
            }
            SOLO.remove(t.boss);
            choose(t, plan);
            RaidDenPlus.LOGGER.debug("{}: turn {}: {} has picked; the boss's one action: {} with {}", bossName, o.turn, t.name, t.name,
                    plan instanceof MoveActionResponse move ? move.getMoveName() : plan);
        }
    }

    private static boolean damaging(String move) {
        String target = RaidShowdown.target(move);
        return !target.isEmpty() && !target.endsWith("/Status");
    }

    private static @Nullable Shared shared(RaidInstance raid) {
        Shared s = RAIDS.get(raid);
        if (s != null) return s;
        if (CLOSED.contains(raid) || !SvRaidAccess.ours(raid) || SvRaidAccess.finished(raid)) return null;
        int players = SvRaidAccess.players(raid).size();
        if (players < 2 && !solo) return null;
        if (!RaidShowdown.available()) return null;
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return null;
        // Max raids only: a Tera raid's battles stay each raider's own, so nobody's turn or Terastallisation waits for the others
        if (!MaxRaids.isMax(raid)) return null;
        s = new Shared(raid, boss.getPokemon().getUuid().toString(), boss.getPokemon().getSpecies().getName());
        RAIDS.put(raid, s);
        RaidDenPlus.LOGGER.debug("{}: a shared battle for {} player(s){}, Max raid", s.bossName, players, players < 2 ? " (solo)" : "");
        return s;
    }

    /** The raid a battle belongs to: its Raid Dens session's boss fight (IRaidBattle), or else found among the active raids. */
    public static @Nullable RaidInstance raidOf(PokemonBattle battle) {
        RaidSession session = ((IRaidBattle) battle).crd_getRaidSession();
        RaidInstance raid = session == null ? null : session.getActive();
        if (raid != null) return raid;
        for (RaidInstance each : SvRaidAccess.raids()) {
            if (each.getBattles().contains(battle)) return each;
        }
        return null;
    }

    // ------------------------------------------------------------------ the log (RaidLogShareMixin)

    /** Queues a line this battle showed so it is shown in the raid's other battles too. */
    public static void forward(PokemonBattle battle, Component message) {
        if (quiet || BATTLES.isEmpty() || battle.getTurn() < 1) return;
        // each battle shows its own "Turn N" (a revived raider's new battle counts from 1)
        if (message.getContents() instanceof TranslatableContents t && t.getKey().startsWith("cobblemon.battle.turn")) return;
        Shared s = BATTLES.get(battle);
        if (s == null) return;
        s.heard.add(new Line(battle, message, s.ticks));
    }

    private static void echo(Shared s, List<Seat> seats) {
        if (s.heard.isEmpty()) return;
        boolean was = quiet;
        quiet = true;
        try {
            for (Line line : s.heard) {
                if (line.done || s.ticks - line.at < ECHO_TICKS) continue;
                line.done = true;
                for (Seat t : seats) {
                    if (t.battle == line.from || echoed(s, t, line)) continue;
                    t.side.sendMessage(line.message);
                    line.sentTo.add(t.side.getUuid());
                }
            }
        } finally {
            quiet = was;
        }
        s.heard.removeIf(line -> line.done && s.ticks - line.at > 2 * ECHO_TICKS);
    }

    private static boolean echoed(Shared s, Seat t, Line line) {
        for (Line other : s.heard) {
            if (other == line || Math.abs(other.at - line.at) > ECHO_TICKS || !other.text.equals(line.text)) continue;
            if (other.from == t.battle || other.sentTo.contains(t.side.getUuid())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the round

    private static void tick(MinecraftServer server) {
        now++;
        if (!SOLO.isEmpty()) {
            try {
                soloTick();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("A solo raid boss failed to choose; leaving solo raids to the raid AI from now on", e);
                soloBroken = true;
                List<Solo> all;
                synchronized (SOLO) {
                    all = new ArrayList<>(SOLO.values());
                    SOLO.clear();
                }
                for (Solo o : all) {
                    try {
                        if (!o.seat.battle.getEnded()) o.seat.boss.onChoiceRequested();
                    } catch (RuntimeException ignored) {
                        // the battle is gone
                    }
                }
            }
        }
        if (RAIDS.isEmpty()) return;
        for (Shared s : new ArrayList<>(RAIDS.values())) {
            try {
                tick(s);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Raid {}: the shared round failed, so its battles run on their own", s.bossName, e);
                close(s, "an error");
            }
        }
    }

    private static void tick(Shared s) {
        s.ticks++;
        if (!SvRaidAccess.active(s.raid) || SvRaidAccess.finished(s.raid)) {
            close(s, "the raid is over");
            return;
        }
        if (RaidShowdown.reinstalled()) {
            close(s, "Showdown was reloaded");
            return;
        }
        if (SvRaidAccess.players(s.raid).size() < 2 && !solo) {
            close(s, "fewer than two players left");
            return;
        }
        dropEnded(s);
        List<Seat> seats = seats(s);
        boolean idle = true;
        for (Seat t : seats) {
            if (busy(t)) idle = false;
        }
        s.idleTicks = idle ? s.idleTicks + 1 : 0;
        autoplay(s, seats);
        Map<String, String[]> states = RaidShowdown.status(s.id);
        boolean held = false, choosing = false, done = false;
        for (Seat t : seats) {
            String[] state = states.get(t.id);
            if (state == null) continue;
            if (state.length > 3) {
                RaidDenPlus.LOGGER.error("Raid {}: Showdown error in {}'s battle: {}", s.bossName, t.name, RaidShowdown.error(t.id));
                close(s, "a Showdown error");
                return;
            }
            switch (state[1]) {
                case "held" -> held = true;
                case "wait" -> choosing = true;
                case "done" -> done = true;
                default -> {
                }
            }
        }
        showWaits(s, seats, !idle || held || choosing || done);
        echo(s, seats);
        if (!idle || held || choosing || done) s.stall = 0;
        // Max raids wait 1.5 s after each action has played out before the next (MaxPace)
        int settle = MaxRaids.isMax(s.raid) ? MaxPace.GAP_TICKS : SETTLE_TICKS;
        if (seats.isEmpty() || s.idleTicks < settle) return;
        if (SvRaidAccess.health(s.raid) <= 0) return;
        if (SvRaidAccess.health(s.raid) <= 1.5f && !s.finishing) {
            // the boss is down to the pool's floor; finish it once every battle has played the last step
            for (Seat t : seats) {
                if (t.side.getEntity() instanceof ServerPlayer p && SvRaidWin.finishAtOne(p, t.battle)) {
                    s.finishing = true;
                    break;
                }
            }
            return;
        }
        if (choosing) return;
        if (held) {
            if (s.ticks < s.holdUntil || SvRaidHelpers.pending(s.raid)) return;   // the boss's move on a helper still playing out
            String step = RaidShowdown.step(s.id);
            s.idleTicks = 0;
            RaidDenPlus.LOGGER.debug("{}: round {} step {} (boss {}/{} HP; {} s after the last action played out)", s.bossName, s.rounds + 1, step,
                    Math.round(SvRaidAccess.health(s.raid)), Math.round(SvRaidAccess.maxHealth(s.raid)), settle / 20f);
            return;
        }
        if (done) {
            MaxChance.roundOver(s.raid);
            int ended = RaidShowdown.finish(s.id);
            s.rounds++;
            s.idleTicks = 0;
            RaidDenPlus.LOGGER.debug("{}: round {} over in {} battle(s), the next one's choices sent (boss {}/{} HP)", s.bossName, s.rounds,
                    ended, Math.round(SvRaidAccess.health(s.raid)), Math.round(SvRaidAccess.maxHealth(s.raid)));
            return;
        }
        // a revived Max raider's new battle is about to join this round, so wait for it (SvRaidTimer.rejoining, a few seconds at most)
        Set<UUID> seated = new HashSet<>();
        for (Seat t : seats) seated.add(t.side.getUuid());
        if (SvRaidTimer.rejoining(s.raid, seated)) return;
        if (SvRaidHelpers.pending(s.raid)) return;   // a hit on a helper lands in its own round, never the next
        if (decide(s, seats)) {
            s.stall = 0;
            return;
        }
        s.stall++;
        if (s.stall >= NET_TICKS) net(s, seats, states);
    }

    /** Takes battles of the shared battle that have ended (a faint, Run, a disconnect) out of it now, so nothing counts or waits on
     *  them. */
    private static void dropEnded(Shared s) {
        if (s.attached.isEmpty()) return;
        for (PokemonBattle battle : new ArrayList<>(s.attached)) {
            if (!battle.getEnded()) continue;
            s.attached.remove(battle);
            BATTLES.remove(battle);
            RaidShowdown.detach(battle.getBattleId().toString());
            RaidDenPlus.LOGGER.debug("{}: {}'s battle has ended and leaves the shared battle ({} left)", s.bossName, seatName(battle), s.attached.size());
        }
    }

    /** The net for a round that has waited NET_TICKS to be decided (stall; see the class comment). A battle that can't go on is
     *  dropped (detach) so the others' round goes on; a raider still choosing is sent their menu again every MENU_TICKS, never
     *  dropped. */
    private static void net(Shared s, List<Seat> seats, Map<String, String[]> states) {
        boolean allPicked = true;
        for (Seat t : seats) {
            String[] state = states.get(t.id);
            // (no state at all for any battle: Showdown's call failed, nothing to go on)
            if (state == null && !states.isEmpty() || state != null && "ended".equals(state[1])) {
                detach(s, t, state == null ? "not in Showdown's shared pool any more" : "over in Showdown");
                continue;
            }
            if (picked(t)) continue;
            allPicked = false;
            ShowdownActionRequest request = t.side.getRequest();
            if (!t.side.getMustChoose() && t.side.getResponses().isEmpty()) {
                // no choice asked of them and none given: nothing they do can count
                if (request != null && !request.getWait()) {
                    t.side.setMustChoose(true);
                    t.side.sendUpdate(new BattleQueueRequestPacket(request));
                    t.side.sendUpdate(new BattleMakeChoicePacket());
                    RaidDenPlus.LOGGER.warn("Raid {}: round {}: {} had no choice asked of them after {} s, so they were asked again", s.bossName, s.rounds + 1,
                            t.name, s.stall / 20);
                } else {
                    detach(s, t, "no request to pick from (" + (request == null ? "none" : "a wait") + ")");
                }
                continue;
            }
            if (t.side.getMustChoose() && request != null && s.stall % MENU_TICKS == 0) {
                // still choosing: their menu sent again, which brings back one their client lost
                t.side.sendUpdate(new BattleQueueRequestPacket(request));
                t.side.sendUpdate(new BattleMakeChoicePacket());
                RaidDenPlus.LOGGER.debug("{}: round {}: {} still choosing after {} s; their move menu sent again", s.bossName, s.rounds + 1,
                        t.name, s.stall / 20);
            }
        }
        if (!allPicked) return;
        for (Seat t : seats) {
            if (t.battle.getEnded() || !s.attached.contains(t.battle) || bossReady(t)) continue;
            ShowdownActionRequest request = t.boss.getRequest();
            if (t.boss.getMustChoose() && request != null && !request.getWait() && request.getActive() != null && !request.getActive().isEmpty()
                    && !t.boss.getActivePokemon().isEmpty() && request.getForceSwitch().stream().noneMatch(b -> b)) {
                // a boss asked for its choice whose hold was lost: held again, so the round is decided on the next tick
                WAITING.add(t.boss);
                RaidDenPlus.LOGGER.warn("Raid {}: round {}: every raider picked {} s ago but {}'s boss wasn't held, so it is held again", s.bossName, s.rounds + 1,
                        s.stall / 20, t.name);
            } else {
                detach(s, t, "every raider picked " + s.stall / 20 + " s ago but its boss has no choice to make");
            }
        }
    }

    /** The net takes a battle out of the shared battle: its boss chooses by itself, it plays its own turns from then on (and never
     *  joins again), and the others' round goes on without it. */
    private static void detach(Shared s, Seat t, String why) {
        s.attached.remove(t.battle);
        s.dropped.add(t.battle);
        BATTLES.remove(t.battle);
        RaidShowdown.detach(t.id);
        if (WAITING.remove(t.boss) && !t.battle.getEnded()) {
            try {
                t.boss.onChoiceRequested();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("{}'s raid boss couldn't choose on its own", t.name, e);
            }
        }
        s.waitShown.remove(t.side.getUuid());
        for (ServerPlayer player : t.battle.getPlayers()) {
            if (ServerPlayNetworking.canSend(player, Wait.TYPE)) ServerPlayNetworking.send(player, new Wait(Wait.NONE));
        }
        s.stall = 0;
        RaidDenPlus.LOGGER.warn("Raid {}: round {}: {}'s battle dropped from the shared battle ({}); {} battle(s) left in it, it runs its own turns from now",
                s.bossName, s.rounds + 1, t.name, why, s.attached.size());
    }

    /** The raid's battles in the shared battle that are still running, leaving out any whose player or boss can't be found. */
    private static List<Seat> seats(Shared s) {
        List<Seat> out = new ArrayList<>();
        for (PokemonBattle battle : SvRaidAccess.battles(s.raid)) {
            if (battle.getEnded() || !s.attached.contains(battle)) continue;
            PlayerBattleActor side = null;
            AIBattleActor boss = null;
            for (BattleActor a : battle.getSide1().getActors()) if (a instanceof PlayerBattleActor p) side = p;
            for (BattleActor a : battle.getSide2().getActors()) if (a instanceof AIBattleActor b) boss = b;
            if (side != null && boss != null) out.add(new Seat(battle, side, boss));
        }
        return out;
    }

    private static String seatName(PokemonBattle battle) {
        return battle.getPlayers().isEmpty() ? battle.getBattleId().toString().substring(0, 8) : battle.getPlayers().getFirst().getName().getString();
    }

    private static boolean busy(Seat t) {
        return !t.battle.getDispatches().isEmpty() || !t.battle.getDispatchResult().canProceed();
    }

    private static boolean picked(Seat t) {
        return !t.battle.getEnded() && !t.side.getMustChoose() && !t.side.getResponses().isEmpty();
    }

    private static boolean bossReady(Seat t) {
        if (!WAITING.contains(t.boss)) return false;
        ShowdownActionRequest request = t.boss.getRequest();
        return request != null && !request.getWait() && request.getActive() != null && !request.getActive().isEmpty()
                && !t.boss.getActivePokemon().isEmpty() && request.getForceSwitch().stream().noneMatch(b -> b);
    }

    private static void showWaits(Shared s, List<Seat> seats, boolean playing) {
        for (Seat t : seats) {
            int state = !playing && picked(t) && seats.stream().anyMatch(o -> o != t && !picked(o)) ? Wait.PICKS : Wait.NONE;
            if (s.waitShown.getOrDefault(t.side.getUuid(), Wait.NONE) == state) continue;
            ServerPlayer player = t.battle.getPlayers().isEmpty() ? null : t.battle.getPlayers().getFirst();
            if (player == null || !ServerPlayNetworking.canSend(player, Wait.TYPE)) continue;
            ServerPlayNetworking.send(player, new Wait(state));
            s.waitShown.put(t.side.getUuid(), state);
            RaidDenPlus.LOGGER.debug("{}: {}'s menu: {}", s.bossName, t.name, state == Wait.PICKS ? "waiting for the others to pick" : "no waiting line");
        }
    }

    /** Decides the round's boss action once every raider has picked and every boss waits. Returns whether it was decided. */
    private static boolean decide(Shared s, List<Seat> seats) {
        if (seats.isEmpty()) return false;
        for (Seat t : seats) {
            if (!bossReady(t) || !picked(t)) return false;
        }
        int from = -1;
        for (int i = 0; i < seats.size(); i++) {
            if (seats.get(i).side.getUuid().equals(s.last)) from = i;
        }
        Seat best = null;
        ShowdownActionResponse bestPlan = PassActionResponse.INSTANCE;
        double bestScore = -1;
        StringBuilder scores = new StringBuilder();
        boolean max = MaxRaids.isMax(s.raid);
        List<Seat> movers = new ArrayList<>();
        Map<Seat, ShowdownActionResponse> plans = new LinkedHashMap<>();
        for (int step = 1; step <= seats.size(); step++) {
            Seat t = seats.get(Math.floorMod(from + step, seats.size()));
            ShowdownActionResponse plan = plan(t);
            double score = -1;
            String moveName = "pass";
            if (plan instanceof MoveActionResponse move) {
                moveName = move.getMoveName();
                double damage = RaidShowdown.score(t.id, moveName);
                score = damage > 0 ? damage : STATUS_SCORE;
            }
            scores.append(t.name).append('=').append(moveName).append(String.format(Locale.ROOT, "(%.2f) ", score));
            plans.put(t, plan);
            if (plan instanceof MoveActionResponse) movers.add(t);
            if (score > bestScore + 1e-6) {
                best = t;
                bestPlan = plan;
                bestScore = score;
            }
        }
        if (max && !movers.isEmpty()) {
            // in a Max raid the boss attacks one random raider each round, so a raider isn't always hit; a spread move still hits everyone
            best = movers.get(ThreadLocalRandom.current().nextInt(movers.size()));
            bestPlan = plans.get(best);
        }
        boolean spreadMove = best != null && bestPlan instanceof MoveActionResponse sm && spread(sm.getMoveName());
        if (best != null && bestPlan instanceof MoveActionResponse hm && !spreadMove && damaging(hm.getMoveName())) {
            // helpers are targets too, rolled together with the raiders
            List<UUID> helpers = SvRaidHelpers.targets(s.raid);
            int raiders = Math.max(1, movers.size());
            int roll = helpers.isEmpty() ? -1 : ThreadLocalRandom.current().nextInt(raiders + helpers.size());
            int hold = roll < raiders ? -1 : SvRaidHelpers.bossHit(s.raid, helpers.get(roll - raiders), hm.getMoveName(), true);
            if (hold >= 0) {
                for (Seat t : seats) choose(t, PassActionResponse.INSTANCE);
                s.holdUntil = s.ticks + hold;
                s.last = best.side.getUuid();
                RaidDenPlus.LOGGER.debug("{}: round {}: every raider has picked; the boss (picked at random from {} raider(s) and {} helper(s)) attacks a helper with {}, every battle's boss passes ({})",
                        s.bossName, s.rounds + 1, raiders, helpers.size(), hm.getMoveName(), scores.toString().trim());
                return true;
            }
        }
        if (spreadMove) SvRaidHelpers.spreadPending(s.raid, ((MoveActionResponse) bestPlan).getMoveName());
        if (best != null && bestPlan instanceof MoveActionResponse move && seats.size() > 1 && spread(move.getMoveName())) {
            boolean spread = spread(move.getMoveName());
            Map<Seat, ShowdownActionResponse> uses = new LinkedHashMap<>();
            List<String> missed = new ArrayList<>();
            for (Seat t : seats) {
                ShowdownActionResponse use = t == best ? bestPlan : use(t, move.getMoveName());
                if (use != null) uses.put(t, use);
                else missed.add(t.name);
            }
            RaidShowdown.together(s.id, uses.size() > 1 && spread);
            for (Seat t : seats) choose(t, uses.getOrDefault(t, PassActionResponse.INSTANCE));
            s.last = best.side.getUuid();
            if (max) {
                RaidDenPlus.LOGGER.debug("{}: round {}: the boss uses spread move {} on every raider's Pokémon at once ({} of {} battles{}; {})", s.bossName,
                        s.rounds + 1, move.getMoveName(), uses.size(), seats.size(),
                        missed.isEmpty() ? "" : ", can't use it in " + missed, scores.toString().trim());
            } else {
                RaidDenPlus.LOGGER.debug("{}: round {}: the boss uses {} on every raider ({} battles; {})", s.bossName, s.rounds + 1,
                        move.getMoveName(), uses.size(), scores.toString().trim());
            }
            return true;
        }
        for (Seat t : seats) choose(t, t == best ? bestPlan : PassActionResponse.INSTANCE);
        if (best != null) s.last = best.side.getUuid();
        RaidDenPlus.LOGGER.debug("{}: round {}: every raider has picked; the boss attacks {}{} with {} ({})", s.bossName, s.rounds + 1, max ? "(picked at random) " : "",
                best == null ? "nobody" : best.name, bestPlan instanceof MoveActionResponse move ? move.getMoveName() : "nothing", scores.toString().trim());
        return true;
    }

    /** What the raid AI would do in this battle, or the boss's first usable move if it can't tell. */
    private static ShowdownActionResponse plan(Seat t) {
        ShowdownActionRequest request = t.boss.getRequest();
        if (request == null) return PassActionResponse.INSTANCE;
        ShowdownActionResponse chosen = null;
        try {
            List<ShowdownActionResponse> all = request.iterate(t.boss.getActivePokemon(),
                    (active, moveset, forceSwitch) -> t.boss.getBattleAI().choose(active, t.battle, t.boss.getSide(), moveset, forceSwitch));
            if (!all.isEmpty()) chosen = all.getFirst();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("The raid AI failed to choose in {}'s battle, using the boss's first usable move", t.name, e);
        }
        if (chosen instanceof MoveActionResponse) return chosen;
        ShowdownMoveset moveset = request.getActive() == null || request.getActive().isEmpty() ? null : request.getActive().getFirst();
        if (moveset != null) {
            for (InBattleMove move : moveset.getMoves()) {
                if (move.canBeUsed()) return new MoveActionResponse(move.getId(), foe(t), null);
            }
        }
        return chosen != null ? chosen : PassActionResponse.INSTANCE;
    }

    private static @Nullable String foe(Seat t) {
        List<ActiveBattlePokemon> foes = t.boss.getSide().getOppositeSide().getActivePokemon();
        for (ActiveBattlePokemon foe : foes) {
            if (foe.getBattlePokemon() != null && foe.getBattlePokemon().getHealth() > 0) return foe.getPNX();
        }
        return foes.isEmpty() ? null : foes.getFirst().getPNX();
    }

    /** The same move in another battle, if the boss can use it there. */
    private static @Nullable ShowdownActionResponse use(Seat t, String move) {
        ShowdownActionRequest request = t.boss.getRequest();
        ShowdownMoveset moveset = request == null || request.getActive() == null || request.getActive().isEmpty() ? null : request.getActive().getFirst();
        if (moveset == null) return null;
        for (InBattleMove known : moveset.getMoves()) {
            if (known.getId().equals(move) && known.canBeUsed()) return new MoveActionResponse(move, null, null);
        }
        return null;
    }

    private static boolean spread(String move) {
        String target = RaidShowdown.target(move);
        return target.startsWith("allAdjacentFoes/") || target.startsWith("allAdjacent/");
    }

    private static void choose(Seat t, ShowdownActionResponse response) {
        WAITING.remove(t.boss);
        try {
            t.boss.setActionResponses(List.of(response));
        } catch (IllegalActionChoiceException e) {
            RaidDenPlus.LOGGER.warn("Showdown would refuse {} in {}'s battle, passing instead", response, t.name);
            t.boss.setActionResponses(List.of(PassActionResponse.INSTANCE));
        }
    }

    private static void autoplay(Shared s, List<Seat> seats) {
        if (s.idleTicks < AUTOPLAY_TICKS || !autoplay && AUTOBATTLE.isEmpty()) return;
        for (Seat t : seats) {
            if (!t.side.getMustChoose() || t.side.getUuid().equals(autoplayExcept)) continue;
            if (!autoplay && !AUTOBATTLE.contains(t.name.toLowerCase(Locale.ROOT))) continue;
            ShowdownActionRequest request = t.side.getRequest();
            if (request == null) continue;
            StrongBattleAI ai = new StrongBattleAI(3);
            try {
                List<ShowdownActionResponse> responses = request.iterate(t.side.getActivePokemon(), (active, moveset, forceSwitch) -> {
                    ShowdownActionResponse response = ai.choose(active, t.battle, t.side.getSide(), moveset, forceSwitch);
                    if (forceSwitch && response instanceof PassActionResponse) return new DefaultActionResponse();
                    return response instanceof MoveActionResponse move && move.getGimmickID() != null
                            ? new MoveActionResponse(move.getMoveName(), move.getTargetPnx(), null) : response;
                });
                t.side.setActionResponses(responses);
                RaidDenPlus.LOGGER.debug("{}: autoplay picked {} for {}", s.bossName, responses, t.name);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Autoplay couldn't pick for {}", t.name, e);
            }
        }
    }

    private static void close(Shared s, String why) {
        RAIDS.remove(s.raid);
        CLOSED.add(s.raid);
        int let = RaidShowdown.release(s.id);
        for (PokemonBattle battle : s.attached) {
            BATTLES.remove(battle);
            if (battle.getEnded()) continue;
            for (BattleActor a : battle.getSide2().getActors()) {
                if (a instanceof AIBattleActor boss && WAITING.remove(boss)) {
                    try {
                        boss.onChoiceRequested();
                    } catch (RuntimeException e) {
                        RaidDenPlus.LOGGER.warn("A held raid boss couldn't choose on its own", e);
                    }
                }
            }
            for (ServerPlayer player : battle.getPlayers()) {
                if (ServerPlayNetworking.canSend(player, Wait.TYPE)) ServerPlayNetworking.send(player, new Wait(Wait.NONE));
            }
        }
        s.attached.clear();
        s.dropped.clear();
        RaidDenPlus.LOGGER.debug("{}: the shared battle is over after {} round(s) ({}); {} battle(s) run by themselves", s.bossName, s.rounds, why, Math.max(0, let));
    }

    /**
     * Called from SvRaidShield.moved when Showdown sends a raider's move. Shows the move's line ("Steve's Pikachu used Thunderbolt!")
     * in the raid's other battles when this battle isn't in a shared round; a shared round's log already reaches every battle
     * (forward). Max raids only: a Tera raider's log shows their own battle alone.
     */
    static void allyMoved(PokemonBattle battle, BattlePokemon user,
                          MoveInstruction move) {
        if (shared(battle) || move.getMove() == null) return;
        RaidInstance raid = raidOf(battle);
        if (raid == null || !SvRaidAccess.ours(raid) || !MaxRaids.isMax(raid)) return;
        Component line = null;
        int told = 0;
        boolean was = quiet;
        quiet = true;
        try {
            for (PokemonBattle other : SvRaidAccess.battles(raid)) {
                if (other == battle || other.getEnded()) continue;
                if (line == null) line = Component.translatable("cobblemon.battle.used_move", user.getName(), move.getMove().getDisplayName());
                other.broadcastChatMessage(line);
                told++;
            }
        } finally {
            quiet = was;
        }
        if (told > 0) RaidDenPlus.LOGGER.debug("\"{}\" shown in {} other battle log(s) of the raid", line.getString(), told);
    }

    /** Whether this battle is played as part of a shared raid battle now. */
    public static boolean shared(PokemonBattle battle) {
        return BATTLES.containsKey(battle);
    }

    /** How many shared rounds a raid has finished, or 0 for none or when it isn't a shared battle. */
    static int rounds(RaidInstance raid) {
        Shared s = RAIDS.get(raid);
        return s == null ? 0 : s.rounds;
    }

    private static String describe() {
        if (RAIDS.isEmpty()) return "No shared raid battles" + (solo ? " (solo test on)" : "") + (autoplay ? " (autoplay on)" : "");
        StringBuilder out = new StringBuilder();
        for (Shared s : RAIDS.values()) {
            Map<String, String[]> states = RaidShowdown.status(s.id);
            out.append(s.bossName).append(": round ").append(s.rounds + 1).append(s.stall > 0 ? " (waiting " + s.stall / 20 + " s)" : "").append(", ");
            for (Seat t : seats(s)) {
                String[] state = states.get(t.id);
                out.append(t.name).append('=').append(state == null ? "?" : state[1]).append(picked(t) ? " picked" : "").append(WAITING.contains(t.boss) ? " boss-waiting" : "").append("; ");
            }
            out.append('\n');
        }
        return out.toString().trim();
    }
}
