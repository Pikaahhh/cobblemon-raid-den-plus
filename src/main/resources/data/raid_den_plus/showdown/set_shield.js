(function (shield, isUp) {
  for (const boss of battle.sides[1].active) {
    if (!boss) continue;
    if (isUp && !boss.volatiles[shield]) boss.addVolatile(shield);
    if (!isUp && boss.volatiles[shield]) boss.removeVolatile(shield);
  }
})
