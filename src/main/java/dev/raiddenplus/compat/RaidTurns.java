package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.ai.StrongBattleAI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMakeChoicePacket;
import com.cobblemon.mod.common.net.messages.client.battle.BattleQueueRequestPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.util.IRaidBattle;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.megafight.MegaRaids;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

// Everyone in a raid has their own battle and this keeps them all on the same turn
public final class RaidTurns {
    private static final int SETTLE_TICKS = 8;
    private static final int AUTOPLAY_TICKS = 30;
    private static final int STALL_TICKS = 200;
    private static final int MENU_CHECK_TICKS = 600;
    static final String BATTLE_LINE = "cobblemon.battle.";
    static final String TURN_LINE = BATTLE_LINE + "turn";
    private static final Map<RaidInstance, SharedRaid> RAIDS = new LinkedHashMap<>();
    static final Map<PokemonBattle, SharedRaid> BATTLES = Collections.synchronizedMap(new WeakHashMap<>());
    static final Set<AIBattleActor> HELD_BOSSES = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));
    private static final Set<Object> CLOSED_RAIDS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final List<String> AUTOPLAY_NAMES = List.of(System.getProperty("raid_den_plus.raid.autobattle", "").trim()
            .toLowerCase(Locale.ROOT).split("\\s*,\\s*"));
    private static boolean shareSoloRaids;
    private static boolean autoplayEveryone;
    private static @Nullable UUID autoplayExcept;

    public record Wait(int state) implements CustomPacketPayload {
        public static final int NONE = 0;
        public static final int PICKS = 1;
        public static final Type<Wait> TYPE = new Type<>(RaidDenPlus.id("raid_turn_wait"));
        public static final StreamCodec<ByteBuf, Wait> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Wait::state,
                Wait::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MenuCheck(UUID battle) implements CustomPacketPayload {
        public static final Type<MenuCheck> TYPE = new Type<>(RaidDenPlus.id("raid_menu_ask"));
        public static final StreamCodec<ByteBuf, MenuCheck> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, MenuCheck::battle,
                MenuCheck::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MenuAnswer(UUID battle, boolean menuLost, String details) implements CustomPacketPayload {
        public static final Type<MenuAnswer> TYPE = new Type<>(RaidDenPlus.id("raid_menu_told"));
        public static final StreamCodec<ByteBuf, MenuAnswer> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, MenuAnswer::battle,
                ByteBufCodecs.BOOL, MenuAnswer::menuLost,
                ByteBufCodecs.stringUtf8(128), MenuAnswer::details,
                MenuAnswer::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    record Seat(PokemonBattle battle, BattleActor raider, AIBattleActor boss, @Nullable SvRaidHelperBattle helper, String name,
            String battleId) {
        Seat(PokemonBattle battle, BattleActor raider, AIBattleActor boss) {
            this(battle, raider, boss, SvRaidHelperBattle.getHelperBattle(battle),
                    (battle.getPlayers().isEmpty() ? raider.getName() : battle.getPlayers().getFirst().getName()).getString(),
                    battle.getBattleId().toString());
        }
    }

    static final class Line {
        final PokemonBattle source;
        final Component message;
        final String text;
        final int heardAt;
        final boolean endOfRound;
        final Set<UUID> sentTo = new HashSet<>();
        boolean sent;

        Line(PokemonBattle source, Component message, SharedRaid shared) {
            this.source = source;
            this.message = message;
            text = message.getString();
            heardAt = shared.ticks;
            endOfRound = shared.endOfRound;
        }
    }

    static final class SharedRaid {
        final RaidInstance raid;
        final String poolId;
        final String bossName;
        final Object showdown = RaidShowdown.getHook(); // If this changes then Showdown restarted and lost everything
        final Set<PokemonBattle> attached = Collections.newSetFromMap(new WeakHashMap<>());
        final Set<PokemonBattle> dropped = Collections.newSetFromMap(new WeakHashMap<>());
        final List<Line> lines = new ArrayList<>();
        final Map<UUID, Integer> shownWaits = new HashMap<>();
        int ticks;
        int idleTicks;
        int roundsPlayed;
        int stalledTicks;
        boolean playing;
        boolean bossMoved;
        boolean endOfRound;
        boolean helpersOnly;
        boolean finishing;

        SharedRaid(RaidInstance raid, Pokemon boss) {
            this.raid = raid;
            poolId = boss.getUuid().toString();
            bossName = boss.getSpecies().getName();
        }
    }

    public static void register() {
        Packets.registerToClient(Wait.TYPE, Wait.CODEC);
        Packets.registerToClient(MenuCheck.TYPE, MenuCheck.CODEC);
        Packets.registerToServer(MenuAnswer.TYPE, MenuAnswer.CODEC, (payload, player) -> onMenuAnswer(player, payload));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        RaidBattleWatch.register();
        BossSize.register();
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RAIDS.clear();
            CLOSED_RAIDS.clear();
            BATTLES.clear();
            HELD_BOSSES.clear();
        });

        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("raidturns").executes(context -> {
            context.getSource().sendSuccess(() -> Component.literal(describeRaids()), false);
            return 1;
        })
                .then(createToggle("solo", (source, enabled) -> shareSoloRaids = enabled,
                        "Raids of one player are shared battles too (from the boss's next choice)", "Raids of one player run as before"))
                .then(createToggle("aim", (source, enabled) -> BossChoices.preferPlayers = enabled,
                "Max bosses attack players before helpers",
                "Max bosses attack anyone"))
                .then(createToggle("autoplay", (source, enabled) -> {
                    autoplayEveryone = enabled;
                    if (enabled && source.getPlayer() != null) autoplayExcept = source.getPlayer().getUUID();
                    else autoplayExcept = null;
                }, "The server picks for every other raider", "Raiders pick for themselves"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createToggle(String name, BiConsumer<CommandSourceStack, Boolean> setter,
            String onMessage, String offMessage) {
        LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal(name);
        for (boolean enabled : new boolean[]{true, false}) {
            command.then(Commands.literal(enabled ? "on" : "off").executes(context -> {
                setter.accept(context.getSource(), enabled);
                context.getSource().sendSuccess(() -> Component.literal(enabled ? onMessage : offMessage), false);
                return 1;
            }));
        }
        return command;
    }

    public static boolean holdBossChoice(AIBattleActor actor) {
        if (!(actor instanceof PokemonBattleActor)) return false;

        PokemonBattle battle;
        try {
            battle = actor.getBattle();
        } catch (RuntimeException e) {
            return false;
        }

        if (battle == null || battle.getEnded() || battle.getSide2().getActors().length == 0 || battle.getSide2().getActors()[0] != actor) {
            return false;
        }
        RaidInstance raid = getRaid(battle);
        SharedRaid shared = raid == null ? null : getOrCreateShared(raid);
        if (shared == null || shared.dropped.contains(battle)) return false;
        if (!shared.attached.contains(battle)) {
            if (!RaidShowdown.attach(battle.getBattleId().toString(), shared.poolId)) {
                RaidDenPlus.LOGGER.warn("Raid {}: couldn't hold a battle ({}), so it runs on its own", shared.bossName,
                        battle.getBattleId());
                return false;
            }
            shared.attached.add(battle);
            BATTLES.put(battle, shared);
        }
        HELD_BOSSES.add(actor);
        return true;
    }

    public static boolean takesTurns(RaidInstance raid) {
        return MegaRaids.hasNormalBattles(raid) || MaxRaids.isMax(raid);
    }

    private static @Nullable SharedRaid getOrCreateShared(RaidInstance raid) {
        SharedRaid shared = RAIDS.get(raid);
        if (shared != null) return shared;
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null || CLOSED_RAIDS.contains(raid) || SvRaidAccess.isFinished(raid) || isAlone(raid) || !takesTurns(raid)
                || !RaidShowdown.isAvailable()) {
            return null;
        }
        shared = new SharedRaid(raid, boss.getPokemon());
        RAIDS.put(raid, shared);
        return shared;
    }

    private static boolean isAlone(RaidInstance raid) {
        return SvRaidAccess.getPlayers(raid).size() < 2 && !shareSoloRaids && !SvRaidHelpers.hasHelpers(raid);
    }

    public static @Nullable RaidInstance getRaid(PokemonBattle battle) {
        RaidSession session = ((IRaidBattle) battle).crd_getRaidSession();
        if (StandardDens.isStandard(session)) return null;
        RaidInstance raid = session == null ? null : session.getActive();
        if (raid != null) return raid;
        return SvRaidAccess.getRaids().stream().filter(candidate -> candidate.getBattles().contains(battle)).findFirst().orElse(null);
    }

    public static boolean shouldHide(PokemonBattle battle, Component line) {
        if (!(line.getContents() instanceof TranslatableContents contents) || !contents.getKey().equals(TURN_LINE)) return false;
        RaidInstance raid = RaidKnockouts.getKnockoutRaid(battle);
        return raid != null && !takesTurns(raid);
    }

    private static void tick() {
        for (SharedRaid shared : List.copyOf(RAIDS.values())) {
            try {
                tickRaid(shared);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Raid {}: the shared round failed, so its battles run on their own", shared.bossName, e);
                close(shared);
            }
        }
    }

    private static void tickRaid(SharedRaid shared) {
        shared.ticks++;
        if (!SvRaidAccess.isActive(shared.raid) || RaidShowdown.getHook() != shared.showdown || isAlone(shared.raid)) {
            close(shared);
            return;
        }

        for (PokemonBattle battle : new ArrayList<>(shared.attached)) {
            if (!battle.getEnded()) continue;
            shared.attached.remove(battle);
            BATTLES.remove(battle);
            RaidShowdown.detach(battle.getBattleId().toString());
        }

        List<Seat> seats = getSeats(shared);
        for (Seat seat : seats) if (seat.helper != null) seat.helper.restoreRequests();
        boolean idle = seats.stream().noneMatch(seat -> isBusy(seat.battle));
        if (idle) shared.idleTicks++;
        else shared.idleTicks = 0;
        autoplayRaiders(shared, seats);
        Map<String, String> states = RaidShowdown.getStates(shared.poolId);
        boolean held = false;
        boolean choosing = false;
        boolean done = false;
        for (Seat seat : seats) {
            switch (states.getOrDefault(seat.battleId, "")) {
                case "error" -> {
                    RaidDenPlus.LOGGER.error("Raid {}: Showdown error in {}'s battle: {}", shared.bossName, seat.name,
                            RaidShowdown.takeError(seat.battleId));
                    close(shared);
                    return;
                }
                case "held" -> held = true;
                case "wait" -> {
                    choosing = true;
                    if (seat.helper != null && shared.idleTicks > SvRaidHelperBattle.MAX_SILENT_TICKS) {
                        detach(shared, seat, "a choice in mid-turn that a helper doesn't make");
                        return;
                    }
                }
                case "done" -> done = true;
            }
        }

        boolean moving = !idle || held || choosing || done;
        updateWaitMessages(shared, seats, moving);
        RaidMessages.echoLines(shared, seats);
        if (moving) shared.stalledTicks = 0;
        float health = SvRaidAccess.getHealth(shared.raid);
        if (shared.playing && seats.isEmpty() && health > 0) endRound(shared);
        if (seats.isEmpty() || shared.idleTicks < (takesTurns(shared.raid) ? MaxPace.GAP_TICKS : SETTLE_TICKS) || health <= 0) return;
        // Shared battles can leave the boss on 1 HP, which counts as beaten
        if (health <= 1.5f && !shared.finishing) {
            shared.finishing = seats.stream().anyMatch(seat -> seat.raider instanceof PlayerBattleActor actor
                    && SvRaidWin.tryFinishBoss(shared.raid, actor.getEntity(), seat.battle))
                    || SvRaidAccess.getPlayers(shared.raid).stream()
                    .anyMatch(player -> SvRaidWin.tryFinishBoss(shared.raid, player, seats.getFirst().battle));
            return;
        }

        if (choosing) return;
        if (held) {
            shared.idleTicks = 0;
            if (shared.bossMoved && RaidMaxCheer.faintMarkedRaiders(shared.raid)) return;
            String step = RaidShowdown.step(shared.poolId);
            shared.endOfRound = step.contains(":residual");
            if (step.contains(":move:") && step.contains(":boss")) shared.bossMoved = true;
            return;
        }

        if (done) {
            if (!shared.helpersOnly) MaxChance.onRoundOver(shared.raid);
            RaidShowdown.finish(shared.poolId);
            shared.idleTicks = 0;
            endRound(shared);
            return;
        }

        Set<UUID> seated = seats.stream().map(seat -> seat.raider.getUuid()).collect(Collectors.toSet());
        if (SvRaidTimer.updateRejoining(shared.raid, seated) || SvRaidHelpers.isAnyoneJoining(shared.raid)) return;
        if (RaidMaxCheer.holdTurn(shared.raid, shared.poolId, seats.stream().map(seat -> seat.raider).toList(), isEveryoneReady(seats))) {
            shared.stalledTicks = 0;
        } else if (BossChoices.chooseBossMoves(shared, seats)) {
            shared.playing = true;
            shared.bossMoved = false;
            shared.stalledTicks = 0;
        } else if (++shared.stalledTicks >= STALL_TICKS) unstick(shared, seats, states);
    }

    private static void endRound(SharedRaid shared) {
        shared.playing = shared.endOfRound = shared.bossMoved = false;
        shared.roundsPlayed++;
        if (takesTurns(shared.raid)) MaxStorm.onRoundEnd(shared.raid);
        Component line = Component.translatable(TURN_LINE, MaxStorm.getTurnsPassed(shared.raid) + 1).withStyle(ChatFormatting.AQUA);
        for (RaidKnockouts.KnockedOutRaider down : RaidKnockouts.getKnockedOut(shared.raid)) {
            if (down.getPlayer() != null && SvRaidTimer.missesTurn(down.getPlayer())) RaidKnockouts.sendLine(down, line);
        }
    }

    private static void unstick(SharedRaid shared, List<Seat> seats, Map<String, String> states) {
        boolean allPicked = true;
        for (Seat seat : seats) {
            if (!states.isEmpty() && !states.containsKey(seat.battleId)) {
                detach(shared, seat, "not in Showdown's shared pool any more");
                continue;
            }
            if (hasPicked(seat)) continue;
            allPicked = false;
            if (seat.helper != null) {
                if (!seat.helper.actor.hasRequest()) detach(shared, seat, "a helper with no request to pick from");
                continue;
            }
            ShowdownActionRequest request = seat.raider.getRequest();
            if (!seat.raider.getMustChoose() && seat.raider.getResponses().isEmpty()) {
                if (request == null || request.getWait()) {
                    detach(shared, seat, "no request to pick from (" + (request == null ? "none" : "a wait") + ")");
                    continue;
                }
                seat.raider.setMustChoose(true);
                askAgain(seat.raider);
                RaidDenPlus.LOGGER.warn("Raid {}: round {}: {} had no choice asked of them after {} s, so they were asked again",
                        shared.bossName, shared.roundsPlayed + 1, seat.name, shared.stalledTicks / 20);
            } else if (seat.raider.getMustChoose() && request != null && shared.stalledTicks % MENU_CHECK_TICKS == 0) {
                for (ServerPlayer player : seat.battle.getPlayers()) Packets.send(player, new MenuCheck(seat.battle.getBattleId()));
            }
        }

        if (!allPicked) return;

        for (Seat seat : seats) {
            if (seat.battle.getEnded() || !shared.attached.contains(seat.battle) || isBossReady(seat)) continue;
            if (seat.boss.getMustChoose() && isBossAsked(seat)) {
                HELD_BOSSES.add(seat.boss);
                RaidDenPlus.LOGGER.warn("Raid {}: round {}: every raider picked {} s ago but {}'s boss wasn't held, so it is held again",
                        shared.bossName, shared.roundsPlayed + 1, shared.stalledTicks / 20, seat.name);
            } else {
                detach(shared, seat, "every raider picked " + shared.stalledTicks / 20 + " s ago but its boss has no choice to make");
            }
        }
    }

    private static void onMenuAnswer(ServerPlayer player, MenuAnswer answer) {
        PokemonBattle battle = null;
        if (answer.menuLost()) battle = BattleRegistry.getBattle(answer.battle());
        BattleActor actor;
        if (battle == null || battle.getEnded() || getRaid(battle) == null) actor = null;
        else actor = battle.getActor(player);
        if (actor != null && actor.getMustChoose() && actor.getRequest() != null) askAgain(actor);
    }

    private static void askAgain(BattleActor actor) {
        actor.sendUpdate(new BattleQueueRequestPacket(actor.getRequest()));
        actor.sendUpdate(new BattleMakeChoicePacket());
    }

    private static void detach(SharedRaid shared, Seat seat, String reason) {
        shared.attached.remove(seat.battle);
        shared.dropped.add(seat.battle);
        BATTLES.remove(seat.battle);
        HELD_BOSSES.remove(seat.boss);
        RaidShowdown.detach(seat.battleId);
        shared.shownWaits.remove(seat.raider.getUuid());
        for (ServerPlayer player : seat.battle.getPlayers()) Packets.send(player, new Wait(Wait.NONE));
        shared.stalledTicks = 0;
        RaidDenPlus.LOGGER.warn("Raid {}: round {}: {}'s battle left the shared battle ({}), {} remaining", shared.bossName,
                shared.roundsPlayed + 1, seat.name, reason, shared.attached.size());
        RaidBattleWatch.restartBattle(shared.raid, seat.battle, reason);
    }

    private static List<Seat> getSeats(SharedRaid shared) {
        List<Seat> seats = new ArrayList<>();
        for (PokemonBattle battle : DuelBattles.getLiveBattles(shared.raid)) {
            if (!shared.attached.contains(battle)) continue;
            BattleActor raider = null;
            AIBattleActor boss = null;
            for (BattleActor actor : battle.getSide1().getActors()) {
                if (actor instanceof PlayerBattleActor || actor instanceof SvRaidHelperActor) raider = actor;
            }
            for (BattleActor actor : battle.getSide2().getActors()) if (actor instanceof AIBattleActor bossActor) boss = bossActor;
            if (raider != null && boss != null) seats.add(new Seat(battle, raider, boss));
        }
        return seats;
    }

    static boolean isBusy(PokemonBattle battle) {
        return !battle.getDispatches().isEmpty() || !battle.getDispatchResult().canProceed();
    }

    private static boolean hasPicked(Seat seat) {
        if (seat.battle.getEnded()) return false;
        if (seat.helper != null) return seat.helper.actor.hasPicked();
        return !seat.raider.getMustChoose() && !seat.raider.getResponses().isEmpty();
    }

    private static boolean isBossReady(Seat seat) {
        return HELD_BOSSES.contains(seat.boss) && isBossAsked(seat);
    }

    private static boolean isBossAsked(Seat seat) {
        ShowdownActionRequest request = seat.boss.getRequest();
        return request != null && !request.getWait() && request.getActive() != null && !request.getActive().isEmpty()
                && !seat.boss.getActivePokemon().isEmpty() && !request.getForceSwitch().contains(true);
    }

    private static void updateWaitMessages(SharedRaid shared, List<Seat> seats, boolean playing) {
        for (Seat seat : seats) {
            boolean choosing = seats.stream().anyMatch(other -> other != seat && !hasPicked(other))
                    || RaidMaxCheer.isAnyoneChoosing(shared.raid);
            int state = Wait.NONE;
            if (!playing && hasPicked(seat) && choosing) state = Wait.PICKS;
            if (shared.shownWaits.getOrDefault(seat.raider.getUuid(), Wait.NONE) == state) continue;
            ServerPlayer player = seat.battle.getPlayers().isEmpty() ? null : seat.battle.getPlayers().getFirst();
            if (player == null || !Packets.canSend(player, Wait.TYPE)) continue;
            PacketDistributor.sendToPlayer(player, new Wait(state));
            shared.shownWaits.put(seat.raider.getUuid(), state);
        }
    }

    static boolean isEveryoneReady(List<Seat> seats) {
        return !seats.isEmpty() && seats.stream().allMatch(seat -> isBossReady(seat) && hasPicked(seat));
    }

    static boolean isAutoplayed(ServerPlayer player) {
        return autoplayEveryone && !player.getUUID().equals(autoplayExcept)
                || AUTOPLAY_NAMES.contains(player.getName().getString().toLowerCase(Locale.ROOT));
    }

    private static void autoplayRaiders(SharedRaid shared, List<Seat> seats) {
        if (shared.idleTicks < AUTOPLAY_TICKS) return;

        for (Seat seat : seats) {
            if (seat.helper != null || !seat.raider.getMustChoose() || seat.raider.getUuid().equals(autoplayExcept)
                    || !autoplayEveryone && !AUTOPLAY_NAMES.contains(seat.name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            ShowdownActionRequest request = seat.raider.getRequest();
            if (request == null) continue;
            StrongBattleAI ai = new StrongBattleAI(3);
            try {
                seat.raider.setActionResponses(request.iterate(seat.raider.getActivePokemon(), (active, moveset, forceSwitch) -> {
                    ShowdownActionResponse response = ai.choose(active, seat.battle, seat.raider.getSide(), moveset, forceSwitch);
                    if (forceSwitch && response instanceof PassActionResponse) return new DefaultActionResponse();
                    if (response instanceof MoveActionResponse move && move.getGimmickID() != null) {
                        return new MoveActionResponse(move.getMoveName(), move.getTargetPnx(), null);
                    }
                    return response;
                }));
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Autoplay couldn't pick for {}", seat.name, e);
            }
        }
    }

    private static void close(SharedRaid shared) {
        RAIDS.remove(shared.raid);
        CLOSED_RAIDS.add(shared.raid);
        RaidMaxCheer.endCheering(shared.raid, "");
        RaidShowdown.release(shared.poolId);
        for (PokemonBattle battle : shared.attached) {
            BATTLES.remove(battle);
            if (battle.getEnded()) continue;
            SvRaidHelperBattle helper = SvRaidHelperBattle.getHelperBattle(battle);
            if (helper != null) helper.restoreRequests();
            for (BattleActor actor : battle.getSide2().getActors()) {
                if (!(actor instanceof AIBattleActor boss) || !HELD_BOSSES.remove(boss)) continue;
                try {
                    boss.onChoiceRequested();
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("A held raid boss couldn't choose on its own", e);
                }
            }
            for (ServerPlayer player : battle.getPlayers()) Packets.send(player, new Wait(Wait.NONE));
        }
    }

    public static boolean isShared(PokemonBattle battle) { return BATTLES.containsKey(battle); }
    static boolean isSharing(RaidInstance raid) { return RAIDS.containsKey(raid); }
    static boolean isPlaying(RaidInstance raid) { return isSharing(raid) && RAIDS.get(raid).playing; }

    static int getRoundsPlayed(RaidInstance raid) {
        if (isSharing(raid)) return RAIDS.get(raid).roundsPlayed;
        return 0;
    }

    private static String describeRaids() {
        if (RAIDS.isEmpty()) {
            String soloNote = shareSoloRaids ? " (solo test on)" : "";
            String autoplayNote = autoplayEveryone ? " (autoplay on)" : "";
            return "No shared raid battles" + soloNote + autoplayNote;
        }

        StringBuilder text = new StringBuilder();
        for (SharedRaid shared : RAIDS.values()) {
            Map<String, String> states = RaidShowdown.getStates(shared.poolId);
            text.append(shared.bossName + ": round "
                    + (shared.roundsPlayed + 1) + (shared.stalledTicks > 0 ? " (waiting " + shared.stalledTicks / 20 + " s)" : "") + ", ");
            for (Seat seat : getSeats(shared)) {
                String pickNote = hasPicked(seat) ? " picked" : "";
                String bossNote = HELD_BOSSES.contains(seat.boss) ? " boss-waiting" : "";
                text.append(seat.name + "=" + states.getOrDefault(seat.battleId, "?") + pickNote + bossNote + "; ");
            }
            text.append('\n');
        }
        return text.toString().trim();
    }
}
