package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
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
import net.minecraft.core.UUIDUtil;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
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
 * Plays a Max raid with two or more raiders (helpers included) as one shared 4v1 battle. Raid Dens gives every raider their
 * own battle against the boss and shares only its HP and stat stages. This joins those battles so raiders wait for each
 * other and moves run in order. Tera raids are never shared, as in Scarlet and Violet. The Showdown side is RaidShowdown.
 * <ul>
 * <li>The boss doesn't choose when Showdown asks (RaidBossChoiceMixin). Once every raider has picked, it gets one attack
 *     for the round, aimed at a random raider as in Sword, and passes in the other battles. Spread moves hit everyone.</li>
 * <li>The round's actions run one at a time across all battles in Showdown's order. Each waits until every battle has
 *     finished showing the last one. A battle that needs a mid-round choice holds the others until it has it.</li>
 * <li>Each battle's log lines are copied to the others (RaidLogShareMixin) after ECHO_TICKS, unless they already showed
 *     there.</li>
 * <li>With every player knocked out, the helpers and the boss play rounds on, which bring the players' revival closer
 *     (MaxStorm.standIn).</li>
 * </ul>
 * A battle that ends leaves the pool on the next tick, and a revived raider's new one joins at the next round. With
 * one player left and no helpers, or after any Showdown error, the battles are released to run on their own
 * (RaidShowdown.release).
 * <p>A round that hasn't been decided after NET_TICKS is checked for battles that can't go on, which are restarted (net,
 * detach). Raiders still choosing are asked every MENU_TICKS whether they have their move menu, and only a lost one is sent
 * again, since a request sent to an open menu would leave it answering the old one.
 */
