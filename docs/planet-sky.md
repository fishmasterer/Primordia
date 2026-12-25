# A planet's sky, day and weather

Briefs P4-a and P4-b (`handoff/planets/p4-sky-and-weather.md`). A generated planet's character
([Generated planets](generated-planets.md), "Character") holds a day, a sky and weather. This page is all three: how
long a day is, whether the sun moves, the colour and size of the sun, a second sun, up to three moons, a ring, the
giant a moon circles, and the storms that drift over the land.

| Part | Where | What |
| --- | --- | --- |
| The planet's time of day, sleeping to dawn, night light | `core/galaxy/PlanetClock` | Pure, tested (`./gradlew planetSkyTests`) |
| Where the sun, moons, ring and giant are; a star's sun | `core/galaxy/PlanetHeavens` | Pure, tested |
| The planet's light on the server, sleeping there | `PlanetLevel`, `neoforge/worldgen/PlanetDays` | Game tests: `PlanetSkyGameTests` |
| What a client is told | `PlanetSkyMsg` | Sent on arrival, to those in a ship over the planet, and after a night slept there |
| What colour each cell of the sun and ring is | `core/galaxy/SkyPixels` | Pure, tested |
| The moons and the giant: where they stand, their ground, the light on them | `core/galaxy/SkyBall`, drawn by `client/SkyBalls` | The first pure and tested |
| Drawing it | `client/PlanetSkyEffects`, `client/PlanetSkyClient` | The sky of `primordia:planet`, `primordia:airless` and `primordia:story` |
| The Deep's ball | `DeepSky.around` | The same moons and ring round the planet's ball |
| Storm cells, the weather grid, what a planet has now | `core/galaxy/PlanetWeather` | Pure, tested (`planetSkyTests`) |
| Weather on the server and its rules | `PlanetLevel`, `neoforge/worldgen/PlanetWeathers` | Game tests: `PlanetWeatherGameTests` |
| What a client is told of it | `PlanetWeatherMsg` | Sent with the sky, and again when the kind changes |
| Drawing it | `client/PlanetWeatherClient` | Called from `PlanetSkyEffects` |

