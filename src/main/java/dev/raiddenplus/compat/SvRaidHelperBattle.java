package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.dispatch.DispatchResultKt;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.asymmetric.battles.common.api.AsymmetricBattleBuilder;
import com.necro.asymmetric.battles.common.api.BattleParticipant;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.support.RaidSupport;
import com.necro.raid.dens.common.network.RaidDenNetworkMessages;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents;
import com.necro.raid.dens.common.showdown.events.StartRaidShowdownEvent;
import com.necro.raid.dens.common.util.IRaidBattle;
import com.necro.raid.dens.common.util.ITransformer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.helper.HelperNpc;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

// A real Cobblemon battle that just doesn't have a player in it
final class SvRaidHelperBattle {
    // How much damage the raid helpers should do, one for each star. The averages came from /crd dev raidhelpers sim
    static final double[] MEANT_DAMAGE = {0.14, 0.14, 0.17, 0.22, 0.35, 0.42, 0.45};
    static final int[] MEANT_DAMAGE_TICKS = {360, 360, 320, 280, 240, 240, 240};
    static final double[] AVERAGE_TERA_DAMAGE = {0.30, 0.42, 0.60, 0.23, 0.21, 0.13, 0.12};
    static final double[] AVERAGE_MAX_DAMAGE = {0.41, 0.38, 0.53, 0.32, 0.18, 0.18, 0.21};
    static final double[] DOWNTIME_MULTIPLIERS = {1.07, 1.10, 1.13, 1.19, 1.29, 1.45, 1.47};

    static final double MAX_MEANT_MULTIPLIER = 2.5;
    static final int MAX_SILENT_TICKS = 300;
    private static final double AVERAGE_WEIGHT = 0.2;
    private static final double MAX_STRENGTH_RATIO = 6;
    private static final double STRENGTH_EXPONENT = 0.08;
    private static final double MAX_STRENGTH_BONUS = 1.12;
    private static final double MAKE_UP_SHARE = 0.8;
    private static final double MIN_MAKE_UP = 0.25;
    private static final double MAX_MAKE_UP = 2.5;

    private static final double DEFAULT_TURN_TICKS = 190;
    private static final double MIN_TURN_TICKS = 100;
    private static final double MAX_TURN_TICKS = 480;
    private static final double NEW_TURN_WEIGHT = 0.35;

    private static final int MIN_THINK_TICKS = 30;
    private static final int MAX_THINK_TICKS = 80;
    private static final int MAX_BUSY_TICKS = 800;
    private static final int ASK_BOSS_AGAIN_TICKS = 100;
    private static final int TICKS_BETWEEN_ANSWERS = 3;

    static final Map<String, StarTally> TALLIES = new HashMap<>();
    static final Deque<RaidDamage> LAST_BANKS = new ArrayDeque<>();
    static @Nullable Consumer<String> turnListener;
    private static final Map<PokemonBattle, SvRaidHelperBattle> RUNNING = new HashMap<>();
    private static final Map<RaidInstance, RaidDamage> BANKS = new WeakHashMap<>();
    private static final Set<UUID> STARTED_BATTLES = new HashSet<>();
    private static final Random RANDOM = new Random();
    private static long nextAnswerAt;

    static final class StarTally {
        int battles;
        int turns;
        int faints;
        double seconds;
        double shownDamage;
        double raidDamage;
    }

    // If they have a bad turn they make up for it later
    static final class RaidDamage {
        final String kind;
        int turns;
        double meantDamage;
        double dealtDamage;

        RaidDamage(String kind) { this.kind = kind; }
    }

    final RaidInstance raid;
    final PokemonBattle battle;
    final SvRaidHelperActor actor;
    private final AIBattleActor bossActor;
    private final PokemonEntity pokemonEntity;
    private final String trainerName;
    private final int starIndex;
    private final boolean isMax;
    private final StarTally tally;
    private final RaidDamage bank;
    private final StringBuilder turnLog = new StringBuilder();

    private @Nullable ShowdownActionRequest bossRequest;
    private @Nullable String bossTypes;
    private boolean ended;
    private boolean answering;
    private boolean hasAnswered;
    private int busyTicks;
    private int silentTicks;
    private int turnsPlayed;
    private int turnNumber;
    private int healthBefore;
    private long answerAt = -1;
    private long askedAt = -1;
    private double averageTurnTicks = DEFAULT_TURN_TICKS;
    private double bestDamage = -1;
    private double makeUpMultiplier = -1;
    private double shownDamage;
    private double raidDamage;

