(function () {
  for (const pokemon of battle.sides[0].active) {
    if (!pokemon || pokemon.fainted || !pokemon.hp) continue;
    pokemon.damage(pokemon.hp);
    battle.add('-damage', pokemon, pokemon.getHealth);
  }
  battle.faintMessages();
})
