(function (share) {
  for (const boss of battle.sides[1].active) if (boss) boss.hp = Math.max(1, Math.ceil(boss.maxhp * share));
})