![A broad ring from north of the map's middle, at dusk](planet-sky-ring.png)

## The day

- **Its own time of day.** A planet's sun turns once in `Day.length` ticks (12,000 to 48,000; home is 24,000). Its
  time of day is worked out from the world's game time, the recipe's seed (so near planets don't all dawn together)
  and the nights slept there: `PlanetClock.dayTime`. The server and every client work it out the same way, so nothing
  is sent each tick.
- **Only the light and the sky follow it.** `PlanetLevel` gives the planet's time of day to `getTimeOfDay`, so the
  sun, the sky's light, `isDay` and `isNight` (and every mob and creature that reads them: hunters bolder at night,
  burning undead, creatures that rest) go by the planet. `getDayTime` stays the world's, so `WorldClock`, crops,
  colonies' dawns, raids, diplomacy and every other timer keep the world's day.
- **Creatures keep the planet's hours.** A herd's rhythm (`HerdRhythmGoal`), which species the spawner lets out at
  which time of day (`SpawnProbe.time`) and a creature's night look read `PlanetDays.hours`, the planet's time of
  day. Counts of days (`BondFights`, nests' meal days) stay on the world's clock.
- **A locked world** stands at noon, dusk (12,600, the sun on the horizon) or midnight for good. Its moons still go
  round. A kept planet never gets a standing sun (P1).
- **On the client** `PlanetSkyClient` puts the planet's time on the client's world every tick and every frame, so the
  world's time the server sends each second never shows. Clocks on a planet read its own sun.
- **Airless planets** keep their black, never-ending night (their dimension type has a fixed time). They gain the
  bodies: moons, a ring, a giant.

![A locked world at a red dwarf](planet-sky-locked-dusk.png)

## Beds and sleeping

- A bed on a planet sets the sleeper's spawn there, as at home. Both planet dimension types are now `natural`, which
  is what the game asks before it lets anyone use a bed (it also makes clocks and compasses work there).
- At night on a turning planet, when **everyone on that planet** is asleep, its night passes: that planet's clock is
  moved on to its next dawn (`PlanetClock.toDawn`). The home world's time never moves, nor any other planet's. If
  anyone on the planet is awake, the game wakes the sleepers as usual and nothing is skipped. A locked world can't be
  slept past.
- Sleeping in a ship's rooms still passes the home world's night (`Interiors`).
- **Saved:** world data `primordia_planet_days`, the game ticks slept through on each planet (format 1, `SaveFormats.PLANET_DAYS`).
  It is the only thing kept; the rest is worked out.

## The sun

`PlanetHeavens.sun` gives the sun's size and the colour of its light by the star, and `SkyPixels.sunLook` the colours it is
drawn in:

| Star | Sun |
| --- | --- |
| Yellow | Home's |
| Red dwarf | Nearly twice as big, dull red; warm fog |
| Blue giant | Small, white-blue; cold, hard fog |
| Double star | Its two suns: the brighter as that kind's sun, the other 26° behind it in its own colour at a little over half its own size |
| Young | A little bigger, pale gold |

The sunrise glow and the fog take the sun's colour too. A planet whose own sky was dealt a second sun at a star that
is not double keeps the small orange one.

**Story planets** (Brumal, Selke and the rest) show their star's sun too: Brumal and Scald's star is a red dwarf, that of
Fallow, Loft and Verdance a blue giant (`Star.Role.kind`). Their days, weather and clouds stay the game's, and their one
moon keeps the game's place and phases. The home world and the End keep the game's own sky.

### Drawn in pixels

The sun and ring are grids of flat cells (`SkyPixels`), and the moons and the giant are real balls covered in them
(`SkyBall`), so they are round and still look like Minecraft.

- The sun's cells are 0.54 degrees, half a texel of the game's sun. They lie along its own path, so they don't crawl or
  turn as it crosses the sky.
- The moons' and the giant's cells are 0.14 degrees, as large as a block's own pixels 25 blocks away. At first the
  giant's were 1.07, and beside the blocks in front of it, it looked like a poster.
- **They don't turn to face you.** A ball's right, up and front are fixed in the world. The giant stands 4,500 blocks
  from the middle of the map (`SkyBall.AWAY`), so it moves and turns against the sky as you cross the land: some 10
  degrees from the middle to an edge, nothing you'd see in a step.
- The giant has the same clouds from the ground as from the Deep (`GiantBands`), and moons the same ground (`MoonGround`).
- A ball's colours are made once, on another thread (a coarse one shows for that moment), and kept while it is in the
  sky. The light on it is worked out each frame at the corners of its patches: 0.2 to 0.5 ms for a giant.
- The sun is solid, in three rings, with three steps of glow. It is laid over the stars, not added to the sky, so a red
  sun stays red on a blue sky.
- By day a moon's dark side is not there; before a sun it is the sky's
  colour, so a moon that crosses the sun hides it.
- The ring's cells are 0.005 of the planet's radius, in the ring's own plane.
- Below the horizon the ring fades out in steps over 18 degrees. The land hides that as a rule, but from high up, or
  where chunks are not loaded, a ring that ended at the horizon looked cut off. It is drawn from both sides: the north and the south of the map see different faces of it.

`./gradlew runClient -Pshots=sky` takes pictures of these in the real client (`HeavenShots`).

### Double stars

Spore has six kinds of double star (`eStarType.h`): every pairing of a blue giant, a yellow sun and a red dwarf. Ours
are the same six (`core/galaxy/StarPairs`). Which pair a double star is comes from its address and its place on the
map, so it is the same for every player and nothing is saved, and the same address differs from world to world. The
brighter sun comes first: blue, then yellow, then red.

| Where | What shows |
| --- | --- |
| A planet's sky | The pair's two suns (`PlanetSkyMsg` carries the pair in the star's byte, `PlanetHeavens.packStar`) |
| The galaxy map | The star in its brighter sun's colour, its second sun beside it in its own; the name reads "Twin stars: a blue giant and a red dwarf" |
| The Deep | The second sun stands beside the first, in its own colour and size (`Deep.write` sends `Pair`) |
| Its planets | Half a double red dwarf's planets are locked, as half a red star's are (`PlanetCharacters.day`); a planet already landed on keeps its day |

Spore does: six double kinds, a look on the map and in the sky. We do: the same six and the same look, seen from the
ground, the cockpit and the map, plus the lock on a double red dwarf's planets. Differences: no rule of play hangs on
the pair, and its planets' warmth by orbit still follows the double star as one kind (`StarPlanets`), so no saved
planet's land changes.

![A double star](planet-sky-double-sun.png)

![A blue giant and a red dwarf at dusk](planet-sky-blue-red-pair.png)

## Moons, ring and giant

- **Moons**, up to three, each on its own path (leant -14°, 9° and 23° from the sun's, give or take) and going round
  in its own number of the planet's days. A full moon is opposite the sun. Each is drawn as a ball lit by the sun, so
  its phase is what the sun lights; its dark side hides the stars at night. Sizes 0.4 to 1.6 of home's moon.
- **Kinds of moon** (`Moon.kind`): cratered and grey as home's, icy with long blue and rusty lines, volcanic in sulphur
  yellows with glowing vents, cracked into plates, and small captured rocks that aren't round. The kind follows from the
  numbers a moon already had, so planets saved before kinds have them too. `MoonGround` draws the same face on it in
  the sky and in the Deep.
- **The ring** lies in the planet's equator. The map's middle is the equator and its north and south edges are 55°
  from it (`PlanetHeavens.latitude`): on the equator the ring is edge-on, a bright thread over your head from east to
  west; toward the map's edges it opens into a wide arch over the equator's side of the sky. It stands still in the
  sky. Broad rings have four bands with gaps.
- **The giant**, for a giant's moon, hangs a third to a half of the way up. It never rises or sets, and shifts only as you cross the map. At its
  biggest it fills a sixth of the sky overhead. It has bands and phases; its dark side is faint by day.
- **Night light.** Two moons or a ring raise the sky light at midnight from home's 4 to 6; three moons or a giant to
  8 (`PlanetClock.nightLight`). The server never darkens the sky past that (`PlanetLevel.getSkyDarken`, so monsters
  spawn less), and the client's light map is raised to match. No planet's night is darker than home's.

![The same ring from the map's middle](planet-sky-ring-equator.png)
![Kinds of moon, from space and from the ground](planet-sky-moon-kinds.png)
![Three moons](planet-sky-three-moons.png)
![A giant's moon](planet-sky-giant.png)

## Weather

A planet's weather is one kind, from `Weather.kind`, and where it falls is its **storm cells**.

| Kind | Looks like | Rule |
| --- | --- | --- |
| `RAIN` | The game's rain streaks, tinted toward the planet's water | Puts out fires; foraging herds go under cover |
| `SNOW` | The game's snow | A tenth slower on foot off made ground; lays one layer on the planet's own ground; a snow world keeps its snow, which melts by day only once colonies have warmed it out of snow |
| `DUST` | Brown fog, sight to 24 blocks, brown streaks blown sideways | Nameplates hidden beyond 24 blocks; wild herds lie down where they stand |
| `ASH` | Grey fall and fog, dim light | Crops and saplings do not grow under it |
| `FOG` | Pale fog, sight to 40 blocks, nothing falls | A hunter comes twice as near before it goes for you, and sees half as far |
| `THUNDER` | Rain, a darker sky | About one strike every six seconds near each player in the cell, on the tallest thing within 4 blocks of where it falls |

`CLEAR` planets and airless ones have none, and nor does any planet with `planetWeather` off.

**Storm cells.** A planet has room for two cells at once (`PlanetWeather.cells`). Each lives 8,000 ticks, fades in and
out over 800, is a circle 150 to 300 blocks across that starts within the charted area and drifts a block every 13 to
40 ticks. Whether a slot has a cell in a spell is drawn from the seed, so that a cell is somewhere on the map
`Weather.share` of the time. The two slots are half a spell apart, so they never change together. Inside a cell it
storms, with a 24-block soft edge; outside it is clear. A cell is worked out from the recipe's seed and the world's game
time, so every player stands in the same storm and nothing is saved.

**From above.** The cells are drawn as soft discs at cloud height in the kind's colour: from under one, a storm's roof;
from a ship coming down, a place to land clear of it.

**With a hazard.** In a storm with open sky overhead (nothing at all above you in the heightmap) a planet's hazard
fills the meter twice as fast (`PlanetWeathers.hazardPace`, used by `Planets.second`). Any roof stops that, and being
shut in empties the meter ([Small finds](small-finds.md#the-hazard-meter)).

**Aurora.** On a cold world dealt one, three green curtains sway low in the northern sky at night.

**Colonies move it.** Once a team has moved a planet's air, heat or water from where they started, its kind
follows Spore's grid (`PlanetWeather.kind`): thin air (under 15) carries nothing; heat under 30 gives snow; over 90
ash, over 65 dust (thunder with a sea); mild with a sea gives rain, without one fog; air over 70 turns either to
thunder. Water over 70 counts as a sea, and storms come 50% of the time and up to 60%; under 25 there is no rain or
thunder at all, whatever the sea. A Living planet is never ash or dust: thunder instead. A planet dealt no storms that gets one this way has
them 30% of the time. The aurora stays only while the planet is cold. Worked out every 10 seconds, sent when it
changes.

**How it is done.** A generated planet's biomes have no rain, and its level data is the overworld's, so the game's
own weather can't be used. `PlanetLevel` answers for itself instead: `isRainingAt` is true inside a wet cell on open
ground (so fire, which asks it, goes out), `isRaining` while a wet cell is anywhere, `isThundering` never (the strikes
are its own), and its rain and thunder levels are 0, so the overworld's rain never reaches a planet.
`tickPrecipitation` is its own: water still freezes where the biome says, and snow is laid by cell. On the client,
`PlanetWeatherClient` works out the same cells, sets the world's rain and thunder levels from the storm at the camera
(so the sky darkens under it), and draws the fall column by column inside the cells with the game's rain and snow
pictures, tinted for the kind, with splashes and rain sound for wet kinds.

**Where it never changes the ground.** In a claim (a player's, a town's or a people's camp), within a colony's reach
(`TerraRules.REACH` of an outpost), on ground another system holds (`PlanetWeathers.addHeldGround`, for a people's
camp), or on made blocks, snow is never laid and lightning is light and sound only: it burns nothing and hurts nothing.
A strike still goes for the tallest thing, so a tower of planks outside a claim draws it harmlessly. The snow's slow
comes off as soon as a player leaves the planet. A ship on a planet takes no harm from lightning anywhere. Snow laid and melted
happens inside the chunk's own tick, so `PlanetChanges` counts it as "by itself".

## Where else it shows

- **A ship's windows** show the planet's sky, sun, moons, ring and giant, at the planet's time of day (`Rides` sends
  `PlanetDays.shownTime`; `RideSky` draws the planet's own sky).
- **The Deep** draws the same moons and ring round the planet's ball (`Deep.write` sends them as `Heavens`).

## Multiplayer

Every player on a planet sees the same sky, stands in the same light and in the same storm: all come from the recipe
and the world's time, with no state for any player. Sleeping needs everyone on that planet and moves that planet only.
The sky and the day are not a setting; `planetWeather` off makes every planet clear. The weather costs a few bytes
when a player arrives and when a planet's kind changes, and no chunk scan.

## Pictures

The pictures here are from `tools/planet-samples/SkyShots.java`, a stand-in renderer that uses the same numbers as
the game (`PlanetHeavens`, `PlanetClock`): `./gradlew compileJava && java -cp build/classes/java/main tools/planet-samples/SkyShots.java docs`.
The sun, moons, giant and ring in them are the game's own cells (`SkyPixels`, `SkyBall`).

![A blue giant's small sun](planet-sky-blue-giant.png)

## Known limits

- **No ash layer.** The game has no ash block, so falling ash lays nothing; it only stops plants growing.
- **Map markers** are not hidden in a dust storm, only nameplates.
- **Snow that melts** on a snow world warmed out of snow is any single layer on its own ground or rock, by day, the
  land's own layers too.
- **A ship's windows** show a planet's sky but not its storms.
- The game's rain in a cauldron or on farmland does not happen on a planet: those ask the biome, which never rains.

- A ring casts no shadow and takes none from the planet.
- With the game rule `doDaylightCycle` off, planets' suns still turn: their time comes from the game time.
- `playersSleepingPercentage` under 100 still wakes everyone on a planet once enough sleep, but its night passes only
  when everyone there is asleep.
