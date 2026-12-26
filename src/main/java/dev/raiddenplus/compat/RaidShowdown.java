package dev.raiddenplus.compat;

import com.cobblemon.mod.common.battles.runner.ShowdownService;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Showdown side of a raid played as one shared battle. */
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
              const SCREENS = ['reflect', 'lightscreen'];
              const putUp = function (b, screen, turns) {
                const side = b.sides[0], p = foeOf(b);
                if (!p) return;
                if (!side.sideConditions[screen]) side.sideConditions[screen] = { id: screen, target: side, source: p, sourceSlot: p.getSlot(), duration: turns };
                b.raidDenPlusCheered = b.raidDenPlusCheered || {};
                b.raidDenPlusCheered[screen] = true;
              };
              const screensDown = function (b) {
                if (!b.raidDenPlusCheered) return;
                for (let i = b.sentLogPos; i < b.log.length; i++) {
                  if (!b.log[i].startsWith('|-sideend|p1')) continue;
                  const what = b.toID(String(b.log[i].split('|')[3]).replace('move:', '')), screen = SCREENS.find(id => id === what);
                  if (!screen || !b.raidDenPlusCheered[screen]) continue;
                  for (const [, o] of battles(b.raidDenPlusPool)) {
                    if (!o.raidDenPlusCheered || !o.raidDenPlusCheered[screen]) continue;
                    o.raidDenPlusCheered[screen] = false;
                    if (o !== b) delete o.sides[0].sideConditions[screen];
                  }
                }
              };
              const quiet = function (b) {
                screensDown(b);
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
              const power = function (b, p, boss, id) {
                const move = b.dex.getActiveMove(id);
                if (!move || !move.exists || move.category === 'Status' || move.ohko) return 0;
                let dmg = 0;
                move.willCrit = false;
                try {
                  b.singleEvent('ModifyType', move, null, p, boss, move, move);
                  b.runEvent('ModifyType', p, boss, move, move);
                  dmg = b.actions.getDamage(p, boss, move, true);
                } catch (e) { dmg = 0; }
                if (typeof dmg !== 'number' || isNaN(dmg)) return 0;
                dmg *= Array.isArray(move.multihit) ? 3 : move.multihit || 1;
                if (typeof move.accuracy === 'number') dmg *= move.accuracy / 100;
                return dmg / Math.max(1, boss.baseMaxhp || boss.maxhp);
              };
              const WEATHER = {
                sunnyday: { type: 'Fire', moves: ['solarbeam', 'solarblade', 'synthesis', 'morningsun', 'moonlight', 'growth'],
                  abilities: ['chlorophyll', 'solarpower', 'flowergift', 'leafguard', 'harvest', 'protosynthesis', 'orichalcumpulse'] },
                raindance: { type: 'Water', moves: ['thunder', 'hurricane', 'bleakwindstorm', 'wildboltstorm', 'sandsearstorm', 'electroshot'],
                  abilities: ['swiftswim', 'raindish', 'hydration', 'dryskin'] },
                sandstorm: { body: 'Rock', hurts: true, moves: ['shoreup'], abilities: ['sandrush', 'sandforce', 'sandveil'] },
                hail: { body: 'Ice', hurts: true, moves: ['blizzard', 'auroraveil'], abilities: ['slushrush', 'icebody', 'snowcloak', 'iceface'] },
                snow: { body: 'Ice', moves: ['blizzard', 'auroraveil'], abilities: ['slushrush', 'icebody', 'snowcloak', 'iceface'] }
              };
              const gains = function (b, q, w) {
                if (w.abilities.includes(q.ability) || w.body && q.hasType(w.body)) return true;
                return q.moveSlots.some(s => {
                  const m = b.dex.moves.get(s.id);
                  return w.moves.includes(m.id) || w.type && m.category !== 'Status' && m.type === w.type;
                });
              };
              const weatherHelps = function (b, boss, name) {
                let id = b.toID(name);
                if (id === 'snowscape') id = 'snow';
                const w = WEATHER[id];
                if (!w) return true;
                if (b.field.weather === id || gains(b, boss, w)) return false;
                let good = w.hurts && boss.runStatusImmunity(id, false) ? 1 : 0, bad = 0;
                for (const [, stream] of battleMap) {
                  const o = stream.battle, at = bossOf(o);
                  const q = at && !o.ended && at.uuid === boss.uuid ? foeOf(o) : null;
                  if (!q) continue;
                  if (gains(o, q, w)) good++;
                  else if (w.hurts && q.runStatusImmunity(id, false)) bad++;
                }
                return good > bad;
              };
              const works = function (b, p, boss, id) {
                const move = b.dex.moves.get(id);
                if (!move || !move.exists) return false;
                if (move.category === 'Status' && move.weather) {
                  try { return weatherHelps(b, boss, move.weather); } catch (e) { return true; }
                }
                if (move.category !== 'Status' || !['normal', 'any', 'allAdjacentFoes', 'allAdjacent', 'adjacentFoe'].includes(move.target)) return true;
                try {
                  if (move.ignoreImmunity === false && !boss.runImmunity(move.type, false)) return false;
                  if (move.status) return !boss.status && boss.runStatusImmunity(move.status, false);
                  if (move.volatileStatus) return !boss.volatiles[move.volatileStatus];
                } catch (e) {}
                return true;
              };
              globalThis.raidDenPlusRaid = {
                attach(battleId, id) {
                  const stream = battleMap.get(battleId);
                  const b = stream && stream.battle;
                  if (!b || b.ended || !bossOf(b)) return 'none';
                  if (!pools.has(id)) pools.set(id, { together: false, spread: false });
                  b.raidDenPlusPool = id;
                  b.raidDenPlusFree = false;
                  hold(b);
                  for (const [, o] of battles(id)) {
                    for (const screen of SCREENS) {
                      const up = o !== b && o.raidDenPlusCheered && o.raidDenPlusCheered[screen] && o.sides[0].sideConditions[screen];
                      if (up) putUp(b, screen, up.duration);
                    }
                  }
                  return 'ok';
                },
                cheer(id, what, ask) {
                  const [kind, stat, stages] = String(what).split(':');
                  const list = battles(id).filter(([, b]) => foeOf(b)).map(([, b]) => b);
                  if (SCREENS.includes(kind)) {
                    if (!list.length || list.some(b => b.sides[0].sideConditions[kind])) return '0';
                    if (ask) return String(list.length);
                    const first = list[0];
                    if (!first.sides[0].addSideCondition(kind, foeOf(first))) return '0';
                    const turns = first.sides[0].sideConditions[kind].duration = 5;
                    for (const b of list) putUp(b, kind, turns);
                    first.sendUpdates();
                    return String(list.length);
                  }
                  let n = 0;
                  for (const b of list) {
                    const p = foeOf(b);
                    if (kind === 'heal') {
                      if (p.hp >= p.maxhp) continue;
                      if (!ask && p.heal(p.maxhp)) b.add('-heal', p, p.getHealth);
                    } else if (kind === 'status') {
                      if (!p.status) continue;
                      if (!ask) p.cureStatus();
                    } else if (stat === 'crit') {
                      const had = p.volatiles['raiddenpluscheercrit'];
                      if (had && had.layers >= 3) continue;
                      if (!ask && p.addVolatile('raiddenpluscheercrit', p)) b.add('-start', p, 'move: Focus Energy');
                    } else {
                      if (!(p.boosts[stat] < 6)) continue;
                      const by = ask ? 0 : p.boostBy({ [stat]: Number(stages) });
                      if (by) b.add('-boost', p, stat, by, '[raidcheer] 1');
                    }
                    n++;
                    if (!ask) b.sendUpdates();
                  }
                  return String(n);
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
                    if (action.choice === 'residual') {
                      let any = run(b, action, null);
                      out = describe(bid, action);
                      for (const [ob, o] of list) {
                        const x = o !== b && o.raidDenPlusHeld && !o.ended ? o.queue.peek() : null;
                        if (!x || x.choice !== 'residual') continue;
                        o.queue.shift();
                        if (run(o, x, null)) any = true;
                        out += ',' + describe(ob, x);
                      }
                      if (any) return out;
                      continue;
                    }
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
                lost(battleId) {
                  const s = battleMap.get(battleId);
                  if (!s || !s.battle) return 'gone';
                  const unread = s.buf.length;
                  if (unread && globalThis.raidDenPlusListen) {
                    globalThis.raidDenPlusListen(battleId);
                    return 'unread ' + unread;
                  }
                  return s.battle.ended ? 'ended' : '';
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
                best(battleId, moveIds, plain) {
                  const s = battleMap.get(battleId);
                  const b = s && s.battle;
                  const p = b && foeOf(b), boss = bossOf(b);
                  if (!p || !boss) return '';
                  let best = '', most = 0;
                  const had = [p.boosts, boss.boosts];
                  if (plain) { p.boosts = Object.fromEntries(Object.keys(p.boosts).map(k => [k, 0])); boss.boosts = Object.fromEntries(Object.keys(boss.boosts).map(k => [k, 0])); }
                  try {
                    for (const id of String(moveIds).split(',')) {
                      const took = power(b, p, boss, id);
                      if (took > most) { most = took; best = id; }
                    }
                  } finally {
                    if (plain) { p.boosts = had[0]; boss.boosts = had[1]; }
                  }
                  return best ? best + '/' + most : '';
                },
                rate(battleId, moveIds) {
                  const s = battleMap.get(battleId);
                  const b = s && s.battle;
                  const p = b && foeOf(b), boss = bossOf(b);
                  if (!p || !boss) return '';
                  return String(moveIds).split(',').map(id => id + '/' + (works(b, p, boss, id) ? power(b, p, boss, id) : -1)).join(',');
                },
                types(battleId) {
                  const s = battleMap.get(battleId);
                  const boss = bossOf(s && s.battle);
                  return boss ? boss.getTypes().join('/') : '';
                },
                hits(moveIds, types) {
                  const foe = String(types).split('/').map(type => Dex.types.get(type).name);
                  return String(moveIds).split(',').map(id => {
                    const move = Dex.moves.get(id);
                    if (!move || !move.exists || move.category === 'Status') return 0;
                    if (!move.ignoreImmunity && !Dex.getImmunity(move.type, foe)) return 0;
                    return Math.pow(2, foe.reduce((sum, type) => sum + Dex.getEffectiveness(move.type, type), 0));
                  }).join(',');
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

    public static boolean reinstalled() {
        Object before = installedFor;
        hook();
        return installedFor != before;
    }

    public static boolean attach(String battleId, String pool) {
        return "ok".equals(call("attach", battleId, pool));
    }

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

    public static String step(String pool) {
        return text("step", pool);
    }

    public static int finish(String pool) {
        return number(call("finish", pool));
    }

    public static void together(String pool, boolean spread) {
        call("together", pool, spread);
    }

    static int cheer(String pool, String what, boolean ask) {
        return number(call("cheer", pool, what, ask));
    }

    static String knockOut(String battleId) {
        return String.valueOf(run("(() => { const s = battleMap.get('" + battleId
                + "'), b = s && s.battle; const p = b && b.sides[0].active[0]; "
                + "if (!p || p.fainted) return 'nothing to knock out'; p.faint(); b.faintMessages(); b.sendUpdates(); return p.name; })()"));
    }

    static String hurt(List<String> battleIds) {
        return String.valueOf(run("'" + String.join(",", battleIds)
                + "'.split(',').map(id => { const s = battleMap.get(id), b = s && s.battle; "
                + "const p = b && b.sides[0].active[0]; if (!p || p.fainted) return '-'; p.damage(Math.floor(p.hp / 2)); b.add('-damage', p, p.getHealth); "
                + "p.setStatus('brn', p, null, true); b.sendUpdates(); return p.name; }).join(', ')"));
    }

    static String lost(String battleId) {
        return text("lost", battleId);
    }

    public static void detach(String battleId) {
        call("detach", battleId);
    }

    public static int release(String pool) {
        return number(call("release", pool));
    }

    public static String target(String moveId) {
        return text("target", moveId);
    }

    static String best(String battleId, String moveIds, boolean plain) {
        return text("best", battleId, moveIds, plain);
    }

    static Map<String, Double> rate(String battleId, List<String> moveIds) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (moveIds.isEmpty()) return out;
        for (String each : text("rate", battleId, String.join(",", moveIds)).split(",")) {
            int at = each.indexOf('/');
            if (at > 0) out.put(each.substring(0, at), decimal(each.substring(at + 1)));
        }
        return out;
    }

    static String types(String battleId) {
        return text("types", battleId);
    }

    static double @Nullable [] hits(List<String> moveIds, List<String> types) {
        if (moveIds.isEmpty() || types.isEmpty()) return null;
        String[] said = text("hits", String.join(",", moveIds), String.join("/", types)).split(",");
        if (said.length != moveIds.size()) return null;
        double[] out = new double[said.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = decimal(said[i]);
        }
        return out;
    }

    static @Nullable String run(String script) {
        if (hook() == null) return null;
        try {
            Object value = installedFor.getClass().getMethod("eval", String.class, CharSequence.class).invoke(installedFor, "js", script);
            return (String) asString.invoke(value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("A script failed in Showdown", e);
            return null;
        }
    }

    public static double score(String battleId, String moveId) {
        return decimal(call("score", battleId, moveId));
    }

    private static double decimal(@Nullable String text) {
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
                    if (!warned) {
                        RaidDenPlus.LOGGER.warn("Showdown runner {} has no script context: raids stay one battle each",
                                service.getClass().getName());
                    }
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