public final class RaidTurns {
    static final int SETTLE_TICKS = 8, ECHO_TICKS = 30, AUTOPLAY_TICKS = 30;
    /**
     * How long a round waits before stalled battles are looked for, and how often a raider still choosing is asked about
     * their menu.
     */
    static final int NET_TICKS = 200, MENU_TICKS = 600;
    static final double STATUS_SCORE = 0.3;
    private static final Map<RaidInstance, Shared> RAIDS = new LinkedHashMap<>();
    private static final Map<PokemonBattle, Shared> BATTLES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<AIBattleActor> WAITING = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));
    /** Raids whose shared battle was released. They are never shared again; their battles run on their own to the end. */
    private static final Set<Object> CLOSED = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean solo, autoplay, quiet;
    /** Dev command: makes a Max boss attack a player whenever one is up. */
    private static boolean aimPlayers;
    private static @Nullable UUID autoplayExcept;
    private static final Set<String> AUTOBATTLE = new HashSet<>();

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

    /** Server to client: asks a raider who is still choosing whether they have their move menu. */
    public record MenuAsk(UUID battle) implements CustomPacketPayload {
        public static final Type<MenuAsk> TYPE = new Type<>(RaidDenPlus.id("raid_menu_ask"));
        public static final StreamCodec<ByteBuf, MenuAsk> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, MenuAsk::battle, MenuAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: whether the menu is lost, and what is on screen or missing, for the log. */
    public record MenuTold(UUID battle, boolean lost, String what) implements CustomPacketPayload {
        public static final Type<MenuTold> TYPE = new Type<>(RaidDenPlus.id("raid_menu_told"));
        public static final StreamCodec<ByteBuf, MenuTold> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, MenuTold::battle,
                ByteBufCodecs.BOOL, MenuTold::lost, ByteBufCodecs.stringUtf8(128), MenuTold::what, MenuTold::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A raider in the shared battle. helper is null for a player. */
    private static final class Seat {
        final PokemonBattle battle;
        final BattleActor side;
        final @Nullable SvRaidHelperBattle helper;
        final AIBattleActor boss;
        final String name;
        final String id;

        Seat(PokemonBattle battle, BattleActor side, AIBattleActor boss) {
            this.battle = battle;
            this.side = side;
            this.helper = SvRaidHelperBattle.of(battle);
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
        /** Whether it was shown while the end of a round played. */
        final boolean ending;
        final Set<UUID> sentTo = new HashSet<>();
        boolean done;

        Line(PokemonBattle from, Component message, int at, boolean ending) {
            this.from = from;
            this.message = message;
            this.text = message.getString();
            this.at = at;
            this.ending = ending;
        }
    }

    private static final class Shared {
        /** Whether the finishing blow at 1 HP has been requested yet (only once). */
        boolean finishing;
        final RaidInstance raid;
        final String id;
        final String bossName;
        final Set<PokemonBattle> attached = Collections.newSetFromMap(new WeakHashMap<>());
        /** Battles taken out by detach, which never join again. */
        final Set<PokemonBattle> dropped = Collections.newSetFromMap(new WeakHashMap<>());
        final List<Line> heard = new ArrayList<>();
        final Map<UUID, Integer> waitShown = new HashMap<>();
        @Nullable UUID last;
        int ticks, idleTicks, rounds;
        /** Ticks the round has waited to be decided (the net); reset whenever anything plays or a round is decided. */
        int stall;
        /** Whether the end of the round is playing. */
        boolean ending;
        /** Whether every player was knocked out when this round was decided, leaving only helpers in it. */
        boolean stoodIn;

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
        PayloadTypeRegistry.playS2C().register(MenuAsk.TYPE, MenuAsk.CODEC);
        PayloadTypeRegistry.playC2S().register(MenuTold.TYPE, MenuTold.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MenuTold.TYPE, (payload, context) -> menuTold(context.player(), payload));
        String names = System.getProperty("raid_den_plus.raid.autobattle", "");
        for (String n : names.split(",")) if (!n.isBlank()) AUTOBATTLE.add(n.trim().toLowerCase(Locale.ROOT));
        if (!AUTOBATTLE.isEmpty()) RaidDenPlus.LOGGER.debug("The server picks for {} in raids", AUTOBATTLE);
        ServerTickEvents.END_SERVER_TICK.register(RaidTurns::tick);
        RaidBattleWatch.register();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RAIDS.clear();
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
                                .then(Commands.literal("aim")
                                        .then(Commands.literal("on").executes(c -> {
                                            aimPlayers = true;
                                            c.getSource().sendSuccess(() -> Component.literal("Max bosses attack players before helpers"), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("off").executes(c -> {
                                            aimPlayers = false;
                                            c.getSource().sendSuccess(() -> Component.literal("Max bosses attack anyone"), false);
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
        if (s == null || s.dropped.contains(battle)) return false;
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

    private static @Nullable Shared shared(RaidInstance raid) {
        Shared s = RAIDS.get(raid);
        if (s != null) return s;
        if (CLOSED.contains(raid) || !SvRaidAccess.ours(raid) || SvRaidAccess.finished(raid)) return null;
        int players = SvRaidAccess.players(raid).size();
        if (players < 2 && !solo && !SvRaidHelpers.in(raid)) return null;
        if (!RaidShowdown.available()) return null;
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return null;
        // Max raids only: a Tera raid's battles stay each raider's own, so nobody's turn or Terastallisation waits for the others
        if (!MaxRaids.isMax(raid)) return null;
        s = new Shared(raid, boss.getPokemon().getUuid().toString(), boss.getPokemon().getSpecies().getName());
        RAIDS.put(raid, s);
        RaidDenPlus.LOGGER.debug("{}: a shared battle for {} player(s){}, Max raid", s.bossName, players, SvRaidHelpers.in(raid) ? " and their helpers" : "");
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

    /**
     * Gives a battle log line a readable text when its key has no translation. Raid Dens builds some keys of its own for a
     * raid boss: shared weather and conditions end in "run" where Cobblemon's end in "start", and damage and healing are
     * named by their cause, which only some have a line for. The primal weathers have no Cobblemon text at all, so they use
     * this mod's. Other lines are returned unchanged.
     */
    public static Component worded(Component line) {
        if (!(line.getContents() instanceof TranslatableContents t) || !t.getKey().startsWith(BATTLE_LINE)) return line;
        String key = t.getKey();
        if (key.startsWith(BATTLE_LINE + "weather.") && key.endsWith(".run")) key = key.substring(0, key.length() - "run".length()) + "start";
        else if (key.startsWith(BATTLE_LINE + "run.")) key = BATTLE_LINE + "start." + key.substring((BATTLE_LINE + "run.").length());
        key = known(key);
        if (key.equals(t.getKey())) return line;
        MutableComponent out = Component.translatable(key, t.getArgs()).setStyle(line.getStyle());
        line.getSiblings().forEach(out::append);
        return out;
    }

    private static final String BATTLE_LINE = "cobblemon.battle.";

    /** This key, or its closest equivalent that has a translation. Fabric loads every mod's English text on the server. */
    private static String known(String key) {
        Language words = Language.getInstance();
        if (words.has(key) || !words.has(BATTLE_LINE + "damage.generic")) return key;
        String instead = key.startsWith(BATTLE_LINE + "damage.") ? BATTLE_LINE + "damage.generic"
                : key.startsWith(BATTLE_LINE + "heal.") ? BATTLE_LINE + "heal.generic"
                : "raid_den_plus.battle." + key.substring(BATTLE_LINE.length());
        return words.has(instead) ? instead : key;
    }

    /** Queues a line this battle showed so it is shown in the raid's other battles too. */
    public static void forward(PokemonBattle battle, Component message) {
        if (quiet || BATTLES.isEmpty() || battle.getTurn() < 1) return;
        // each battle shows its own "Turn N" (a revived raider's new battle counts from 1)
        if (message.getContents() instanceof TranslatableContents t && t.getKey().startsWith("cobblemon.battle.turn")) return;
        Shared s = BATTLES.get(battle);
        if (s == null) return;
        Component lost = SvRaidHelperBattle.lost(battle, message);
        s.heard.add(new Line(battle, lost != null ? lost : message, s.ticks, s.ending));
    }

    private static void echo(Shared s, List<Seat> seats) {
        if (s.heard.isEmpty()) return;
        boolean was = quiet;
        quiet = true;
        try {
            for (Line line : s.heard) {
                if (line.done || s.ticks - line.at < ECHO_TICKS || line.ending && s.ending && s.idleTicks == 0) continue;
                line.done = true;
                for (Seat t : seats) {
                    if (t.battle == line.from || t.helper != null || echoed(s, t, line)) continue;
                    t.side.sendMessage(line.message);
                    line.sentTo.add(t.side.getUuid());
                }
            }
        } finally {
            quiet = was;
        }
        s.heard.removeIf(line -> line.done && s.ticks - line.at > 2 * ECHO_TICKS && !(line.ending && s.ending));
    }

    private static boolean echoed(Shared s, Seat t, Line line) {
        for (Line other : s.heard) {
            if (other == line || !other.text.equals(line.text) || Math.abs(other.at - line.at) > ECHO_TICKS && !(line.ending && other.ending)) continue;
            if (other.from == t.battle || other.sentTo.contains(t.side.getUuid())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the round

    private static void tick(MinecraftServer server) {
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
        if (SvRaidAccess.players(s.raid).size() < 2 && !solo && !SvRaidHelpers.in(s.raid)) {
            close(s, "one player left, with no helpers");
            return;
        }
        dropEnded(s);
        List<Seat> seats = seats(s);
        for (Seat t : seats) if (t.helper != null) t.helper.mend();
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
                case "wait" -> {
                    choosing = true;
                    if (t.helper != null && s.idleTicks > SvRaidHelperBattle.SILENT) {
                        detach(s, t, "a choice in mid-turn that a helper doesn't make");
                        return;
                    }
                }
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
                if (t.side instanceof PlayerBattleActor p && SvRaidWin.finishAtOne(p.getEntity(), t.battle)) {
                    s.finishing = true;
                    return;
                }
            }
            // every player is knocked out, so any of them will do
            for (ServerPlayer player : SvRaidAccess.players(s.raid)) {
                if (SvRaidWin.finishAtOne(player, seats.getFirst().battle)) {
                    s.finishing = true;
                    return;
                }
            }
            return;
        }
        if (choosing) return;
        if (held) {
            String step = RaidShowdown.step(s.id);
            s.idleTicks = 0;
            s.ending = step.contains(":residual");
            RaidDenPlus.LOGGER.debug("{}: round {} step {} (boss {}/{} HP; {} s after the last action played out)", s.bossName, s.rounds + 1, step,
                    Math.round(SvRaidAccess.health(s.raid)), Math.round(SvRaidAccess.maxHealth(s.raid)), settle / 20f);
            return;
        }
        if (done) {
            if (s.stoodIn) MaxStorm.standIn(s.raid, "a round with every player knocked out");
            else MaxChance.roundOver(s.raid);
            int ended = RaidShowdown.finish(s.id);
            s.ending = false;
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
        if (SvRaidHelpers.joining(s.raid)) return;   // a helper is on the way in, at the start or after a faint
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

    /**
     * Checks a round that has waited NET_TICKS to be decided. Battles that can't go on are restarted without holding up the
     * others, and raiders still choosing are asked about their menu every MENU_TICKS.
     */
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
            if (t.helper != null) {
                // without a request it can never move
                if (!t.helper.side.asked()) detach(s, t, "a helper with no request to pick from");
                continue;
            }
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
                for (ServerPlayer player : t.battle.getPlayers()) {
                    if (ServerPlayNetworking.canSend(player, MenuAsk.TYPE)) ServerPlayNetworking.send(player, new MenuAsk(t.battle.getBattleId()));
                }
                RaidDenPlus.LOGGER.debug("{}: round {}: {} still choosing after {} s, checking their menu", s.bossName, s.rounds + 1,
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

    /** Handles a raider's answer about their menu. Only a lost menu is sent again. */
    private static void menuTold(ServerPlayer player, MenuTold told) {
        String who = player.getName().getString();
        if (!told.lost()) {
            RaidDenPlus.LOGGER.debug("{}'s move menu is open: {}", who, told.what());
            return;
        }
        PokemonBattle battle = BattleRegistry.getBattle(told.battle());
        BattleActor actor = battle == null || battle.getEnded() || raidOf(battle) == null ? null : battle.getActor(player);
        if (actor == null || !actor.getMustChoose() || actor.getRequest() == null) {
            RaidDenPlus.LOGGER.debug("{}'s move menu is lost ({}), but their battle isn't asking for a move", who, told.what());
            return;
        }
        actor.sendUpdate(new BattleQueueRequestPacket(actor.getRequest()));
        actor.sendUpdate(new BattleMakeChoicePacket());
        RaidDenPlus.LOGGER.debug("{}'s move menu is lost ({}): sent again", who, told.what());
    }

    // ------------------------------------------------------------------ picks, for the log (RaidPickReceivedMixin)

    /** Whether the battle was asking for a choice when the pick being read arrived. */
    private static boolean asking;

    public static void received(ServerPlayer player, UUID id, List<ShowdownActionResponse> picks) {
        asking = false;
        if (SvRaidAccess.raidOf(player) == null) return;
        PokemonBattle battle = BattleRegistry.getBattle(id);
        BattleActor actor = battle == null ? null : battle.getActor(player);
        asking = actor != null && actor.getMustChoose();
        String who = player.getName().getString(), in = id.toString().substring(0, 8);
        List<String> what = picks.stream().map(RaidTurns::said).toList();
        if (asking) {
            RaidDenPlus.LOGGER.debug("{}'s pick received in battle {}, turn {}: {}", who, in, battle.getTurn(), what);
            return;
        }
        PokemonBattle now = BattleRegistry.getBattleByParticipatingPlayer(player);
        RaidDenPlus.LOGGER.debug("{}'s pick refused in battle {}: {} ({})", who, in, what, battle == null ? "no such battle; theirs is "
                + (now == null ? "none" : now.getBattleId().toString().substring(0, 8)) : actor == null ? "they aren't in it" : "it isn't asking them");
    }

    public static void answered(ServerPlayer player, UUID id) {
        if (!asking) return;
        asking = false;
        PokemonBattle battle = BattleRegistry.getBattle(id);
        BattleActor actor = battle == null ? null : battle.getActor(player);
        if (actor == null) return;
        RaidDenPlus.LOGGER.debug("{}'s pick {}", player.getName().getString(), actor.getMustChoose() ? "refused: not a choice they have; they are asked again"
                : actor.getResponses().isEmpty() ? "taken and sent" : "taken");
    }

    static String said(@Nullable ShowdownActionResponse pick) {
        if (pick == null) return "nothing";
        if (pick instanceof MoveActionResponse move) return move.getMoveName() + (move.getTargetPnx() == null ? "" : " at " + move.getTargetPnx())
                + (move.getGimmickID() == null ? "" : " with " + move.getGimmickID());
        return pick.getClass().getSimpleName();
    }

    /**
     * Takes a battle that can't go on out of the shared battle. It restarts and joins a later round
     * (RaidBattleWatch.startOver).
     */
    private static void detach(Shared s, Seat t, String why) {
        s.attached.remove(t.battle);
        s.dropped.add(t.battle);
        BATTLES.remove(t.battle);
        WAITING.remove(t.boss);
        RaidShowdown.detach(t.id);
        s.waitShown.remove(t.side.getUuid());
        for (ServerPlayer player : t.battle.getPlayers()) {
            if (ServerPlayNetworking.canSend(player, Wait.TYPE)) ServerPlayNetworking.send(player, new Wait(Wait.NONE));
        }
        s.stall = 0;
        RaidDenPlus.LOGGER.warn("Raid {}: round {}: {}'s battle left the shared battle ({}), {} remaining", s.bossName, s.rounds + 1, t.name, why,
                s.attached.size());
        RaidBattleWatch.startOver(s.raid, t.battle, why);
    }

    /** The raid's battles in the shared battle that are still running, leaving out any whose player or boss can't be found. */
    private static List<Seat> seats(Shared s) {
        List<Seat> out = new ArrayList<>();
        for (PokemonBattle battle : SvRaidAccess.battles(s.raid)) {
            if (battle.getEnded() || !s.attached.contains(battle)) continue;
            BattleActor side = null;
            AIBattleActor boss = null;
            for (BattleActor a : battle.getSide1().getActors()) if (a instanceof PlayerBattleActor || a instanceof SvRaidHelperActor) side = a;
            for (BattleActor a : battle.getSide2().getActors()) if (a instanceof AIBattleActor b) boss = b;
            if (side != null && boss != null) out.add(new Seat(battle, side, boss));
        }
        return out;
    }

    private static String seatName(PokemonBattle battle) {
        if (!battle.getPlayers().isEmpty()) return battle.getPlayers().getFirst().getName().getString();
        SvRaidHelperBattle helper = SvRaidHelperBattle.of(battle);
        return helper != null ? helper.side.getName().getString() : battle.getBattleId().toString().substring(0, 8);
    }

    private static boolean busy(Seat t) {
        return !t.battle.getDispatches().isEmpty() || !t.battle.getDispatchResult().canProceed();
    }

    private static boolean picked(Seat t) {
        if (t.battle.getEnded()) return false;
        return t.helper != null ? t.helper.side.picked() : !t.side.getMustChoose() && !t.side.getResponses().isEmpty();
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
            List<Seat> aimed = movers.stream().filter(t -> aimPlayers && t.helper == null).toList();
            if (aimed.isEmpty()) aimed = movers;
            best = aimed.get(ThreadLocalRandom.current().nextInt(aimed.size()));
            bestPlan = plans.get(best);
        }
        s.stoodIn = seats.stream().allMatch(t -> t.helper != null);
        if (best != null && bestPlan instanceof MoveActionResponse move && seats.size() > 1 && spread(move.getMoveName())) {
            Map<Seat, ShowdownActionResponse> uses = new LinkedHashMap<>();
            List<String> missed = new ArrayList<>();
            for (Seat t : seats) {
                ShowdownActionResponse use = t == best ? bestPlan : use(t, move.getMoveName());
                if (use != null) uses.put(t, use);
                else missed.add(t.name);
            }
            RaidShowdown.together(s.id, uses.size() > 1);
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
        if (t.helper != null) t.helper.go();
    }

    private static void autoplay(Shared s, List<Seat> seats) {
        if (s.idleTicks < AUTOPLAY_TICKS || !autoplay && AUTOBATTLE.isEmpty()) return;
        for (Seat t : seats) {
            if (t.helper != null || !t.side.getMustChoose() || t.side.getUuid().equals(autoplayExcept)) continue;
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
            SvRaidHelperBattle helper = SvRaidHelperBattle.of(battle);
            if (helper != null) helper.mend();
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
     * Called when Showdown sends a raider's or helper's move (SvRaidShield.moved). In a Max raid outside a shared round,
     * shows the move's line in the raid's other battles. A shared round's log already reaches every battle.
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
        if (told > 0) RaidDenPlus.LOGGER.debug("Showed \"{}\" in {} other raid battle log(s)", line.getString(), told);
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
