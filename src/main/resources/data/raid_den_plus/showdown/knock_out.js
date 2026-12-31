(function (battleId) {
  const stream = battleMap.get(battleId), battle = stream && stream.battle;
  const pokemon = battle && battle.sides[0].active[0];
  if (!pokemon || pokemon.fainted) return 'nothing to knock out';
  pokemon.faint();
  battle.faintMessages();
  battle.sendUpdates();
  return pokemon.name;
})
