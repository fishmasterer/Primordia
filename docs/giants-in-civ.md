# Giants in the Civilization stage

Spore's epic creatures roam this stage too, and its religious vehicles can tame one for a while. Ours are the Creature stage's roaming
giants (`core/progress/GiantRules`). Rules: `core/civ/vehicle/GiantCharm`, tested by `./gradlew vehicleTests`; world side:
`neoforge/civ/vehicle/GiantSongs`.

- They wander in near players of this stage as near those of the Creature and Tribe stages (`docs/tribe-giants.md`), under the same server setting, `roamingGiants`.
- A wild giant goes for any vehicle on the ground with someone aboard that comes within 12 blocks, rival cities' too. Rival drivers don't
  go round one, as in Spore, so a giant on a road can stop their raiders. A town's vehicle is spared unless one of its members is within 64 blocks,
  so nobody can set a giant on a crew left at work.

## Charming one

A vehicle that can preach, with someone at work aboard, sings to the nearest giant within 24 blocks, moving or not.

| What | Number | From |
| --- | --- | --- |
| Points a giant takes | 40 | Spore |
| How long it is charmed | 90 seconds, and singing on starts them anew | Spore |
| Whose points count | the town that sang last, all its vehicles together | Spore |
| Points a song | 10, 20 with a big horn, gong, organ or stage | Spore's vehicle damage: 10, and 10 a step |
| A song every | 2 seconds | ours |

A charmed giant follows the vehicle, spares the town's people, companions and vehicles, and fights whom the town fights: the defenders of a
city it besieges, raiders at its Hall, and rival vehicles the town has struck. At a gate of a city its town is fighting for, it works as a
ram does. It never goes for a player or a player's town. A blow from any player or their companion breaks the charm, and so does
everyone of the town leaving the game. Afterwards it stays where it is, wild again.
Rival cities never charm one, as in Spore.

## Grand acts

Stonefall takes 60% of a giant's health in the besieged city's area (Spore: 600 of 1,000), and Broken Gates kills it (Spore). The town's own
charmed giant is spared, which is ours.

The server setting `preaching` turns charming off.