    private SvRaidHelperBattle(RaidInstance raid, PokemonBattle battle, SvRaidHelperActor actor, AIBattleActor bossActor,
            PokemonEntity pokemonEntity, String trainerName) {
        this.raid = raid;
        this.battle = battle;
        this.actor = actor;
        this.bossActor = bossActor;
        this.pokemonEntity = pokemonEntity;
        this.trainerName = trainerName;
        starIndex = Mth.clamp(SvRaidWin.getRaidStars(raid), 1, 7) - 1;
        isMax = MaxRaids.isMax(raid);
        String kind = (isMax ? "Max " : "Tera ") + (starIndex + 1);
        tally = TALLIES.computeIfAbsent(kind, ignored -> new StarTally());
        bank = BANKS.computeIfAbsent(raid, ignored -> {
            RaidDamage newBank = new RaidDamage(kind);
            LAST_BANKS.add(newBank);
            if (LAST_BANKS.size() > 12) LAST_BANKS.poll();
            return newBank;
        });
        healthBefore = pokemonEntity.getPokemon().getCurrentHealth();
    }

    static @Nullable SvRaidHelperBattle getHelperBattle(@Nullable PokemonBattle battle) {
        if (battle == null || RUNNING.isEmpty()) return null;
        return RUNNING.get(battle);
    }

    static void clear() {
        RUNNING.clear();
        TALLIES.clear();
        STARTED_BATTLES.clear();
        BANKS.clear();
        LAST_BANKS.clear();
        nextAnswerAt = 0;
        turnListener = null;
    }

