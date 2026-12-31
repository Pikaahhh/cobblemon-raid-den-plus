(function (stats, stages) {
  const boss = battle.sides[1].active[0];
  if (!boss || boss.fainted) return;
  for (const stat of stats) {
    const raised = boss.boostBy({ [stat]: stages });
    if (raised) battle.add('-boost', boss, stat, raised);
  }
})
