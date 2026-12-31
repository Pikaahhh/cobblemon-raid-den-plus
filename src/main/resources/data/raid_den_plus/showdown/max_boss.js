(function (bossId, isGigantamax) {
  const boss = battle.sides.flatMap(side => side.pokemon).find(pokemon => pokemon.uuid === bossId);
  if (!boss) return;
  if (!boss.volatiles['dynamax']) boss.volatiles['dynamax'] = { id: 'dynamax', name: 'Dynamax', target: boss, turns: -1000000 };
  boss.side.dynamaxUsed = true;
  boss.canMegaEvo = null;
  for (const pokemon of boss.side.pokemon) pokemon.canTerastallize = null;
  globalThis.raidDenPlusGmaxSaid = 'not Gigantamax';
  if (isGigantamax) {
    boss.gigantamax = true;
    const isGmaxForm = boss.species.forme === 'Gmax';
    const normalForm = battle.dex.species.get(isGmaxForm ? (boss.species.changesFrom || boss.species.baseSpecies) : boss.species.name);
    if (isGmaxForm && normalForm.exists) boss.setSpecies(normalForm);
    boss.raidDenPlusGmax = normalForm.canGigantamax || battle.dex.species.get(boss.species.baseSpecies).canGigantamax || null;
    globalThis.raidDenPlusGmaxSaid = boss.species.name + ' (packed as ' + normalForm.name + '), its G-Max Move ' + (boss.raidDenPlusGmax || 'by species, gmaxMap');
  }
  boss.raidDenPlusBoss = true;
  const side = boss.side;
  if (!side.raidDenPlusStatusKept) {
    side.raidDenPlusStatusKept = true;
    const chooseMove = side.chooseMove;
    side.chooseMove = function () {
      this.battle.raidDenPlusChoosing = true;
      try {
        return chooseMove.apply(this, arguments);
      } finally {
        this.battle.raidDenPlusChoosing = false;
      }
    };
  }
  const actions = battle.actions;
  if (!actions.raidDenPlusStatusKept) {
    actions.raidDenPlusStatusKept = true;
    const getMaxMove = actions.getMaxMove;
    actions.getMaxMove = function (moveOrId, pokemon) {
      // Status moves stay themselves instead of turning into Max Guard
      if (this.battle.raidDenPlusChoosing && pokemon && pokemon.raidDenPlusBoss) {
        const move = typeof moveOrId === 'string' ? this.dex.moves.get(moveOrId) : moveOrId;
        if (move && move.category === 'Status') return undefined;
      }
      if (pokemon && pokemon.raidDenPlusGmax) {
        const move = typeof moveOrId === 'string' ? this.dex.moves.get(moveOrId) : moveOrId;
        const gmaxMove = this.dex.moves.get(pokemon.raidDenPlusGmax);
        if (move && move.category !== 'Status' && gmaxMove.exists && gmaxMove.type === move.type) return gmaxMove;
      }
      return getMaxMove.apply(this, arguments);
    };
  }
})
