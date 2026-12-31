package dev.raiddenplus.compat;

import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

final class SvRaidHelperSim {
    private static final int DEFAULT_BATTLES = 60;
    private static final int MAX_TERA_TURNS = 20;
    private static final int MAX_DYNAMAX_TURNS = 10;

    private static final class Batch {
        final CommandSourceStack source;
        final int starIndex;
        final boolean isMax;
        final List<Double> damagePerBattle = new ArrayList<>();
        int battlesLeft;
        int turns;
        int faints;
        int idleTurns;
        int failed;
        double totalDamage;
        double scaledDamage;
        long showdownNanos;
        @Nullable
        CompletableFuture<Optional<RaidBoss>> loadingBoss;

        Batch(CommandSourceStack source, int starIndex, boolean isMax, int battlesLeft) {
            this.source = source;
            this.starIndex = starIndex;
            this.isMax = isMax;
            this.battlesLeft = battlesLeft;
        }
    }

    private static final Deque<Batch> QUEUED_RUNS = new ArrayDeque<>();

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> QUEUED_RUNS.clear());
    }

    static LiteralArgumentBuilder<CommandSourceStack> createLogCommand() {
        return Commands.literal("log").then(Commands.literal("on").executes(context -> {
            CommandSourceStack source = context.getSource();
            SvRaidHelperBattle.turnListener = line -> sendLine(source, line);
            sendLine(source, "Every helper's turn is told here from now on.");
            return 1;
        })).then(Commands.literal("off").executes(context -> {
            SvRaidHelperBattle.turnListener = null;
            sendLine(context.getSource(), "Helpers' turns aren't told any more.");
            return 1;
        }));
    }

    static LiteralArgumentBuilder<CommandSourceStack> createReportCommand() {
        return Commands.literal("report").executes(context -> {
            Map<String, SvRaidHelperBattle.StarTally> tallies = new TreeMap<>(SvRaidHelperBattle.TALLIES);
            if (tallies.isEmpty()) sendLine(context.getSource(), "No helper has battled since the server started.");
            sendLine(context.getSource(), SvRaidHelperBattle.countRunning() + " helper battle(s) running, "
                    + SvRaidHelperBattle.countLeftOver()
                    + " ended but still in Cobblemon's registry.");
            tallies.forEach((key, tally) -> {
                int starIndex = key.charAt(key.length() - 1) - '1';
                boolean isMax = key.startsWith("Max");
                double meantDamage = SvRaidHelperBattle.MEANT_DAMAGE[starIndex];
                double meantRate = meantDamage;
                if (!isMax) {
                    meantRate = meantDamage * 20 / SvRaidHelperBattle.MEANT_DAMAGE_TICKS[starIndex]
                        * SvRaidHelperBattle.DOWNTIME_MULTIPLIERS[starIndex];
                }
                double actualRate = tally.raidDamage / Math.max(1, isMax ? tally.turns : tally.seconds);
                sendLine(context.getSource(), String.format(Locale.ROOT,
                        "%s stars: %d battle(s), %d turns, %d faint(s), %.1f s a turn. A turn took %.3f of the boss's own HP as shown. "
                                + "Off the raid: %.4f of it a %s a helper, meant %.4f (%+.0f%%)",
                        key, tally.battles, tally.turns, tally.faints, tally.seconds / Math.max(1, tally.turns),
                        tally.shownDamage / Math.max(1, tally.turns), actualRate,
                        isMax ? "turn" : "second up", meantRate, 100 * (actualRate / meantRate - 1)));
            });
            for (SvRaidHelperBattle.RaidDamage bank : SvRaidHelperBattle.LAST_BANKS) {
                if (bank.turns == 0) continue;
                sendLine(context.getSource(), String.format(Locale.ROOT,
                        "A %s star raid: %d helper turn(s) took %.2f of the boss's own HP off it, meant %.2f (%+.0f%%)", bank.kind,
                        bank.turns, bank.dealtDamage, bank.meantDamage, 100 * (bank.dealtDamage / bank.meantDamage - 1)));
            }
            return tallies.size();
        });
    }

    static LiteralArgumentBuilder<CommandSourceStack> createSimCommand() {
        return Commands.literal("sim").then(Commands.argument("stars", StringArgumentType.word())
                .executes(context -> queueRuns(context.getSource(), StringArgumentType.getString(context, "stars"), DEFAULT_BATTLES))
                .then(Commands.argument("fights", IntegerArgumentType.integer(1, 2000))
                .executes(context -> queueRuns(context.getSource(), StringArgumentType.getString(context, "stars"),
                IntegerArgumentType.getInteger(context, "fights")))));
    }

    private static int queueRuns(CommandSourceStack source, String stars, int battles) {
        boolean allStars = stars.equals("all");
        if (!allStars && !stars.matches("[1-7]")) {
            source.sendFailure(Component.literal("Stars: 1 to 7, or all"));
            return 0;
        }
        for (int starIndex = 0; starIndex < 7; starIndex++) {
            if (!allStars && starIndex != stars.charAt(0) - '1') continue;
            QUEUED_RUNS.add(new Batch(source, starIndex, false, battles));
            QUEUED_RUNS.add(new Batch(source, starIndex, true, battles));
        }
        sendLine(source, "Simulating " + QUEUED_RUNS.size() + " batch(es) of " + battles + " helper battle(s), one a tick.");
        return QUEUED_RUNS.size();
    }

    private static void tick() {
        Batch batch = QUEUED_RUNS.peek();
        if (batch == null) return;

        if (batch.battlesLeft <= 0) {
            QUEUED_RUNS.poll();
            reportRun(batch);
            return;
        }
        ServerLevel level = batch.source.getLevel();
        try {
            if (batch.loadingBoss == null) {
                ResourceLocation id = CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(level.getRandom(), level,
                        RaidTier.values()[batch.starIndex], null, null, false);
                if (id == null) throw new IllegalStateException("no boss at this star");
                batch.loadingBoss = CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(id);
            }
            if (!batch.loadingBoss.isDone()) return;
            RaidBoss boss = batch.loadingBoss.join().orElse(null);
            batch.loadingBoss = null;
            batch.battlesLeft--;
            if (boss == null) throw new IllegalStateException("a boss file that didn't load");
            simulateBattle(batch, level, boss);
        } catch (RuntimeException e) {
            batch.loadingBoss = null;
            if (++batch.failed == 1) RaidDenPlus.LOGGER.warn("A simulated helper battle failed", e);
            if (batch.failed > 20) batch.battlesLeft = 0;
        }
    }

    private static void simulateBattle(Batch batch, ServerLevel level, RaidBoss raidBoss) {
        Pokemon boss = raidBoss.getBossEntity(level, null).getPokemon();
        List<String> bossTypes = SvRaidHelpers.getBossTypes(batch.isMax ? MaxRaids.STELLAR : boss.getTeraType().showdownId(),
                boss.getForm());
        SvRaidHelpers.Helper helper = SvRaidHelpers.rollHelpers(level, batch.starIndex + 1, 1, bossTypes).getFirst();
        Pokemon helperPokemon = SvRaidHelpers.createPokemon(helper.species(), helper.level(), helper.aspects(), bossTypes);
        if (helperPokemon == null) throw new IllegalStateException("no helper");
        String teraType = boss.getTeraType().showdownId().toLowerCase(Locale.ROOT);
        long startedAt = System.nanoTime();
        String result = RaidShowdown.runScript(ShowdownScripts.call("helper_sim", packTeam(helperPokemon), packTeam(boss),
                teraType.substring(0, 1).toUpperCase(Locale.ROOT) + teraType.substring(1), batch.isMax,
                batch.isMax ? MAX_DYNAMAX_TURNS : MAX_TERA_TURNS));
        batch.showdownNanos += System.nanoTime() - startedAt;
        if (result == null) throw new IllegalStateException("Showdown gave nothing");
        String[] parts = result.split("/");
        double averageDamage = (batch.isMax ? SvRaidHelperBattle.AVERAGE_MAX_DAMAGE
                : SvRaidHelperBattle.AVERAGE_TERA_DAMAGE)[batch.starIndex];
        double scale = SvRaidHelperBattle.getDamageScale(1, averageDamage, Double.parseDouble(parts[2]));
        String[] turnDamages = parts[0].split(",");
        double battleDamage = 0;
        for (String turnDamage : turnDamages) {
            double damage = Double.parseDouble(turnDamage);
            battleDamage += damage;
            batch.scaledDamage += Math.min(SvRaidHelperBattle.MAX_MEANT_MULTIPLIER, damage * scale);
            if (damage <= 0) batch.idleTurns++;
        }

        batch.turns += turnDamages.length;
        batch.totalDamage += battleDamage;
        batch.damagePerBattle.add(battleDamage / turnDamages.length);
        if (!parts[1].equals("0")) batch.faints++;
    }

    private static String packTeam(Pokemon pokemon) {
        return BattleRegistry.INSTANCE.packTeam(List.of(new BattlePokemon(pokemon, pokemon, entity -> Unit.INSTANCE)));
    }

    private static void reportRun(Batch batch) {
        if (batch.turns == 0) {
            sendLine(batch.source, (batch.starIndex + 1) + " stars: no battle could be simulated ("
                    + batch.failed + " failed; see the log)");
            return;
        }

        batch.damagePerBattle.sort(null);
        double meantDamage = SvRaidHelperBattle.MEANT_DAMAGE[batch.starIndex];
        double newDamage = meantDamage * batch.scaledDamage / batch.turns;
        String kind = batch.isMax ? "Max" : "Tera";
        String howOften = "a turn";
        if (!batch.isMax) howOften = "every " + SvRaidHelperBattle.MEANT_DAMAGE_TICKS[batch.starIndex] + " ticks up";
        String failedNote = "";
        if (batch.failed > 0) failedNote = ", " + batch.failed + " failed";
        sendLine(batch.source, String.format(Locale.ROOT,
                "%s %d stars, %d battles: an unscaled turn takes %.3f of the boss's own HP (half of helpers between %.2f and %.2f), "
                + "%.0f%% of turns none, %.1f turns a faint. Off the raid: %.3f %s, old rate %.3f (%+.0f%%). %.1f ms a turn%s", kind,
                batch.starIndex + 1, batch.damagePerBattle.size(), batch.totalDamage / batch.turns,
                batch.damagePerBattle.get(batch.damagePerBattle.size() / 4),
                batch.damagePerBattle.get(batch.damagePerBattle.size() * 3 / 4),
                100.0 * batch.idleTurns / batch.turns, batch.turns / (double) Math.max(1, batch.faints), newDamage, howOften, meantDamage,
                100 * (newDamage / meantDamage - 1), batch.showdownNanos / 1e6 / batch.turns, failedNote));
    }

    private static void sendLine(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
        RaidDenPlus.LOGGER.info("{}", line);
    }
}
