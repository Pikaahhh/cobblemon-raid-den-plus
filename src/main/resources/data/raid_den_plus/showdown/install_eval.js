(function (service) {
  const streamPrototype = require('./sim/battle-stream').BattleStream.prototype;
  if (streamPrototype.raidDenPlusEval) return;
  const logError = function (what, error) {
    const text = '[showdown error] ' + what + (error && error.stack ? error.stack : error);
    try {
      service.log(text);
    } catch (e) {
      console.log(text);
    }
  };
  const pushError = streamPrototype.pushError;
  streamPrototype.pushError = function (error, recoverable) {
    logError('', error);
    if (!recoverable) return pushError.call(this, error, recoverable);
    try {
      if (this.battle) this.battle.sendUpdates();
    } catch (e) {
      logError('sending its lines failed: ', e);
    }
  };
  const writeLine = streamPrototype._writeLine;
  streamPrototype._writeLine = function (type, message) {
    if (type !== 'eval') return writeLine.call(this, type, message);
    // The scripts use these names
    const battle = this.battle;
    if (!battle) return;
    const p1 = battle.sides[0], p2 = battle.sides[1], p3 = battle.sides[2], p4 = battle.sides[3];
    try {
      eval(String(message || '').replace(/\f/g, '\n'));
    } catch (e) {
      logError('eval failed: ', e);
    }
  };
  const battlePrototype = require('./sim/battle').Battle.prototype;
  const add = battlePrototype.add;
  battlePrototype.add = function (...parts) {
    if (parts[0] === '-raiddamage' && parts[3] === '[from] undefined') {
      const trap = parts[1] && parts[1].volatiles ? parts[1].volatiles.partiallytrapped : null;
      const trapMove = trap && trap.sourceEffect;
      if (trapMove && (trapMove.fullname || trapMove.name)) parts[3] = '[from] ' + (trapMove.fullname || trapMove.name);
    }
    return add.apply(this, parts);
  };
  const addMove = battlePrototype.addMove;
  if (addMove) battlePrototype.addMove = function (...parts) {
    try {
      const move = this.activeMove, normalMove = parts[0] === 'move' && move ? this.dex.moves.get(move.id) : null;
      if (normalMove && normalMove.exists && move.type && normalMove.type !== move.type) parts.push('[type] ' + move.type);
    } catch (e) {
      logError('the type of a move is unknown: ', e);
    }
    return addMove.apply(this, parts);
  };
  globalThis.raidDenPlusListen = function (battleId) {
    const stream = battleMap.get(battleId);
    if (!stream) return;
    (async () => {
      try {
        for await (const output of stream) service.sendFromShowdown(battleId, output);
      } catch (e) {
        logError('reading a battle failed: ', e);
      }
    })();
  };
  // Old packs write megaStone: "Volcarona-Mega", Showdown now wants { "Volcarona": "Volcarona-Mega" }
  const receiveItem = globalThis.receiveHeldItemData;
  if (receiveItem) globalThis.receiveHeldItemData = function (id, data) {
    receiveItem(id, data);
    const item = require('./data/mods/cobblemon/items').Items[id];
    const names = [].concat(item.megaEvolves || []), stones = [].concat(item.megaStone);
    if (!names.length || typeof stones[0] !== 'string') return;
    item.megaStone = Object.fromEntries(names.map((name, i) => [name, stones[i] || stones[0]]));
  };
  streamPrototype.raidDenPlusEval = true;
})
