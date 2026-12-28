# Cities of the sea floor and the caves

Each world has **one city on the sea floor and one in the caves**, once it has a town. They are looked for round the first town, 450 to
1,800 blocks from its Hall (to 3,600 if nothing there takes one), and every town of that world hears of both and has them on its Atlas.
Rules: `core/civ/rival/LowCityRules` and `core/civ/{Land, LowCity, LowGround}`, tested by `./gradlew lowCityTests`. World side:
`civ/rival/{LowCities, LowCityWorld}`, tested by `LowCityGameTests`. Tribes down there: [low-tribes.md](low-tribes.md).

## What they are

- **Free cities** (`FreeCities`, under the keys `low:water` and `low:underground`). So everything that leaves a free city alone leaves them
  alone: no siege, no buying, no part in the Spire, the Union, the seven rivals or a conquest. The town with the fullest bar (at least 25) holds one and
  takes its tribute. They come on top of the seven rivals. War across the layers is a later step.
- `LowCities.is` is asked where being a free city isn't enough: they march on nobody, send no relief, no caravans of their own and no road (goods go through a gate: [doors.md](doors.md)), have no villages round
  them, aren't robbed on a road, and rain keeps nobody in. Of missions they ask only what one can bring to them or do at home, never an escort.
- Their people live there: a species of the sea or of the caves, with the city's `Dwelling`. Never a Hermit's city, for that refuses trade.
- Saved in `rival_cities` (format 11, only so that an older release refuses the world) and `free_cities`.

## Where they stand

| | Sea floor | Caves |
| --- | --- | --- |
| Plan | `HARBOUR_FORT`, walled all round | `HILL`, walled all round |
| Ground | Under water all over, 6 blocks deep at the least | 74 blocks of rock over its floor, dry land over its stair |
| Floor | The sea's bed, or 32 under the surface where that is higher | The height with the most open cave |
| Made for it | The bed is dug or filled level and slopes back over 32 blocks | A cavern: 16 to 20 high over the streets, 6 over every roof, 66 at the most, a step lower for every block outside the wall |

- Places are judged by the world's noise, away from the server's own thread (`LowCities.next`): a column takes some 2 ms to read. The site itself is then
  read from its real ground when a player comes near. It moves on if anybody claimed or built there, or if a stronghold, an ancient city, a trial chamber,
  a monument or another mod's structure is in the way. It isn't when it lies wholly under or over it.
- Water, lava, sand and gravel in the cavern's roof and walls are turned to rock, so nothing falls or drips in.
- Under the sea every stair, slab and wall holds water, and air is water (`LowCityWorld.wet`). Only the towers of the keep rise out of the sea.

## Ways in

Both stand on the parade ground, are part of the plan, and are the same each time they are drawn.

- **Sea:** a landing stage on the surface with a lit mast, an opening to swim down through, and a column of bubbles back up. Two whole conduits, one over
  the square and one over the parade ground, let land folk breathe anywhere in the city.
- **Caves:** a gatehouse on the land, over a stair in a square shaft. `lowCityTests` walks it.

## Its colosseum

It stands within the walls as in any city on a plan, and its fights are held in a drowned court or a hall in a geode ([championships.md](championships.md)).

## Looks

`Land.SEA` ("reef") and `Land.CAVES` ("hollow") are lands like any other, but no town can choose them. `LowCity.dress` swaps whatever has no place there: wood, doors,
torches and hay under water; glass and plants in the dark. Sea: prismarine, sandstone and living coral. Caves: calcite walls, mud brick roofs, great
mushrooms and shroomlight.

To look at one: `java -cp <test classpath> dev.primordia.core.BigCityPreview merchant:reef:harbour_fort builder:hollow:hill`. In the game:
`/primordia sites water build_city` and `/primordia sites underground build_city` build the world's own at once and take you to its way in.
