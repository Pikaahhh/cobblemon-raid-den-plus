(function (helperTeam, bossTeam, teraType, isMax, turns) {
  const battleStreams = require('./sim/battle-stream');
  const HEALING = new Set('healorder milkdrink recover rest roost slackoff softboiled moonlight morningsun synthesis shoreup junglehealing lifedew'.split(' '));
  const SETUP = new Set('swordsdance nastyplot dragondance calmmind bulkup quiverdance shellsmash workup growth honeclaws curse irondefense agility coil tailglow geomancy victorydance shiftgear rockpolish autotomize amnesia acidarmor cosmicpower howl meditate'.split(' '));
  const WEATHER = { sunnyday: 'sunnyday', raindance: 'raindance', sandstorm: 'sandstorm', hail: 'hail', snowscape: 'snow' };
  const PROTECTING = new Set('protect detect kingsshield spikyshield banefulbunker silktrap burningbulwark obstruct endure'.split(' '));
  const guessDamage = function (battle, attacker, target, move) {
    if (!move || move.category === 'Status') return 0;
    let damage = 0;
    const active = battle.dex.getActiveMove(move.id);
    active.willCrit = false;
    try {
      damage = battle.actions.getDamage(attacker, target, active, true);
    } catch (error) {
      damage = 0;
    }
    if (typeof damage !== 'number' || isNaN(damage)) return 0;
    const hits = Array.isArray(move.multihit) ? 3 : move.multihit || 1;
    return damage * hits * (typeof move.accuracy === 'number' ? move.accuracy / 100 : 1);
  };
  const isUsefulStatus = function (move, foe) {
    if (move.category !== 'Status' || move.target === 'self') return false;
    if (move.status) return !foe.status && foe.runStatusImmunity(move.status);
    return ['confusion', 'leechseed', 'curse'].includes(move.volatileStatus) && !foe.volatiles[move.volatileStatus];
  };
  const pickMove = function (battle, pokemon, foe, memory) {
    const request = pokemon.side.activeRequest;
    const active = request && request.active && request.active[0];
    if (!active) return 'pass';
    const usable = active.moves.filter(slot => !slot.disabled && !(slot.pp === 0));
    if (!usable.length) return 'move 1';
    if (active.moves.length === 1) return 'move 1';
    const options = usable.map(slot => ({ slot: slot, move: battle.dex.moves.get(slot.id) }));
    for (const option of options) option.damage = guessDamage(battle, pokemon, foe, option.move);
    const strongest = options.slice().sort((first, second) => second.damage - first.damage)[0];
    const health = pokemon.hp / pokemon.maxhp;
    let wanted = null;
    if (health >= 0.3) {
      if (health < 0.5) wanted = options.find(option => HEALING.has(option.move.id));
      wanted = wanted || options.find(option => WEATHER[option.move.id] && battle.field.weather !== WEATHER[option.move.id]);
      if (!wanted && health === 1 && memory.likesSetup) wanted = options.find(option => SETUP.has(option.move.id));
      if (!wanted && health > 0.5) wanted = options.find(option => isUsefulStatus(option.move, foe));
      if (!wanted && !memory.protect && !foe.status) wanted = options.find(option => PROTECTING.has(option.move.id));
    }
    if (memory.protect > 0) memory.protect--;
    if (wanted && memory.idleTurns >= 2 && strongest.damage > 0) wanted = null;
    if (wanted && PROTECTING.has(wanted.move.id)) memory.protect = 3;
    const picked = wanted || strongest;
    memory.idleTurns = picked.move.category === 'Status' ? memory.idleTurns + 1 : 0;
    return 'move ' + (active.moves.indexOf(picked.slot) + 1);
  };
  const startBattle = function (helperTeam, bossTeam, teraType, isMax) {
    const stream = new battleStreams.BattleStream();
    const lines = [
      '>start { "format": {"mod":"cobblemon","gameType":"singles","gen":9,"ruleset":["Obtainable","+Past","+Unobtainable"],"effectType":"Format"} }',
      '>player p1 ' + JSON.stringify({ name: 'h', team: helperTeam }),
      '>player p2 ' + JSON.stringify({ name: 'b', team: bossTeam }),
      '>p1 team 1',
      '>p2 team 1',
      '>raidstart'
    ];
    for (const line of lines) {
      if (stream._writeLines) stream._writeLines(line);
      else stream.write(line);
    }
    const battle = stream.battle, boss = battle.sides[1].pokemon[0];
    for (const side of battle.sides) for (const pokemon of side.pokemon) pokemon.hp = pokemon.maxhp;
    if (isMax) {
      boss.volatiles['dynamax'] = { id: 'dynamax', name: 'Dynamax', target: boss, turns: -1000000 };
    } else if (battle.dex.types.isName(teraType)) {
      boss.teraType = teraType;
      boss.terastallized = teraType;
      boss.apparentType = teraType;
    }
    return [stream, battle];
  };
  const pickBossMove = function (boss, isMax) {
    const active = boss.side.activeRequest && boss.side.activeRequest.active && boss.side.activeRequest.active[0];
    const usable = active ? active.moves.map((slot, i) => [slot, i]).filter(([slot]) => !slot.disabled) : [];
    const attacks = !isMax || Math.random() < 0.25;
    return usable.length && attacks ? 'move ' + (usable[Math.floor(Math.random() * usable.length)][1] + 1) : 'pass';
  };
  const [stream, battle] = startBattle(helperTeam, bossTeam, teraType, isMax);
  const result = { taken: [], faint: 0, strength: 0 };
  const helper = battle.sides[0].pokemon[0], boss = battle.sides[1].pokemon[0];
  for (const slot of helper.moveSlots) {
    result.strength = Math.max(result.strength, guessDamage(battle, helper, boss, battle.dex.moves.get(slot.id)) / boss.baseMaxhp);
  }
  const memory = { protect: 0, idleTurns: 0, likesSetup: Math.random() < 0.5 };
  for (let turn = 1; turn <= turns && !battle.ended; turn++) {
    const logStart = battle.log.length;
    const helperMove = pickMove(battle, helper, boss, memory);
    battle.choose('p2', pickBossMove(boss, isMax));
    battle.choose('p1', helperMove);
    let damage = 0;
    for (let i = logStart; i < battle.log.length; i++) {
      const isBossDamage = battle.log[i] === '|split|p2' && (battle.log[i + 1] || '').startsWith('|-raiddamage|');
      if (isBossDamage) damage += parseInt(battle.log[i + 1].split('|')[3]) || 0;
    }
    result.taken.push(damage / boss.baseMaxhp);
    if (helper.fainted || helper.hp <= 0) {
      result.faint = turn;
      break;
    }
  }
  try {
    stream._writeEnd();
  } catch (error) {}
  return result.taken.join(',') + '/' + result.faint + '/' + result.strength;
})
