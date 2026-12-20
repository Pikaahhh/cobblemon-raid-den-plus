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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/**
 * Dev builds only: checks what helper trainers are worth (SvRaidHelperBattle).
 * <ul>
 * <li>log shows each helper's turn as it ends: its moves, the damage shown, the damage taken off the raid and the scale
 *     between them.</li>
 * <li>report compares what helpers have done since the server started with what their star is meant to give.</li>
 * <li>sim runs battles in Showdown alone, with helpers rolled as for a raid against bosses from the star's own pool, and
 *     compares the average turn with RATE_HIT. AVERAGE_TERA and AVERAGE_MAX are set from it. One fight runs a tick.</li>
 * </ul>
 */
final class SvRaidHelperSim {
    private static final int FIGHTS = 60, TERA_TURNS = 20, MAX_TURNS = 10;
    private static final String SIM = """
            (function () {
              const BS = require('./sim/battle-stream');
              const HEAL = new Set('healorder milkdrink recover rest roost slackoff softboiled moonlight morningsun synthesis shoreup junglehealing lifedew'.split(' '));
              const SETUP = new Set('swordsdance nastyplot dragondance calmmind bulkup quiverdance shellsmash workup growth honeclaws curse irondefense agility coil tailglow geomancy victorydance shiftgear rockpolish autotomize amnesia acidarmor cosmicpower howl meditate'.split(' '));
              const WEATHER = { sunnyday: 'sunnyday', raindance: 'raindance', sandstorm: 'sandstorm', hail: 'hail', snowscape: 'snow' };
              const PROTECT = new Set('protect detect kingsshield spikyshield banefulbunker silktrap burningbulwark obstruct endure'.split(' '));
              const guess = function (b, p, foe, move) {
                if (!move || move.category === 'Status') return 0;
                let d = 0;
                const active = b.dex.getActiveMove(move.id);
                active.willCrit = false;
                try { d = b.actions.getDamage(p, foe, active, true); } catch (e) { d = 0; }
                if (typeof d !== 'number' || isNaN(d)) return 0;
                return d * (Array.isArray(move.multihit) ? 3 : move.multihit || 1) * (typeof move.accuracy === 'number' ? move.accuracy / 100 : 1);
              };
              const pick = function (b, p, foe, mem) {
                const req = p.side.activeRequest;
                const active = req && req.active && req.active[0];
                if (!active) return 'pass';
                const all = active.moves.filter(m => !m.disabled && !(m.pp === 0));
                if (!all.length) return 'move 1';
                if (active.moves.length === 1) return 'move 1';
                const slot = m => 'move ' + (active.moves.indexOf(m) + 1);
                const info = all.map(m => ({ m, d: b.dex.moves.get(m.id) }));
                for (const i of info) i.v = guess(b, p, foe, i.d);
                const best = info.slice().sort((x, y) => y.v - x.v)[0];
                const hp = p.hp / p.maxhp;
                let want = null;
                if (hp >= 0.3) {
                  want = hp < 0.5 && info.find(i => HEAL.has(i.d.id));
                  want = want || info.find(i => WEATHER[i.d.id] && b.field.weather !== WEATHER[i.d.id]);
                  want = want || (hp === 1 && mem.good && info.find(i => SETUP.has(i.d.id)));
                  want = want || (hp > 0.5 && info.find(i => i.d.category === 'Status' && i.d.target !== 'self' && (i.d.status ? !foe.status && foe.runStatusImmunity(i.d.status) : i.d.volatileStatus && ['confusion', 'leechseed', 'curse'].includes(i.d.volatileStatus) && !foe.volatiles[i.d.volatileStatus])));
                  want = want || (!mem.protect && !foe.status && info.find(i => PROTECT.has(i.d.id)));
                }
                if (mem.protect > 0) mem.protect--;
                if (want && mem.idle >= 2 && best.v > 0) want = null;
                if (want && PROTECT.has(want.d.id)) mem.protect = 3;
                const use = want || best;
                mem.idle = use.d.category === 'Status' ? mem.idle + 1 : 0;
                return slot(use.m);
              };
              const open = function (helper, boss, tera, max, shield) {
                const s = new BS.BattleStream();
                for (const line of ['>start { "format": {"mod":"cobblemon","gameType":"singles","gen":9,"ruleset":["Obtainable","+Past","+Unobtainable"],"effectType":"Format"} }',
                  '>player p1 ' + JSON.stringify({ name: 'h', team: helper }), '>player p2 ' + JSON.stringify({ name: 'b', team: boss }), '>p1 team 1', '>p2 team 1', '>raidstart']) s._writeLines ? s._writeLines(line) : s.write(line);
                const b = s.battle, p = b.sides[1].pokemon[0];
                for (const side of b.sides) for (const each of side.pokemon) each.hp = each.maxhp;
                if (max) p.volatiles['dynamax'] = { id: 'dynamax', name: 'Dynamax', target: p, turns: -1000000 };
                else if (b.dex.types.isName(tera)) { p.teraType = tera; p.terastallized = tera; p.apparentType = tera; }
                if (shield) p.addVolatile('raiddenplussvshield');
                return [s, b];
              };
              return {
                fight(helper, boss, tera, max, turns, shield) {
                  const [s, b] = open(helper, boss, tera, max, shield);
                  const out = { taken: [], faint: 0, strength: 0, miss: 0, crit: 0, strong: 0, weak: 0 };
                  const me = b.sides[0].pokemon[0], foe = b.sides[1].pokemon[0];
                  for (const m of me.moveSlots) out.strength = Math.max(out.strength, guess(b, me, foe, b.dex.moves.get(m.id)) / foe.baseMaxhp);
                  const mem = { protect: 0, idle: 0, good: Math.random() < 0.5 };
                  for (let t = 1; t <= turns && !b.ended; t++) {
                    const from = b.log.length;
                    const mine = pick(b, me, foe, mem);
                    const active = foe.side.activeRequest && foe.side.activeRequest.active && foe.side.activeRequest.active[0];
                    const can = active ? active.moves.map((m, i) => [m, i]).filter(([m]) => !m.disabled) : [];
                    const hits = !max || Math.random() < 0.25;
                    b.choose('p2', can.length && hits ? 'move ' + (can[Math.floor(Math.random() * can.length)][1] + 1) : 'pass');
                    b.choose('p1', mine);
                    let sum = 0, raw = 0;
                    for (let i = from; i < b.log.length; i++) {
                      const l = b.log[i];
                      if (l === '|split|p2' && (b.log[i + 1] || '').startsWith('|-raiddamage|')) sum += parseInt(b.log[i + 1].split('|')[3]) || 0;
                      if (l.startsWith('|-miss|p1')) out.miss++;
                      if (l.startsWith('|-crit|p2')) out.crit++;
                      if (l.startsWith('|-supereffective|p2')) out.strong++;
                      if (l.startsWith('|-resisted|p2')) out.weak++;
                    }
                    out.taken.push(sum / foe.baseMaxhp);
                    if (me.fainted || me.hp <= 0) { out.faint = t; break; }
                  }
                  try { s._writeEnd(); } catch (e) {}
                  return out;
                }
              };
            })()
            """;

