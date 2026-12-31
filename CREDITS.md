# Credits

- **[Cobblemon](https://modrinth.com/mod/cobblemon)** (MPL-2.0):
  - The 55 `area_` move effects and timelines are edited from its own files for those moves: Acid Spray, Blizzard, Bulldoze, Crunch, Disarming Voice, Explosion, Fire Spin, Icy Wind, Lava Plume, Razor Leaf, Seed Bomb, Self-Destruct, Sing, Sludge Bomb, Spore, String Shot, Thunder, Thunderbolt and Toxic. They stay under the [MPL-2.0](https://www.mozilla.org/en-US/MPL/2.0/).
  - The type icons in real-time Mega Raids (`diamond_`) are made from its type icons ([licence](https://gitlab.com/cable-mc/cobblemon-assets/-/blob/master/LICENSE)).
  - `RaidModel`'s silhouette sets up the model the way its `drawProfilePokemon` does. The raid screens call its own drawing and use its battle tile layout.
- **[Cobblemon Raid Dens](https://github.com/necro50n3/cobblemon-raiddens)** (MIT License): Joining a raid, challenging its boss, reading standard dens (`StandardDens.read`) and filling Tera Raid reward pouches (`SvRaidRewards.fromTable`) follow the same steps as its own code.
- **[Pokémon Showdown](https://github.com/smogon/pokemon-showdown)** (MIT License): `RaidShowdown` repeats the opening lines of its `Battle.go()`, and `MaxPower.powerFor` is its Max Move power table.
- **[Hash without Sine](https://www.shadertoy.com/view/4djSRW)** by Dave Hoskins (MIT License): Used in the `tera_crystal` and `max_den` shaders.
- **[Mega Showdown](https://modrinth.com/mod/cobblemon-mega-showdown)**: The raid boss's stat boxes and the Dynamax Candy are loaded from its own file while you play. None of it is included here.
- **Pokémon:** The music, cries, sound effects, animations and some of the textures come from the Pokemon games, and the raids are based on them. Pokemon belongs to Nintendo, Creatures and GAME FREAK. This is a free fan project and isn't affiliated with them.

## MIT License

For the parts of Cobblemon Raid Dens, Pokémon Showdown and Hash without Sine named above:

Copyright (c) 2026 necro50n3

Copyright (c) 2011-2026 Guangcong Luo and other contributors http://pokemonshowdown.com/

Copyright (c)2014 David Hoskins.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
