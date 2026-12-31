(function (bossId, teraType) {
  globalThis.raidDenPlusRaidTera = 'the script failed';
  const terastallize = function () {
    const boss = battle.sides.flatMap(side => side.pokemon).find(pokemon => pokemon.uuid === bossId);
    if (!boss) return 'the boss is not in it';
    const ownTypes = boss.getTypes(false, true).join('/');
    if (!boss.terastallized) {
      if (!battle.dex.types.isName(teraType)) return 'Showdown has no type ' + teraType;
      boss.teraType = teraType;
      boss.terastallized = teraType;
      boss.addedType = '';
      boss.knownType = true;
      boss.apparentType = teraType;
      boss.canMegaEvo = null;
      for (const pokemon of boss.side.pokemon) pokemon.canTerastallize = null;
    }
    if (boss.terastallized === 'Stellar') {
      boss.raidDenPlusStellarBoss = true;
      const actions = battle.actions;
      if (!actions.raidDenPlusStellar) {
        actions.raidDenPlusStellar = true;
        const modifyDamage = actions.modifyDamage;
        // Showdown only boosts each type once for Stellar, which is why the used ones get cleared before every hit
        actions.modifyDamage = function (baseDamage, source) {
          if (source && source.raidDenPlusStellarBoss) source.stellarBoostedTypes = [];
          return modifyDamage.apply(this, arguments);
        };
      }
    }
    return 'ok|' + boss.terastallized + '|' + boss.species.name + ' is Tera ' + boss.terastallized
      + ' (its type now ' + boss.getTypes().join('/') + ', its own ' + ownTypes + ')';
  };
  globalThis.raidDenPlusRaidTera = terastallize();
})
