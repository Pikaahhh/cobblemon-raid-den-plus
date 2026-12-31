(function (battleIds) {
  return battleIds.map(battleId => {
    const stream = battleMap.get(battleId), battle = stream && stream.battle;
    const pokemon = battle && battle.sides[0].active[0];
    if (!pokemon || pokemon.fainted) return '-';
    pokemon.damage(Math.floor(pokemon.hp / 2));
    battle.add('-damage', pokemon, pokemon.getHealth);
    pokemon.setStatus('brn', pokemon, null, true);
    battle.sendUpdates();
    return pokemon.name;
  }).join(', ');
})
