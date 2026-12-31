(function () {
  for (const pokemon of battle.sides[0].active) {
    if (!pokemon || !pokemon.hp) continue;
    pokemon.clearBoosts();
    battle.add('-clearboost', pokemon, '[silent]');
    for (const cheer of ['cheerattack', 'cheerdefense']) {
      if (pokemon.volatiles[cheer]) delete pokemon.volatiles[cheer];
    }
    if (!pokemon.volatiles['gastroacid']) pokemon.addVolatile('gastroacid');
  }
})
