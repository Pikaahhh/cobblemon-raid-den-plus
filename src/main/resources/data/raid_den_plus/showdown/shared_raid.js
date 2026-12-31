(function () {
  if (globalThis.raidDenPlusRaid) return globalThis.raidDenPlusRaid;
  const pools = new Map();
  const getBattles = function (poolId) {
    const found = [];
    for (const [battleId, stream] of battleMap) {
      const battle = stream.battle;
      if (battle && battle.raidDenPlusPool === poolId && !battle.raidDenPlusFree && !battle.ended) found.push([battleId, battle]);
    }
    return found;
  };
  const getBoss = battle => battle && battle.sides && battle.sides[1] ? battle.sides[1].pokemon[0] : null;
  const getRaider = function (battle) {
    for (const pokemon of battle.sides[0].active) if (pokemon && !pokemon.fainted && pokemon.hp > 0) return pokemon;
    return null;
  };
  const getState = function (battle) {
    if (battle.ended) return 'ended';
    if (!battle.midTurn) return 'idle';
    if (!battle.raidDenPlusHeld) return 'wait';
    return battle.queue.peek() ? 'held' : 'done';
  };
  const SCREENS = ['reflect', 'lightscreen'];
  const addScreen = function (battle, screen, turns) {
    const side = battle.sides[0], pokemon = getRaider(battle);
    if (!pokemon) return;
    if (!side.sideConditions[screen]) side.sideConditions[screen] = { id: screen, target: side, source: pokemon, sourceSlot: pokemon.getSlot(), duration: turns };
    battle.raidDenPlusCheered = battle.raidDenPlusCheered || {};
    battle.raidDenPlusCheered[screen] = true;
  };
  const endScreens = function (battle) {
    if (!battle.raidDenPlusCheered) return;
    for (let i = battle.sentLogPos; i < battle.log.length; i++) {
      if (!battle.log[i].startsWith('|-sideend|p1')) continue;
      const endedId = battle.toID(String(battle.log[i].split('|')[3]).replace('move:', '')), screen = SCREENS.find(id => id === endedId);
      if (!screen || !battle.raidDenPlusCheered[screen]) continue;
      for (const [, other] of getBattles(battle.raidDenPlusPool)) {
        if (!other.raidDenPlusCheered || !other.raidDenPlusCheered[screen]) continue;
        other.raidDenPlusCheered[screen] = false;
        if (other !== battle) delete other.sides[0].sideConditions[screen];
      }
    }
  };
  // Damage and healing on the boss comes from Raid Dens so Showdown's own lines about it get taken out
  const cleanLog = function (battle) {
    endScreens(battle);
    let damaged = false;
    for (let i = battle.sentLogPos; i < battle.log.length - 2; i++) {
      if (battle.log[i] === '|split|p2' && battle.log[i + 1].startsWith('|-damage|p2a:') && battle.log[i + 2].startsWith('|-damage|p2a:')) {
        battle.log.splice(i, 3);
        damaged = true;
        i--;
      } else if (battle.log[i] === '|split|p2' && battle.log[i + 1].startsWith('|-heal|p2a:') && battle.log[i + 2].startsWith('|-heal|p2a:')) {
        battle.log.splice(i, 3);
        i--;
      }
    }
    const boss = getBoss(battle);
    if (damaged && boss && boss.hp === boss.maxhp) boss.hp = Math.max(1, boss.hp - 1);
  };
  // Showdown normally plays the whole turn at once. This stops it so step can play one action at a time
  const holdTurns = function (battle) {
    if (battle.raidDenPlusGo) return;
    const go = battle.go;
    battle.raidDenPlusGo = go;
    const spread = battle.actions.trySpreadMoveHit;
    battle.actions.trySpreadMoveHit = function (targets, pokemon, move, notActive) {
      if (this.battle.raidDenPlusSpread && pokemon && pokemon === getBoss(this.battle) && move && move.category !== 'Status') move.spreadHit = true;
      return spread.call(this, targets, pokemon, move, notActive);
    };
    const boost = battle.boost;
    battle.boost = function (boosts, target) {
      const boosted = target || (this.event && this.event.target);
      if (this.raidDenPlusEcho && boosted && boosted === getBoss(this)) return true;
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
  const runAction = function (battle, action, pool, isEcho) {
    const before = battle.log.length;
    battle.raidDenPlusSpread = !!(pool && pool.together && pool.spread);
    battle.raidDenPlusEcho = !!isEcho;
    try {
      battle.runAction(action);
    } catch (error) {
      battle.raidDenPlusHeld = false;
      battle.raidDenPlusError = String(error && error.stack || error);
    }
    battle.raidDenPlusSpread = false;
    battle.raidDenPlusEcho = false;
    try {
      cleanLog(battle);
    } catch (error) {}
    if (battle.requestState || battle.ended) battle.raidDenPlusHeld = false;
    const saidAnything = battle.log.slice(Math.min(before, battle.log.length)).some(line => line && line !== '|' && !line.startsWith('|t:|') && line !== '|upkeep');
    battle.sendUpdates();
    return saidAnything || !battle.raidDenPlusHeld;
  };
  const describeAction = function (battleId, action) {
    let text = battleId.substring(0, 8) + ':' + action.choice;
    if (action.move) text += ':' + action.move.id;
    if (action.pokemon && action.pokemon === getBoss(action.pokemon.battle)) text += ':boss';
    return text;
  };
  const guessDamage = function (battle, attacker, boss, moveId) {
    const move = battle.dex.getActiveMove(moveId);
    if (!move || !move.exists || move.category === 'Status' || move.ohko) return 0;
    let damage = 0;
    move.willCrit = false;
    boss.eatItem = () => false; // Or just asking would eat its berry
    try {
      battle.singleEvent('ModifyType', move, null, attacker, boss, move, move);
      battle.runEvent('ModifyType', attacker, boss, move, move);
      damage = battle.actions.getDamage(attacker, boss, move, true);
    } catch (error) {
      damage = 0;
    }
    delete boss.eatItem;
    if (typeof damage !== 'number' || isNaN(damage)) return 0;
    damage *= Array.isArray(move.multihit) ? 3 : move.multihit || 1;
    if (typeof move.accuracy === 'number') damage *= move.accuracy / 100;
    return damage / Math.max(1, boss.baseMaxhp || boss.maxhp);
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
  const likesWeather = function (battle, pokemon, weather) {
    if (weather.abilities.includes(pokemon.ability) || weather.body && pokemon.hasType(weather.body)) return true;
    return pokemon.moveSlots.some(slot => {
      const move = battle.dex.moves.get(slot.id);
      return weather.moves.includes(move.id) || weather.type && move.category !== 'Status' && move.type === weather.type;
    });
  };
  const weatherHelps = function (battle, boss, name) {
    let weatherId = battle.toID(name);
    if (weatherId === 'snowscape') weatherId = 'snow';
    const weather = WEATHER[weatherId];
    if (!weather) return true;
    if (battle.field.weather === weatherId || likesWeather(battle, boss, weather)) return false;
    let helped = weather.hurts && boss.runStatusImmunity(weatherId, false) ? 1 : 0, hurt = 0;
    for (const [, stream] of battleMap) {
      const other = stream.battle, otherBoss = getBoss(other);
      const raider = otherBoss && !other.ended && otherBoss.uuid === boss.uuid ? getRaider(other) : null;
      if (!raider) continue;
      if (likesWeather(other, raider, weather)) helped++;
      else if (weather.hurts && raider.runStatusImmunity(weatherId, false)) hurt++;
    }
    return helped > hurt;
  };
  const isUseful = function (battle, attacker, boss, moveId) {
    const move = battle.dex.moves.get(moveId);
    if (!move || !move.exists) return false;
    if (move.category === 'Status' && move.weather) {
      try {
        return weatherHelps(battle, boss, move.weather);
      } catch (error) {
        return true;
      }
    }
    if (move.category !== 'Status' || !['normal', 'any', 'allAdjacentFoes', 'allAdjacent', 'adjacentFoe'].includes(move.target)) return true;
    try {
      if (move.ignoreImmunity === false && !boss.runImmunity(move.type, false)) return false;
      if (move.status) return !boss.status && boss.runStatusImmunity(move.status, false);
      if (move.volatileStatus) return !boss.volatiles[move.volatileStatus];
    } catch (error) {}
    return true;
  };
  // RaidShowdown calls these by name
  globalThis.raidDenPlusRaid = {
    attach(battleId, poolId) {
      const stream = battleMap.get(battleId);
      const battle = stream && stream.battle;
      if (!battle || battle.ended || !getBoss(battle)) return 'none';
      if (!pools.has(poolId)) pools.set(poolId, { together: false, spread: false });
      battle.raidDenPlusPool = poolId;
      battle.raidDenPlusFree = false;
      holdTurns(battle);
      for (const [, other] of getBattles(poolId)) {
        for (const screen of SCREENS) {
          const condition = other !== battle && other.raidDenPlusCheered && other.raidDenPlusCheered[screen] && other.sides[0].sideConditions[screen];
          if (condition) addScreen(battle, screen, condition.duration);
        }
      }
      return 'ok';
    },
    cheer(poolId, cheer, onlyCheck) {
      const [kind, stat, stages] = String(cheer).split(':');
      const raidBattles = getBattles(poolId).filter(([, battle]) => getRaider(battle)).map(([, battle]) => battle);
      if (SCREENS.includes(kind)) {
        if (!raidBattles.length || raidBattles.some(battle => battle.sides[0].sideConditions[kind])) return '0';
        if (onlyCheck) return String(raidBattles.length);
        const first = raidBattles[0];
        if (!first.sides[0].addSideCondition(kind, getRaider(first))) return '0';
        const turns = first.sides[0].sideConditions[kind].duration = 5;
        for (const battle of raidBattles) addScreen(battle, kind, turns);
        first.sendUpdates();
        return String(raidBattles.length);
      }
      let count = 0;
      for (const battle of raidBattles) {
        const pokemon = getRaider(battle);
        if (kind === 'heal') {
          if (pokemon.hp >= pokemon.maxhp) continue;
          if (!onlyCheck && pokemon.heal(pokemon.maxhp)) battle.add('-heal', pokemon, pokemon.getHealth);
        } else if (kind === 'status') {
          if (!pokemon.status) continue;
          if (!onlyCheck) pokemon.cureStatus();
        } else if (stat === 'crit') {
          const crit = pokemon.volatiles['raiddenpluscheercrit'];
          if (crit && crit.layers >= 3) continue;
          if (!onlyCheck && pokemon.addVolatile('raiddenpluscheercrit', pokemon)) battle.add('-start', pokemon, 'move: Focus Energy');
        } else {
          if (!(pokemon.boosts[stat] < 6)) continue;
          const raised = onlyCheck ? 0 : pokemon.boostBy({ [stat]: Number(stages) });
          if (raised) battle.add('-boost', pokemon, stat, raised, '[raidcheer] 1');
        }
        count++;
        if (!onlyCheck) battle.sendUpdates();
      }
      return String(count);
    },
    status(poolId) {
      return getBattles(poolId).map(([battleId, battle]) => battleId + '=' + getState(battle) + '=' + battle.turn + (battle.raidDenPlusError ? '=error' : '')).join(';');
    },
    error(battleId) {
      const stream = battleMap.get(battleId);
      const message = stream && stream.battle ? stream.battle.raidDenPlusError : '';
      if (stream && stream.battle) stream.battle.raidDenPlusError = '';
      return message || '';
    },
    step(poolId) {
      const pool = pools.get(poolId);
      const held = getBattles(poolId).filter(([, battle]) => getState(battle) === 'held');
      let done = '';
      for (let tries = 0; tries < 64; tries++) {
        let next = null, ties = 0;
        for (const entry of held) {
          const battle = entry[1];
          if (!battle.raidDenPlusHeld || battle.ended) continue;
          const queued = battle.queue.peek();
          if (!queued) continue;
          if (!next) {
            next = entry;
            ties = 1;
            continue;
          }
          const order = battle.comparePriority(queued, next[1].queue.peek());
          if (order < 0) {
            next = entry;
            ties = 1;
          } else if (order === 0 && Math.random() * ++ties < 1) next = entry;
        }
        if (!next) return done;
        const [battleId, battle] = next;
        const action = battle.queue.shift();
        if (action.choice === 'residual') {
          let saidAnything = runAction(battle, action, null);
          done = describeAction(battleId, action);
          for (const [otherId, other] of held) {
            const otherAction = other !== battle && other.raidDenPlusHeld && !other.ended ? other.queue.peek() : null;
            if (!otherAction || otherAction.choice !== 'residual') continue;
            other.queue.shift();
            if (runAction(other, otherAction, null)) saidAnything = true;
            done += ',' + describeAction(otherId, otherAction);
          }
          if (saidAnything) return done;
          continue;
        }
        const together = pool && pool.together && action.choice === 'move' && action.pokemon && action.pokemon === getBoss(battle);
        const saidAnything = runAction(battle, action, together ? pool : null);
        done = describeAction(battleId, action);
        if (together) {
          for (const [otherId, other] of held) {
            if (other === battle || !other.raidDenPlusHeld || other.ended) continue;
            const index = other.queue.list.findIndex(otherAction => otherAction.choice === 'move' && otherAction.pokemon && otherAction.pokemon === getBoss(other));
            if (index < 0) continue;
            const otherAction = other.queue.list.splice(index, 1)[0];
            runAction(other, otherAction, pool, true);
            done += ',' + describeAction(otherId, otherAction);
          }
          pool.together = false;
          pool.spread = false;
          return done;
        }
        if (saidAnything) return done;
      }
      return done;
    },
    finish(poolId) {
      let count = 0;
      for (const [, battle] of getBattles(poolId)) {
        if (getState(battle) !== 'done') continue;
        battle.raidDenPlusHeld = false;
        try {
          battle.nextTurn();
        } catch (error) {
          battle.raidDenPlusError = String(error && error.stack || error);
        }
        battle.midTurn = false;
        battle.queue.clear();
        battle.sendUpdates();
        count++;
      }
      const pool = pools.get(poolId);
      if (pool) {
        pool.together = false;
        pool.spread = false;
      }
      return String(count);
    },
    together(poolId, spread) {
      const pool = pools.get(poolId);
      if (pool) {
        pool.together = true;
        pool.spread = !!spread;
      }
      return 'ok';
    },
    detach(battleId) {
      const stream = battleMap.get(battleId);
      const battle = stream && stream.battle;
      if (!battle || battle.raidDenPlusFree || !battle.raidDenPlusPool) return 'none';
      battle.raidDenPlusFree = true;
      if (!battle.ended && battle.midTurn && battle.raidDenPlusHeld) {
        battle.raidDenPlusHeld = false;
        try {
          battle.raidDenPlusGo.call(battle);
        } catch (error) {
          battle.raidDenPlusError = String(error && error.stack || error);
        }
        battle.sendUpdates();
      }
      return 'ok';
    },
    release(poolId) {
      let count = 0;
      for (const [, battle] of getBattles(poolId)) {
        battle.raidDenPlusFree = true;
        count++;
        if (!battle.ended && battle.midTurn && battle.raidDenPlusHeld) {
          battle.raidDenPlusHeld = false;
          try {
            battle.raidDenPlusGo.call(battle);
          } catch (error) {
            battle.raidDenPlusError = String(error && error.stack || error);
          }
          battle.sendUpdates();
        }
      }
      pools.delete(poolId);
      return String(count);
    },
    lost(battleId) {
      const stream = battleMap.get(battleId);
      if (!stream || !stream.battle) return 'gone';
      const unread = stream.buf.length;
      if (unread && globalThis.raidDenPlusListen) {
        globalThis.raidDenPlusListen(battleId);
        return 'unread ' + unread;
      }
      return stream.battle.ended ? 'ended' : '';
    },
    target(moveId) {
      const move = Dex.moves.get(moveId);
      return move && move.exists ? move.target + '/' + move.category : '';
    },
    best(battleId, moveIds, ignoreBoosts) {
      const stream = battleMap.get(battleId);
      const battle = stream && stream.battle;
      const raider = battle && getRaider(battle), boss = getBoss(battle);
      if (!raider || !boss) return '';
      let bestMove = '', highest = 0;
      const boostsBefore = [raider.boosts, boss.boosts];
      if (ignoreBoosts) {
        raider.boosts = Object.fromEntries(Object.keys(raider.boosts).map(stat => [stat, 0]));
        boss.boosts = Object.fromEntries(Object.keys(boss.boosts).map(stat => [stat, 0]));
      }
      try {
        for (const id of String(moveIds).split(',')) {
          const damage = guessDamage(battle, raider, boss, id);
          if (damage > highest) {
            highest = damage;
            bestMove = id;
          }
        }
      } finally {
        if (ignoreBoosts) {
          raider.boosts = boostsBefore[0];
          boss.boosts = boostsBefore[1];
        }
      }
      return bestMove ? bestMove + '/' + highest : '';
    },
    rate(battleId, moveIds) {
      const stream = battleMap.get(battleId);
      const battle = stream && stream.battle;
      const raider = battle && getRaider(battle), boss = getBoss(battle);
      if (!raider || !boss) return '';
      return String(moveIds).split(',').map(id => id + '/' + (isUseful(battle, raider, boss, id) ? guessDamage(battle, raider, boss, id) : -1)).join(',');
    },
    types(battleId) {
      const stream = battleMap.get(battleId);
      const boss = getBoss(stream && stream.battle);
      return boss ? boss.getTypes().join('/') : '';
    },
    hits(moveIds, types) {
      const foeTypes = String(types).split('/').map(type => Dex.types.get(type).name);
      return String(moveIds).split(',').map(id => {
        const move = Dex.moves.get(id);
        if (!move || !move.exists || move.category === 'Status') return 0;
        if (!move.ignoreImmunity && !Dex.getImmunity(move.type, foeTypes)) return 0;
        return Math.pow(2, foeTypes.reduce((sum, type) => sum + Dex.getEffectiveness(move.type, type), 0));
      }).join(',');
    }
  };
  return globalThis.raidDenPlusRaid;
})()
