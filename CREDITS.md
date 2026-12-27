# Credits

- **Cobblemon Raid Dens** (MIT): joining a raid and challenging its boss follow the steps of Raid Dens' own join and challenge packets (`SvRaidLobby.joinRaid`, `SvRaidIntro.startDirect`, which call its public methods).
- **Pokémon Showdown** (MIT): `RaidShowdown` repeats the opening lines of Showdown's `Battle.go()` to hold a turn, and `MaxPower.powerFor` is the Max Move base power table from Showdown's `sim/dex-moves.js`.
- **Hash without Sine** by Dave Hoskins (MIT, https://www.shadertoy.com/view/4djSRW): its `hash12` is used in `shaders/core/tera_crystal.fsh` and `shaders/core/max_den.fsh`.
- **Cobblemon** (MPL-2.0): `RaidModel`'s silhouette sets up the model's render context the way Cobblemon's `drawProfilePokemon` does; the raid screens call Cobblemon's own drawing and use its battle tile layout numbers.
- **Mega Showdown** (Mega Showdown License v2.1): the raid boss's stat boxes and the Dynamax Candy come from Mega Showdown's own jar at runtime, and `TeraCrystal`'s tints and light direction match its Tera crystal shaders.
- **Cobblemon** (MPL-2.0): `area_bulldoze`, `area_lavaplume` and `area_blizzard` are its `bulldoze_targetfloor`, `lavaplume_target` and `blizzard_actor` particle files, sized to the fight's hits.
- **Cobblemon** (MPL-2.0): the other `area_` particle files (Acid Spray, Disarming Voice, Explosion, Fire Spin, Icy Wind, Razor Leaf, Seed Bomb, Sing, Sludge Bomb, Spore, Thunder, Thunderbolt, Toxic) are its own files for those moves with their sizes, numbers, lengths and places changed, and the `area_` timelines are its timelines for them, timed to the fight's hits.
