(function () {
  for (const boss of battle.sides[1].active) {
    if (!boss) continue;
    let hadLoweredStats = false;
    for (const stat in boss.boosts) {
      if (boss.boosts[stat] < 0) {
        boss.boosts[stat] = 0;
        hadLoweredStats = true;
      }
    }
    if (hadLoweredStats) battle.add('-clearnegativeboost', boss, '[silent]');
    if (boss.status) boss.cureStatus();
  }
})