    private static final class Run {
        final CommandSourceStack source;
        final int star;
        final boolean max;
        int left, turns, faints, idle, failed;
        double taken;
        long nanos;
        @Nullable CompletableFuture<Optional<RaidBoss>> boss;
        final List<Double> each = new ArrayList<>();
        /** Off the raid, in turns' worth. */
        double worth;

        Run(CommandSourceStack source, int star, boolean max, int left) {
            this.source = source;
            this.star = star;
            this.max = max;
            this.left = left;
        }
    }

    private static final Deque<Run> RUNS = new ArrayDeque<>();

    private SvRaidHelperSim() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> RUNS.clear());
    }

    // ------------------------------------------------------------------ commands

    static LiteralArgumentBuilder<CommandSourceStack> logCommand() {
        return Commands.literal("log")
                .then(Commands.literal("on").executes(c -> {
                    CommandSourceStack source = c.getSource();
                    SvRaidHelperBattle.listener = line -> say(source, line);
                    say(source, "Every helper's turn is told here from now on.");
                    return 1;
                }))
                .then(Commands.literal("off").executes(c -> {
                    SvRaidHelperBattle.listener = null;
                    say(c.getSource(), "Helpers' turns are only in the debug log.");
                    return 1;
                }));
    }

    static LiteralArgumentBuilder<CommandSourceStack> reportCommand() {
        return Commands.literal("report").executes(c -> {
            Map<String, SvRaidHelperBattle.Tally> all = new TreeMap<>(SvRaidHelperBattle.TALLIES);
            if (all.isEmpty()) say(c.getSource(), "No helper has battled since the server started.");
            say(c.getSource(), SvRaidHelperBattle.running() + " helper battle(s) running, " + SvRaidHelperBattle.leftOver() + " ended but still in Cobblemon's registry.");
            all.forEach((key, t) -> {
                int star = key.charAt(key.length() - 1) - '1';
                boolean max = key.startsWith("Max");
                double meant = max ? SvRaidHelperBattle.RATE_HIT[star] : SvRaidHelperBattle.RATE_HIT[star] * 20 / SvRaidHelperBattle.RATE_TICKS[star] * SvRaidHelperBattle.DOWNTIME[star];
                double got = max ? t.shared / Math.max(1, t.turns) : t.shared / Math.max(1, t.seconds);
                say(c.getSource(), String.format(Locale.ROOT, "%s stars: %d battle(s), %d turns, %d faint(s), %.1f s a turn. A turn took %.3f of the boss's own HP as shown. "
                                + "Off the raid: %.4f of it a %s a helper, meant %.4f (%+.0f%%)", key, t.battles, t.turns, t.faints, t.seconds / Math.max(1, t.turns),
                        t.shown / Math.max(1, t.turns), got, max ? "turn" : "second up", meant, 100 * (got / meant - 1)));
            });
            for (SvRaidHelperBattle.Bank bank : SvRaidHelperBattle.LAST) {
                if (bank.turns > 0) say(c.getSource(), String.format(Locale.ROOT, "A %s star raid: %d helper turn(s) took %.2f of the boss's own HP off it, meant %.2f (%+.0f%%)",
                        bank.kind, bank.turns, bank.dealt, bank.meant, 100 * (bank.dealt / bank.meant - 1)));
            }
            return all.size();
        });
    }

    static LiteralArgumentBuilder<CommandSourceStack> simCommand() {
        return Commands.literal("sim").then(Commands.argument("stars", StringArgumentType.word())
                .executes(c -> sim(c.getSource(), StringArgumentType.getString(c, "stars"), FIGHTS))
                .then(Commands.argument("fights", IntegerArgumentType.integer(1, 2000))
                        .executes(c -> sim(c.getSource(), StringArgumentType.getString(c, "stars"), IntegerArgumentType.getInteger(c, "fights")))));
    }

    private static int sim(CommandSourceStack source, String stars, int fights) {
        boolean all = stars.equals("all");
        if (!all && !stars.matches("[1-7]")) {
            source.sendFailure(Component.literal("Stars: 1 to 7, or all"));
            return 0;
        }
        for (int star = 0; star < 7; star++) {
            if (!all && star != stars.charAt(0) - '1') continue;
            RUNS.add(new Run(source, star, false, fights));
            RUNS.add(new Run(source, star, true, fights));
        }
        say(source, "Simulating " + RUNS.size() + " batch(es) of " + fights + " helper battle(s), one a tick.");
        return RUNS.size();
    }

    // ------------------------------------------------------------------ the fights

    private static void tick(MinecraftServer server) {
        Run run = RUNS.peek();
        if (run == null) return;
        if (run.left <= 0) {
            RUNS.poll();
            done(run);
            return;
        }
        ServerLevel level = run.source.getLevel();
        try {
            if (run.boss == null) {
                ResourceLocation id = CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(level.getRandom(), level, RaidTier.values()[run.star], null, null, false);
                if (id == null) throw new IllegalStateException("no boss at this star");
                run.boss = CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(id);
            }
            if (!run.boss.isDone()) return;
            RaidBoss boss = run.boss.join().orElse(null);
            run.boss = null;
            run.left--;
            if (boss == null) throw new IllegalStateException("a boss file that didn't load");
            fight(run, level, boss);
        } catch (RuntimeException e) {
            run.boss = null;
            run.failed++;
            if (run.failed == 1) RaidDenPlus.LOGGER.warn("A simulated helper battle failed", e);
            if (run.failed > 20) run.left = 0;
        }
    }

    private static void fight(Run run, ServerLevel level, RaidBoss raidBoss) {
        Pokemon boss = raidBoss.getBossEntity(level, null).getPokemon();
        List<String> foe = SvRaidHelpers.foe(run.max ? MaxRaids.STELLAR : boss.getTeraType().showdownId(), boss.getForm());
        SvRaidHelpers.Helper rolled = SvRaidHelpers.roll(level, run.star + 1, 1, foe).getFirst();
        Pokemon helper = SvRaidHelpers.make(rolled.species(), rolled.level(), rolled.aspects(), foe);
        if (helper == null) throw new IllegalStateException("no helper");
        String tera = boss.getTeraType().showdownId().toLowerCase(Locale.ROOT);
        long from = System.nanoTime();
        String said = RaidShowdown.run("(() => { globalThis.raidDenPlusSim = globalThis.raidDenPlusSim || " + SIM + "; const r = globalThis.raidDenPlusSim.fight("
                + quote(pack(helper)) + ", " + quote(pack(boss)) + ", " + quote(tera.substring(0, 1).toUpperCase(Locale.ROOT) + tera.substring(1)) + ", " + run.max + ", "
                + (run.max ? MAX_TURNS : TERA_TURNS) + ", false); return r.taken.join(',') + '/' + r.faint + '/' + r.strength; })()");
        run.nanos += System.nanoTime() - from;
        if (said == null) throw new IllegalStateException("Showdown gave nothing");
        String[] parts = said.split("/");
        double sum = 0, average = (run.max ? SvRaidHelperBattle.AVERAGE_MAX : SvRaidHelperBattle.AVERAGE_TERA)[run.star];
        double scale = SvRaidHelperBattle.scale(1, average, Double.parseDouble(parts[2]));
        String[] turns = parts[0].split(",");
        for (String turn : turns) {
            double taken = Double.parseDouble(turn);
            sum += taken;
            run.worth += Math.min(SvRaidHelperBattle.MOST, taken * scale);
            if (taken <= 0) run.idle++;
        }
        run.turns += turns.length;
        run.taken += sum;
        run.each.add(sum / turns.length);
        if (!parts[1].equals("0")) run.faints++;
    }

    private static String pack(Pokemon pokemon) {
        return BattleRegistry.INSTANCE.packTeam(List.of(new BattlePokemon(pokemon, pokemon, entity -> Unit.INSTANCE)));
    }

    private static String quote(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ") + "'";
    }

    private static void done(Run run) {
        if (run.turns == 0) {
            say(run.source, (run.star + 1) + " stars: no battle could be simulated (" + run.failed + " failed; see the log)");
            return;
        }
        run.each.sort(null);
        double rate = SvRaidHelperBattle.RATE_HIT[run.star], now = rate * run.worth / run.turns;
        say(run.source, String.format(Locale.ROOT, "%s %d stars, %d battles: an unscaled turn takes %.3f of the boss's own HP (half of helpers between %.2f and %.2f), "
                        + "%.0f%% of turns none, %.1f turns a faint. Off the raid: %.3f %s, old rate %.3f (%+.0f%%). %.1f ms a turn%s", run.max ? "Max" : "Tera", run.star + 1,
                run.each.size(), run.taken / run.turns, run.each.get(run.each.size() / 4), run.each.get(run.each.size() * 3 / 4), 100.0 * run.idle / run.turns,
                run.turns / (double) Math.max(1, run.faints), now, run.max ? "a turn" : "every " + SvRaidHelperBattle.RATE_TICKS[run.star] + " ticks up", rate, 100 * (now / rate - 1),
                run.nanos / 1e6 / run.turns, run.failed > 0 ? ", " + run.failed + " failed" : ""));
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
        RaidDenPlus.LOGGER.info("{}", line);
    }
}
