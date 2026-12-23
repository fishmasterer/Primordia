# A planet's sky and day

Brief P4-a (`handoff/planets/p4-sky-and-weather.md`). A generated planet's character ([Generated planets](generated-planets.md),
"Character") holds a day, a sky and weather. This page is the day and the sky: how long a day is, whether the sun
moves, the colour and size of the sun, a second sun, up to three moons, a ring and the giant a moon circles. Weather is
P4-b.

| Part | Where | What |
| --- | --- | --- |
| The planet's time of day, sleeping to dawn, night light | `core/galaxy/PlanetClock` | Pure, tested (`./gradlew planetSkyTests`) |
| Where the sun, moons, ring and giant are; a star's sun | `core/galaxy/PlanetHeavens` | Pure, tested |
| The planet's light on the server, sleeping there | `PlanetLevel`, `neoforge/worldgen/PlanetDays` | Game tests: `PlanetSkyGameTests` |
| What a client is told | `PlanetSkyMsg` | Sent on arrival, to those in a ship over the planet, and after a night slept there |
| Drawing it | `client/PlanetSkyEffects`, `client/PlanetSkyClient` | The sky of `primordia:planet` and `primordia:airless` |
| The Deep's ball | `DeepSky.around` | The same moons and ring round the planet's ball |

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

`PlanetHeavens.sun` gives the disc's colour and size by the star, as the game's sun picture tinted and scaled:

| Star | Sun |
| --- | --- |
| Yellow | Home's |
| Red dwarf | Nearly twice as big, dull red; warm fog |
| Blue giant | Small, white-blue; cold, hard fog |
| Double star | Home's, and a second, smaller orange sun 26° behind it: it rises and sets later |
| Young | A little bigger, pale gold |

The sunrise glow and the fog take the sun's colour too.

![A double star](planet-sky-double-sun.png)

## Moons, ring and giant

- **Moons**, up to three, each on its own path (leant -14°, 9° and 23° from the sun's, give or take) and going round
  in its own number of the planet's days. A full moon is opposite the sun. Each is drawn as a ball lit by the sun, so
  its phase is what the sun lights; its dark side hides the stars at night. Sizes 0.4 to 1.6 of home's moon.
- **The ring** lies in the planet's equator. The map's middle is the equator and its north and south edges are 55°
  from it (`PlanetHeavens.latitude`): on the equator the ring is edge-on, a bright thread over your head from east to
  west; toward the map's edges it opens into a wide arch over the equator's side of the sky. It stands still in the
  sky. Broad rings have four bands with gaps.
- **The giant**, for a giant's moon, hangs in one place a third to a half of the way up and never moves. At its
  biggest it fills a sixth of the sky overhead. It has bands and phases; its dark side is faint by day.
- **Night light.** Two moons or a ring raise the sky light at midnight from home's 4 to 6; three moons or a giant to
  8 (`PlanetClock.nightLight`). The server never darkens the sky past that (`PlanetLevel.getSkyDarken`, so monsters
  spawn less), and the client's light map is raised to match. No planet's night is darker than home's.

![The same ring from the map's middle](planet-sky-ring-equator.png)
![Three moons](planet-sky-three-moons.png)
![A giant's moon](planet-sky-giant.png)

## Where else it shows

- **A ship's windows** show the planet's sky, sun, moons, ring and giant, at the planet's time of day (`Rides` sends
  `PlanetDays.shownTime`; `RideSky` draws the planet's own sky).
- **The Deep** draws the same moons and ring round the planet's ball (`Deep.write` sends them as `Heavens`).

## Multiplayer

Every player on a planet sees the same sky and stands in the same light: it comes from the recipe and the world's
time, with no state for any player. Sleeping needs everyone on that planet and moves that planet only. The sky and
the day are not a setting.

## Pictures

The pictures here are from `tools/planet-samples/SkyShots.java`, a stand-in renderer that uses the same numbers as
the game (`PlanetHeavens`, `PlanetClock`): `./gradlew compileJava && java -cp build/classes/java/main tools/planet-samples/SkyShots.java docs`.
The game draws the sun as its own square picture; the soft glow round it in these pictures is the stand-in's.

![A blue giant's small sun](planet-sky-blue-giant.png)

## Known limits

- A ring casts no shadow and takes none from the planet.
- With the game rule `doDaylightCycle` off, planets' suns still turn: their time comes from the game time.
- `playersSleepingPercentage` under 100 still wakes everyone on a planet once enough sleep, but its night passes only
  when everyone there is asleep.
