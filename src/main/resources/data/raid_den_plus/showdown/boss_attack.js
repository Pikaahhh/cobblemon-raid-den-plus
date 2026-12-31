// Extra attacks can't knock anyone out. Everyone stays on at least 1 HP
(function (moveName) {
  const boss = battle.sides[1].active[0], move = battle.dex.moves.get(moveName);
  if (!boss || !boss.hp || move.flags.charge || move.selfdestruct || move.selfSwitch || move.forceSwitch) return;
  const everyone = battle.sides[0].active.filter(pokemon => pokemon && pokemon.hp).concat(boss);
  const LOCKS = ['mustrecharge', 'lockedmove'];
  const locksBefore = LOCKS.filter(lock => boss.volatiles[lock]);
  for (const pokemon of everyone) {
    pokemon.damage = function (amount, source, effect) {
      if (this.hp <= 1) return 0;
      return Object.getPrototypeOf(this).damage.call(this, Math.min(amount, this.hp - 1), source, effect);
    };
  }
  try {
    battle.actions.runMove(moveName, boss, 0, null, null, true);
  } finally {
    for (const pokemon of everyone) delete pokemon.damage;
    for (const lock of LOCKS) if (!locksBefore.includes(lock)) delete boss.volatiles[lock];
  }
})
