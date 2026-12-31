(function (fromBattleId, otherBattleIds, onlyIfContrary) {
  const getBoss = function (battleId) {
    const stream = battleMap.get(battleId), battle = stream && stream.battle;
    return battle && battle.sides[1].active[0];
  };
  const from = getBoss(fromBattleId);
  if (!from || onlyIfContrary && from.ability !== 'contrary') return 'even';
  for (const battleId of otherBattleIds) {
    const boss = getBoss(battleId);
    if (!boss) continue;
    for (const stat of ['atk', 'def', 'spa', 'spd', 'spe']) boss.boosts[stat] = from.boosts[stat];
  }
  return 'evened';
})