    // Cobblemon clears an NPC trainer's move request before they've answered it
    static boolean shouldKeepRequest(BattleActor actor) {
        if (RUNNING.isEmpty()) return false;
        try {
            SvRaidHelperBattle fight = getHelperBattle(actor.getBattle());
            return fight != null && !fight.ended && !fight.answering;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static int countRunning() { return RUNNING.size(); }

    static long countLeftOver() {
        Set<UUID> runningIds = RUNNING.keySet().stream().map(PokemonBattle::getBattleId).collect(Collectors.toSet());
        return STARTED_BATTLES.stream().filter(id -> !runningIds.contains(id) && BattleRegistry.getBattle(id) != null).count();
    }

    static @Nullable SvRaidHelperBattle start(RaidInstance raid, UUID id, String trainerName, HelperNpc npc, PokemonEntity pokemonEntity) {
        PokemonEntity bossEntity = SvRaidAccess.getBoss(raid);
        RaidBoss raidBoss = raid.boss();
        if (bossEntity == null || raidBoss == null || raid.isFinished()) return null;

        Pokemon pokemon = pokemonEntity.getPokemon();
        SvRaidHelperActor actor = new SvRaidHelperActor(id, npc, trainerName, new BattlePokemon(pokemon, pokemon, entity -> Unit.INSTANCE));
        PokemonBattleActor bossActor = BattleParticipant.wild(bossEntity, Cobblemon.INSTANCE.getConfig().getDefaultFleeDistance() * 5f,
                CustomRaidRegistries.AI_REGISTRY.get(raidBoss.getRaidAI()).get()).toActor();
        Pokemon transformTarget = ((ITransformer) bossEntity).crd_getTransformTarget();
        if (transformTarget != null) ((ITransformer) bossActor).crd_setTransformTarget(transformTarget);
        BattleFormat format = raidBoss.getBattleFormat().format();
        int actorsPerSide = format.getBattleType().getActorsPerSide();
        BattleStartResult result = BattleRegistry.startBattle(format, AsymmetricBattleBuilder.createSide(actorsPerSide, actor),
                AsymmetricBattleBuilder.createSide(actorsPerSide, bossActor), true);
        if (!(result instanceof SuccessfulBattleStart started)) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle didn't start: {}", trainerName, result);
            return null;
        }
        PokemonBattle battle = started.getBattle();
        SvRaidHelperBattle fight = new SvRaidHelperBattle(raid, battle, actor, bossActor, pokemonEntity, trainerName);
        RUNNING.put(battle, fight);
        if (DevBuild.isDevBuild()) STARTED_BATTLES.add(battle.getBattleId());
        battle.getOnEndHandlers().add(ignored -> {
            fight.onEnded();
            return Unit.INSTANCE;
        });

        try {
            ((IRaidBattle) battle).crd_setRaidSession(raid.session());
            raid.getBattles().add(battle);
            raid.sendEvent(new StartRaidShowdownEvent(raid.getBattleState(), false, false), battle);
            raid.sendEvent(new ShowdownEvents.DoNothingShowdownEvent(), battle);
            if (fight.isMax) MaxRaids.onBattleAdded(raid, battle);
            else SvRaidTera.terastallizeBoss(raid, battle);
            pokemonEntity.setBattleId(battle.getBattleId());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle couldn't join the raid", trainerName, e);
            fight.stop();
            return null;
        }
        fight.tally.battles++;
        return fight;
    }

    void stop(String why) { stop(); }

    void stop() {
        if (ended) return;
        try {
            battle.getDispatches().clear();
            if (!battle.getEnded()) battle.stop();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop {}'s battle cleanly", trainerName, e);
        }
        onEnded();
    }

    private void onEnded() {
        if (ended) return;
        ended = true;
        finishTurn(false);
        RUNNING.remove(battle);
        raid.getBattles().remove(battle);
        ((IRaidBattle) battle).crd_setRaidSession(null);
        if (!pokemonEntity.isRemoved() && battle.getBattleId().equals(pokemonEntity.getBattleId())) pokemonEntity.setBattleId(null);
    }

    boolean isOver() { return ended || battle.getEnded(); }
    int getTurnsPlayed() { return turnsPlayed; }

    void tick(long now, boolean raidGoingOn) {
        if (isOver()) return;

        tally.seconds += 1 / 20.0;
        if (battle.getDispatches().isEmpty() && battle.getDispatchResult().canProceed()) busyTicks = 0;
        else busyTicks++;
        if (busyTicks > MAX_BUSY_TICKS) {
            RaidDenPlus.LOGGER.warn("{}'s raid battle was stuck for {} s, restarting it", trainerName, MAX_BUSY_TICKS / 20);
            stop();
            return;
        }

        restoreRequests();
        if (!actor.hasRequest()) {
            if (busyTicks == 0) silentTicks++;
            else silentTicks = 0;
            if (silentTicks > MAX_SILENT_TICKS && !RaidTurns.isShared(battle)) {
                RaidDenPlus.LOGGER.warn("{}'s raid battle hasn't asked for a move {} s after turn {}, restarting it", trainerName,
                        MAX_SILENT_TICKS / 20, turnNumber);
                stop();
            }
            return;
        }

        silentTicks = 0;
        if (askedAt < 0) onNewTurn(now);
        if (!raidGoingOn || SvRaidAccess.getHealth(raid) <= 0 || SvRaidTimer.isOutOfTime(raid) || SvRaidAccess.isFinished(raid)) return;
        if (RaidTurns.isShared(battle)) {
            // RaidTurns sends it once everyone has picked
            actor.pickResponse();
            return;
        }

        if (now < answerAt || now < nextAnswerAt) return;
        nextAnswerAt = now + TICKS_BETWEEN_ANSWERS;
        if (bossActor.getMustChoose() && now >= answerAt + ASK_BOSS_AGAIN_TICKS) {
            bossActor.onChoiceRequested();
            if (bossActor.getMustChoose()) answerAt = now;
        }
        sendResponses();
    }

    private void onNewTurn(long now) {
        finishTurn(true);
        if (!isMax && answerAt >= 0) {
            double turnTicks = Mth.clamp(now - answerAt + (MIN_THINK_TICKS + MAX_THINK_TICKS) / 2.0, MIN_TURN_TICKS, MAX_TURN_TICKS);
            averageTurnTicks += (turnTicks - averageTurnTicks) * NEW_TURN_WEIGHT;
        }
        askedAt = now;
        answerAt = now + MIN_THINK_TICKS + RANDOM.nextInt(MAX_THINK_TICKS - MIN_THINK_TICKS + 1);
        turnNumber = battle.getTurn();
        String newTypes = RaidShowdown.getBossTypes(battle.getBattleId().toString());
        if (bestDamage < 0 || !newTypes.equals(bossTypes)) {
            if (bossTypes != null) actor.onTypesChanged();
            bossTypes = newTypes;
            bestDamage = actor.getBestDamage();
        }
    }

    void restoreRequests() {
        actor.restoreRequest();
        if (bossActor.getRequest() != null) bossRequest = bossActor.getRequest();
        else if (bossRequest != null && (bossActor.getMustChoose() || !bossActor.getResponses().isEmpty())) {
            bossActor.setRequest(bossRequest);
        }
    }

    void sendResponses() {
        if (isOver()) return;

        restoreRequests();
        if (bossActor.getMustChoose()) return;
        actor.sendResponse();
        askedAt = -1;
        for (BattleActor battleActor : battle.getActors()) if (battleActor.getMustChoose()) return;
        if (!battle.getCaptureActions().isEmpty()) return;
        for (BattleActor battleActor : battle.getActors()) {
            if (!battleActor.getResponses().isEmpty() && battleActor.getRequest() != null) battleActor.writeShowdownResponse();
        }
        answering = true;
        try {
            for (BattleActor battleActor : battle.getActors()) {
                battleActor.getResponses().clear();
                battleActor.setRequest(null);
            }
        } finally {
            answering = false;
        }
        bossRequest = null;
        hasAnswered = true;
    }

    private double getMeantDamage() {
        double strengthBonus;
        if (bestDamage < 0) {
            strengthBonus = 1;
        } else {
            strengthBonus = Mth.clamp(Math.pow(Math.max(bestDamage, 1e-3) / getAverageDamage(), STRENGTH_EXPONENT), 1 / MAX_STRENGTH_BONUS,
                MAX_STRENGTH_BONUS);
        }
        return strengthBonus * (isMax ? MEANT_DAMAGE[starIndex]
                : MEANT_DAMAGE[starIndex] * averageTurnTicks / MEANT_DAMAGE_TICKS[starIndex] * DOWNTIME_MULTIPLIERS[starIndex]);
    }

    private double getAverageDamage() {
        return (isMax ? AVERAGE_MAX_DAMAGE : AVERAGE_TERA_DAMAGE)[starIndex];
    }

    private double getDamageScale() {
        return getDamageScale(getMeantDamage(), getAverageDamage(), bestDamage);
    }

    static double getDamageScale(double meantDamage, double averageDamage, double bestDamage) {
        return meantDamage / (bestDamage < 0 ? averageDamage
                : Math.pow(averageDamage, AVERAGE_WEIGHT) * Math.pow(Mth.clamp(bestDamage, averageDamage / MAX_STRENGTH_RATIO,
                averageDamage * MAX_STRENGTH_RATIO), 1 - AVERAGE_WEIGHT));
    }

    private void updateMakeUp() {
        if (makeUpMultiplier >= 0) return;
        double meantDamage = getMeantDamage();
        makeUpMultiplier = Mth.clamp(1 + MAKE_UP_SHARE * (bank.meantDamage - bank.dealtDamage) / meantDamage, MIN_MAKE_UP, MAX_MAKE_UP);
        bank.meantDamage += meantDamage;
        bank.turns++;
    }

    static float scaleDamage(RaidInstance raid, @Nullable PokemonBattle battle, float damage) {
        SvRaidHelperBattle fight = getHelperBattle(battle);
        if (fight == null || damage <= 0 || damage >= raid.getMaxHealth()) return damage;
        double bossMaxHealth = getBossMaxHealth(raid);
        fight.updateMakeUp();
        float scaledDamage = Math.max(1, Math.round(Math.min(damage * fight.getDamageScale() * fight.makeUpMultiplier,
                MAX_MEANT_MULTIPLIER * fight.getMeantDamage() * bossMaxHealth - fight.raidDamage)));
        fight.shownDamage += damage;
        fight.raidDamage += scaledDamage;
        fight.bank.dealtDamage += scaledDamage / bossMaxHealth;
        fight.tally.shownDamage += damage / bossMaxHealth;
        fight.tally.raidDamage += scaledDamage / bossMaxHealth;
        return scaledDamage;
    }

    private static double getBossMaxHealth(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return 1;
        return Math.max(1, boss.getPokemon().getMaxHealth());
    }

    static void onMoveUsed(MoveInstruction move, PokemonBattle battle) {
        SvRaidHelperBattle fight = getHelperBattle(battle);
        if (fight == null || fight.ended) return;

        try {
            fight.logMove(move);
            BattlePokemon user = move.getUserPokemon();
            if (user == null || user.getActor() != fight.actor) return;
            RaidInstance raid = fight.raid;
            // Raid Dens only does the raid log and support moves for players
            battle.dispatchGo(() -> {
                String pokemonKey = getLangKey(user.getEffectedPokemon().getDisplayName(false));
                String moveKey = getLangKey(move.getMove().getDisplayName());
                for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) {
                    RaidDenNetworkMessages.RAID_LOG.accept(player, pokemonKey, moveKey);
                }
                if (!raid.isFinished() && raid.canSync()) sendSupport(raid, battle, user, move.getMove().getName());
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't pass on {}'s move", fight.trainerName, e);
        }
    }

    private static void sendSupport(RaidInstance raid, PokemonBattle battle, BattlePokemon user, String move) {
        if (move.equals("dragoncheer")) {
            raid.broadcastToOthers(new ShowdownEvents.DragonCheerShowdownEvent(), battle);
        } else {
            RaidSupport support = CustomRaidRegistries.RAID_SUPPORT_REGISTRY.get(move);
            if (support == null) return;
            if (support.cure()) raid.broadcastToOthers(new ShowdownEvents.SupportCureShowdownEvent(), battle);
            if (support.heal() > 0) raid.broadcastToOthers(new ShowdownEvents.SupportHealShowdownEvent(support.heal()), battle);
            support.boosts().forEach((stat, stages) -> raid.broadcastToOthers(new ShowdownEvents.SupportBoostShowdownEvent(move, stat,
                    stages), battle));
            if (!support.sendUpdate()) return;
        }

        UUID id = user.getUuid();
        CustomRaidRegistries.RAID_SUPPORT_REGISTRY.addToQueue(id);
        battle.dispatch(() -> {
            CustomRaidRegistries.RAID_SUPPORT_REGISTRY.removeFromQueue(id);
            return DispatchResultKt.getGO();
        });
    }

    // The client translates these, which only works with the key
    private static String getLangKey(Component name) {
        return switch (name.getContents()) {
            case TranslatableContents translatable -> translatable.getKey();
            case PlainTextContents plainText -> plainText.text();
            default -> name.getString();
        };
    }

    static @Nullable Component createLoseMessage(PokemonBattle battle, Component line) {
        SvRaidHelperBattle fight = getHelperBattle(battle);
        if (fight == null || !(line.getContents() instanceof TranslatableContents contents)
                || !contents.getKey().equals("cobblemon.battle.win")) {
            return null;
        }
        return Component.translatable("cobblemon.battle.lose", fight.actor.getName()).withStyle(ChatFormatting.RED);
    }

    private void logMove(MoveInstruction move) {
        Set<String> results = new LinkedHashSet<>();
        for (InterpreterInstruction instruction : move.getInstructionSet().findInstructionsCausedBy(move)) {
            String result = instruction.getClass().getSimpleName().replace("Instruction", "");
            if (!result.isEmpty() && !result.endsWith("Damage") && !result.equals("Ignored")) results.add(result);
        }
        boolean isOwnMove = move.getUserPokemon() != null && move.getUserPokemon().getActor() == actor;
        String moveName = move.getMove().getName();
        if (isOwnMove) actor.rememberMove(moveName, results.contains("Immune"), results.contains("Fail"));
        if (!turnLog.isEmpty()) turnLog.append("; ");
        turnLog.append(isOwnMove ? "used " : "the boss used ").append(moveName);
        if (!results.isEmpty()) turnLog.append(" (").append(String.join(", ", results)).append(')');
    }

    private void finishTurn(boolean turnOver) {
        Pokemon pokemon = pokemonEntity.getPokemon();
        int health = pokemon.getCurrentHealth();
        if (hasAnswered && (turnOver || !turnLog.isEmpty())) {
            updateMakeUp();
            turnsPlayed++;
            tally.turns++;
            if (turnLog.isEmpty()) turnLog.append("did nothing");
            double bossMaxHealth = getBossMaxHealth(raid);
            if (turnListener != null) {
                turnListener.accept(String.format(Locale.ROOT,
                        "%s's %s, turn %d: %s. Dealt %.0f (%.0f%% of the boss's own HP), %.0f off the raid (x%.2f, x%.2f to even out). "
                                + "HP %d -> %d of %d%s",
                        trainerName, pokemon.getSpecies().getName(), turnNumber, turnLog, shownDamage, 100 * shownDamage / bossMaxHealth,
                        raidDamage, getDamageScale(), makeUpMultiplier, healthBefore, health,
                        pokemon.getMaxHealth(),
                        pokemon.getStatus() == null ? "" : ", " + pokemon.getStatus().getStatus().getShowdownName()));
            }
            if (health <= 0 && healthBefore > 0) tally.faints++;
        }

        healthBefore = health;
        shownDamage = raidDamage = 0;
        turnLog.setLength(0);
        hasAnswered = false;
        makeUpMultiplier = -1;
    }
}
