package dev.raiddenplus.compat;

import com.cobblemon.mod.common.battles.runner.ShowdownService;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Showdown side of a raid played as one shared 4v1 battle (RaidTurns), where raiders wait for each other and moves run in
 * order. Cobblemon Raid Dens already shares the boss's HP across raid battles (its raidboss condition prints -raiddamage and
 * RaidInstance.syncHealth tracks the HP) and its stat stages (its battlesync mixins copy them), so nothing here pools HP or boosts.
 * <p>
 * Cobblemon's battle stream has no command for this, but its default runner (GraalShowdownService) keeps one JavaScript context
 * for every battle. A hook is evaluated into that context once (and again if Showdown reloads) and called by reflection, since
 * GraalVM isn't on the compile classpath. Raid Dens' boss is always alone on p2.
 * <ul>
 * <li>attach adds a running raid battle to a pool (keyed by the boss Pokémon's uuid). From then on, once both sides have chosen,
 *     its go only queues the turn's actions and holds.</li>
 * <li>step runs the next action across all the pool's held battles in Showdown's own order (order, priority, Speed, random ties)
 *     until one produces output. A battle waiting for a mid-turn choice (a forced switch or U-turn) reports wait, and RaidTurns
 *     holds the others until it has chosen.</li>
 * <li>finish ends the turn of every battle whose queue is empty, so everyone's next requests go out together.</li>
 * <li>together runs the boss's next move in every held battle at once, for moves that hit every foe (with Showdown's spread
 *     damage reduction in each, spreadHit) and for every boss move in a Max raid. In the other battles the boss's own stat changes
 *     are skipped, because Raid Dens already copies the first battle's boosts to the rest (BoostInstructionMixin) and they would
 *     otherwise stack.</li>
 * <li>After each action, the boss's own |-damage| and |-heal| lines that Raid Dens' raidboss condition normally strips from a
 *     turn are removed before sending, since the turn now goes out one action at a time.</li>
 * <li>release lets a pool's battles run their own turns again; a held battle finishes its turn straight away. detach does the same
 *     for one battle (an ended one, or one RaidTurns' net takes out). An ended battle is never counted in a pool, so the counts and
 *     steps are the live battles'.</li>
 * <li>target gives a move's target and category, score how much of a battle's foe a move would take (plus 1 for a knockout), and
 *     hit what a move would do outside any battle.</li>
 * </ul>
 * Everything runs on the server thread, which is the thread Cobblemon talks to Showdown on.
 */
public final class RaidShowdown {
    private static final String HOOK = """
            (function () {
              if (globalThis.raidDenPlusRaid) return globalThis.raidDenPlusRaid;
              const pools = new Map();
              const battles = function (id) {
                const out = [];
                for (const [bid, stream] of battleMap) {
                  const b = stream.battle;
                  if (b && b.raidDenPlusPool === id && !b.raidDenPlusFree && !b.ended) out.push([bid, b]);
                }
                return out;
              };
              const bossOf = b => b && b.sides && b.sides[1] ? b.sides[1].pokemon[0] : null;
              const foeOf = function (b) {
                for (const p of b.sides[0].active) if (p && !p.fainted && p.hp > 0) return p;
                return null;
              };
              const stateOf = b => b.ended ? 'ended' : !b.midTurn ? 'idle' : !b.raidDenPlusHeld ? 'wait' : b.queue.peek() ? 'held' : 'done';
              const quiet = function (b) {
                let damaged = false;
                for (let i = b.sentLogPos; i < b.log.length - 2; i++) {
                  if (b.log[i] === '|split|p2' && b.log[i + 1].startsWith('|-damage|p2a:') && b.log[i + 2].startsWith('|-damage|p2a:')) {
                    b.log.splice(i, 3); damaged = true; i--;
                  } else if (b.log[i] === '|split|p2' && b.log[i + 1].startsWith('|-heal|p2a:') && b.log[i + 2].startsWith('|-heal|p2a:')) {
                    b.log.splice(i, 3); i--;
                  }
                }
                const boss = bossOf(b);
                if (damaged && boss && boss.hp === boss.maxhp) boss.hp = Math.max(1, boss.hp - 1);
              };
              const hold = function (battle) {
                if (battle.raidDenPlusGo) return;
                const go = battle.go;
                battle.raidDenPlusGo = go;
                const spread = battle.actions.trySpreadMoveHit;
                battle.actions.trySpreadMoveHit = function (targets, pokemon, move, notActive) {
                  if (this.battle.raidDenPlusSpread && pokemon && pokemon === bossOf(this.battle) && move && move.category !== 'Status') move.spreadHit = true;
                  return spread.call(this, targets, pokemon, move, notActive);
                };
                const boost = battle.boost;
                battle.boost = function (boosts, target) {
                  const on = target || (this.event && this.event.target);
                  if (this.raidDenPlusEcho && on && on === bossOf(this)) return true;
                  return boost.apply(this, arguments);
                };
                battle.go = function () {
                  if (this.turn < 1 || this.ended || this.raidDenPlusFree) return go.apply(this, arguments);
                  this.add('');
                  this.add('t:', Math.floor(Date.now() / 1000));
                  if (this.requestState) this.requestState = '';
                  if (!this.midTurn) {
                    this.queue.insertChoice({ choice: 'beforeTurn' });
                    this.queue.addChoice({ choice: 'residual' });
                    this.midTurn = true;
                  }
                  this.raidDenPlusHeld = true;
                };
              };
              const run = function (b, action, pool, echo) {
                const before = b.log.length;
                b.raidDenPlusSpread = !!(pool && pool.together && pool.spread);
                b.raidDenPlusEcho = !!echo;
                try {
                  b.runAction(action);
                } catch (e) {
                  b.raidDenPlusHeld = false;
                  b.raidDenPlusError = String(e && e.stack || e);
                }
                b.raidDenPlusSpread = false;
                b.raidDenPlusEcho = false;
                try { quiet(b); } catch (e) {}
                if (b.requestState || b.ended) b.raidDenPlusHeld = false;
                const loud = b.log.slice(Math.min(before, b.log.length)).some(l => l && l !== '|' && !l.startsWith('|t:|') && l !== '|upkeep');
                b.sendUpdates();
                return loud || !b.raidDenPlusHeld;
              };
              const describe = (bid, a) => bid.substring(0, 8) + ':' + a.choice + (a.move ? ':' + a.move.id : '') + (a.pokemon && a.pokemon === bossOf(a.pokemon.battle) ? ':boss' : '');
              globalThis.raidDenPlusRaid = {
                attach(battleId, id) {
                  const stream = battleMap.get(battleId);
                  const b = stream && stream.battle;
                  if (!b || b.ended || !bossOf(b)) return 'none';
                  if (!pools.has(id)) pools.set(id, { together: false, spread: false });
                  b.raidDenPlusPool = id;
                  b.raidDenPlusFree = false;
                  hold(b);
                  return 'ok';
                },
                status(id) {
                  return battles(id).map(([bid, b]) => bid + '=' + stateOf(b) + '=' + b.turn + (b.raidDenPlusError ? '=error' : '')).join(';');
                },
                error(battleId) {
                  const s = battleMap.get(battleId);
                  const e = s && s.battle ? s.battle.raidDenPlusError : '';
                  if (s && s.battle) s.battle.raidDenPlusError = '';
                  return e || '';
                },
                step(id) {
                  const pool = pools.get(id);
                  const list = battles(id).filter(([, b]) => stateOf(b) === 'held');
                  let out = '';
                  for (let guard = 0; guard < 64; guard++) {
                    let best = null, ties = 0;
                    for (const e of list) {
                      const b = e[1];
                      if (!b.raidDenPlusHeld || b.ended) continue;
                      const a = b.queue.peek();
                      if (!a) continue;
                      if (!best) { best = e; ties = 1; continue; }
                      const d = b.comparePriority(a, best[1].queue.peek());
                      if (d < 0) { best = e; ties = 1; }
                      else if (d === 0 && Math.random() * ++ties < 1) best = e;
                    }
                    if (!best) return out;
                    const [bid, b] = best;
                    const action = b.queue.shift();
                    const together = pool && pool.together && action.choice === 'move' && action.pokemon && action.pokemon === bossOf(b);
                    const loud = run(b, action, together ? pool : null);
                    out = describe(bid, action);
                    if (together) {
                      for (const [ob, o] of list) {
                        if (o === b || !o.raidDenPlusHeld || o.ended) continue;
                        const i = o.queue.list.findIndex(x => x.choice === 'move' && x.pokemon && x.pokemon === bossOf(o));
                        if (i < 0) continue;
                        const x = o.queue.list.splice(i, 1)[0];
                        run(o, x, pool, true);
                        out += ',' + describe(ob, x);
                      }
                      pool.together = false;
                      pool.spread = false;
                      return out;
                    }
                    if (loud) return out;
                  }
                  return out;
                },
                finish(id) {
                  let n = 0;
                  for (const [, b] of battles(id)) {
                    if (stateOf(b) !== 'done') continue;
                    b.raidDenPlusHeld = false;
                    try {
                      b.nextTurn();
                    } catch (e) {
                      b.raidDenPlusError = String(e && e.stack || e);
                    }
                    b.midTurn = false;
                    b.queue.clear();
                    b.sendUpdates();
                    n++;
                  }
                  const pool = pools.get(id);
                  if (pool) { pool.together = false; pool.spread = false; }
                  return String(n);
                },
                together(id, spread) {
                  const p = pools.get(id);
                  if (p) { p.together = true; p.spread = !!spread; }
                  return 'ok';
                },
                detach(battleId) {
                  const s = battleMap.get(battleId);
                  const b = s && s.battle;
                  if (!b || b.raidDenPlusFree || !b.raidDenPlusPool) return 'none';
                  b.raidDenPlusFree = true;
                  if (!b.ended && b.midTurn && b.raidDenPlusHeld) {
                    b.raidDenPlusHeld = false;
                    try { b.raidDenPlusGo.call(b); } catch (e) { b.raidDenPlusError = String(e && e.stack || e); }
                    b.sendUpdates();
                  }
                  return 'ok';
                },
                release(id) {
                  let n = 0;
                  for (const [, b] of battles(id)) {
                    b.raidDenPlusFree = true;
                    n++;
                    if (!b.ended && b.midTurn && b.raidDenPlusHeld) {
                      b.raidDenPlusHeld = false;
                      try { b.raidDenPlusGo.call(b); } catch (e) { b.raidDenPlusError = String(e && e.stack || e); }
                      b.sendUpdates();
                    }
                  }
                  pools.delete(id);
                  return String(n);
                },
                target(moveId) {
                  const m = Dex.moves.get(moveId);
                  return m && m.exists ? m.target + '/' + m.category : '';
                },
                score(battleId, moveId) {
                  const s = battleMap.get(battleId);
                  const b = s && s.battle;
                  if (!b) return '0';
                  const p = bossOf(b), foe = foeOf(b);
                  if (!p || !foe) return '0';
                  const move = b.dex.getActiveMove(moveId);
                  if (!move || !move.exists || move.category === 'Status') return '0';
                  let dmg = 0;
                  try { dmg = b.actions.getDamage(p, foe, move, true); } catch (e) { dmg = 0; }
                  if (typeof dmg !== 'number' || isNaN(dmg)) dmg = 0;
                  return String(Math.min(dmg / Math.max(1, foe.hp), 1) + (dmg >= foe.hp ? 1 : 0));
                },
                hit(moveId, max, targetTypes, userTypes) {
                  const m = Dex.moves.get(moveId);
                  if (!m || !m.exists || m.category === 'Status') return '';
                  const cap = t => t.charAt(0).toUpperCase() + t.slice(1).toLowerCase();
                  const tt = String(targetTypes).split(',').filter(t => t).map(cap);
                  const ut = String(userTypes).split(',').filter(t => t).map(cap);
                  const power = max && m.maxMove && m.maxMove.basePower ? m.maxMove.basePower : m.basePower;
                  const effect = !Dex.getImmunity(m.type, tt) ? 0 : Math.pow(2, Dex.getEffectiveness(m.type, tt));
                  return power + '/' + m.type + '/' + m.category + '/' + effect + '/' + (ut.includes(m.type) ? 1 : 0);
                }
              };
              return globalThis.raidDenPlusRaid;
            })()
            """;

    private static @Nullable Object installedFor;
    private static @Nullable Object hook;
    private static @Nullable Method invokeMember, asString, getContext;
    private static @Nullable Class<?> serviceType;
    private static boolean warned;

    private RaidShowdown() {
    }

    public static boolean available() {
        return hook() != null;
    }

    /** Whether the hook had to be installed again since the last call, because Showdown was reloaded. */
    public static boolean reinstalled() {
        Object before = installedFor;
        hook();
        return installedFor != before;
    }

    /** Adds this running battle to the pool; it is held from its next go. False when Showdown doesn't have it or it has no boss. */
    public static boolean attach(String battleId, String pool) {
        return "ok".equals(call("attach", battleId, pool));
    }

    /** The state of each of the pool's battles: battle id to [id, idle|wait|held|done|ended, turn, optional error]. */
    public static Map<String, String[]> status(String pool) {
        Map<String, String[]> out = new LinkedHashMap<>();
        String text = call("status", pool);
        if (text == null || text.isEmpty()) return out;
        for (String entry : text.split(";")) {
            String[] parts = entry.split("=");
            if (parts.length >= 3) out.put(parts[0], parts);
        }
        return out;
    }

    public static String error(String battleId) {
        return text("error", battleId);
    }

    /** Runs the round's next action, and any silent ones before it, across the pool's held battles. Returns what ran. */
    public static String step(String pool) {
        return text("step", pool);
    }

    /** Ends the round in every battle whose queue is empty. Returns how many. */
    public static int finish(String pool) {
        return number(call("finish", pool));
    }

    public static void together(String pool, boolean spread) {
        call("together", pool, spread);
    }

    /** Lets this one battle run its own turns again, out of its pool (an ended battle, or one RaidTurns' net takes out). */
    public static void detach(String battleId) {
        call("detach", battleId);
    }

    /** Lets the pool's battles run their own turns again. Returns how many there were. */
    public static int release(String pool) {
        return number(call("release", pool));
    }

    /** A move's Showdown target and category ("allAdjacentFoes/Special"), or "" when it isn't known. */
    public static String target(String moveId) {
        return text("target", moveId);
    }

    /**
     * What a move would do outside any battle, used for the boss hitting a helper's Pokémon (SvRaidHelpers). Returns
     * "power/Type/Category/effectiveness/stab", using the Max Move's power when max is set and effectiveness 0 for an immunity, or
     * "" for a status move or one Showdown doesn't know. Types are comma-separated.
     */
    public static String hit(String moveId, boolean max, String targetTypes, String userTypes) {
        return text("hit", moveId, max, targetTypes, userTypes);
    }

    public static double score(String battleId, String moveId) {
        String text = call("score", battleId, moveId);
        try {
            return text == null ? 0 : Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int number(@Nullable String text) {
        try {
            return text == null ? -1 : Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String text(String member, Object... args) {
        String text = call(member, args);
        return text == null ? "" : text;
    }

    private static @Nullable String call(String member, Object... args) {
        Object target = hook();
        if (target == null) return null;
        try {
            Object result = invokeMember.invoke(target, member, args);
            return (String) asString.invoke(result);
        } catch (ReflectiveOperationException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Shared raid turn call {} failed in Showdown", member, e);
            return null;
        }
    }

    private static @Nullable Object hook() {
        try {
            ShowdownService service = ShowdownService.Companion.getService();
            if (service.getClass() != serviceType) {
                try {
                    getContext = service.getClass().getMethod("getContext");
                } catch (NoSuchMethodException e) {
                    if (!warned) RaidDenPlus.LOGGER.warn("Showdown runner {} has no script context: raids stay one battle each", service.getClass().getName());
                    warned = true;
                    return null;
                }
                serviceType = service.getClass();
            }
            Object context = getContext.invoke(service);
            if (context == null) return null;
            if (context != installedFor || hook == null) {
                Method eval = context.getClass().getMethod("eval", String.class, CharSequence.class);
                Object value = eval.invoke(context, "js", HOOK);
                invokeMember = value.getClass().getMethod("invokeMember", String.class, Object[].class);
                asString = value.getClass().getMethod("asString");
                hook = value;
                installedFor = context;
            }
            return hook;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.error("Couldn't put the shared turn hook into Showdown", e);
            warned = true;
            return null;
        }
    }
}
