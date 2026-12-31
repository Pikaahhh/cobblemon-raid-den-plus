(function (moveName) {
  const boss = battle.sides[1].active[0];
  if (boss && boss.hp) battle.actions.runMove(moveName, boss, 0, null, null, true);
})
