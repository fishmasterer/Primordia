# Planets made while the server runs

A running server can gain a planet that is in no data pack: it is built from a recipe, a ship flies there, and it can be
let go again. The planets of every star without a planet file work this way.

**True runtime dimensions: yes.** The fallback (spare dimensions declared in the data pack) was not needed and is not
built. It takes no mixins, no new library and a few lines of access transformer.

One thing is not proven yet: no real game client has visited one. What a client sees, below, is from reading the
game's code and from mock players.

## What was built

| Piece | Where | What it does |
|---|---|---|
| `PlanetId`, `PlanetRecipe` | `core/galaxy` | A planet's address and everything it is made from. No Minecraft imports |
| `TestPlanets.MOON` | `core/galaxy` | The one hand-written recipe: a cratered moon |
| `PlanetGround` | `neoforge/worldgen` | Builds the generator (noise settings, biome source, surface) in code from a recipe |
| `PlanetLevel` | `neoforge/worldgen` | A `ServerLevel` whose seed is its recipe's, not the world's |
| `RuntimePlanets` | `neoforge/worldgen` | `make`, `open`, `unload`, `prune`, `drop`, and `level` |
| `PlanetFiles` | `neoforge/worldgen` | Prune and delete, on a closed planet's files |
| `StarPlanets`, `PlanetLives`, `PlanetOres`, `PlanetSky` | `core/galaxy` | A star's planets from its stubs: ground (from `PlanetRoller`), life, ores, colours |
| `Landings` | `neoforge/voyage` | Rolls a star's planets off the server thread, reads them from orbit, opens one to land on |
| `PlanetChanges` | `neoforge/worldgen` | Marks the chunks people have changed, for prune |
| `PlanetAir`, `PlanetSkies` | `neoforge/worldgen`, `client` | Give each client the colours of the planet it is on |
| `RuntimePlanetData` | world data `primordia_runtime_planets` | Every planet's whole recipe |
| `Seas` | world data `primordia_seas` | How high the sea stands in each chunk of a planet with one (`docs/colonies.md`, "Water") |

Two things differ from the brief. `PlanetRecipe` also holds a name and the shape of the plain ground (height, swell,
hills, roughness), since the generator needs both. And prune also keeps a chunk that holds an entity other than a
wild creature, so a parked ship or a pet is never thrown away.

**Commands** (op): `/primordia space planet test` makes the test planet and takes you there, by the ordinary jump if you
are at the helm of your ship and on foot if not. From the console it only opens the planet. `... unload`, `... prune`
and `... drop` do the rest.

## How it works

- **Opening.** The level is constructed as `MinecraftServer.createLevels` does it, put in the server's level map
  (`forgeGetWorldMap`, then `markWorldsDirty`, both NeoForge's own), tied to the overworld's border, and announced
  with `LevelEvent.Load`.
- **The seed.** Every noise must be a registered one, and a registry can't be added to on a running server. So planets
  share Hush's four noises, and `PlanetLevel.getSeed` gives the recipe's seed. That one number makes the ground differ.
- **Closing.** After 30 seconds with nobody there, the planet lets go of its chunks, waits for them to finish and
  save, then closes. Force-loaded chunks keep it open, unless it is told to close.
- **Restart.** A planet stays closed until someone needs it. A player whose save says they are on one has it opened
  as they log in, before the game places them. If the planet has been dropped, they are sent home.
- **Prune.** Works on the closed planet's region files, off the server thread. It removes chunks nobody has changed or
  claimed and that hold nothing but wild creatures. If none are kept the folder goes; the recipe stays. It runs by
  itself when a planet closes, at most once a game day for each planet.
- **The cap.** `openPlanets` in the server config is how many may be open at once. Left at 6, it grows by itself with the server's memory (`PlanetRoom`): one for each 128 MB past 2 GB at view distance 10, up to 16, and fewer where players see farther. Any other number is exact. A landing on one
  more is refused and the pilot stays on the map. Planets standing empty are told to close at once, so the next try may
  find room. Logging in or coming back to life on a planet is never refused.
- **Drop.** Sends everyone home, forgets the recipe and deletes the folder. Refused while anyone has a claim there.

Code that may name a closed planet must ask `RuntimePlanets.level(server, key)`, not `server.getLevel(key)`. `Jumps`
and the Landing Beacon's respawn do.

## Landing on a star's planet

1. When a pilot opens the map or hops, `Landings` rolls the planets of the star they are at, on a background thread, and
   sends what each shows from orbit: kind, gravity, hazards against the pilot's body, sea, life and colours.
   Nothing is saved.
2. Jump calls `Landings.open`. The star must be charted and in the drive's range. The recipe is saved now, and never
   rolled again, so a later version that rolls differently does not change a planet someone has landed on.
3. The rest is the ordinary jump: ship, riders, cargo, Landing Beacon. From orbit it costs no energy.

With ships flying in space (`spaceFlight`, [the-deep.md](the-deep.md)) step 2 is a ship flying into the planet:
`Landings.register` hands `open` and `prepare` to the Deep through `Grounds.Hook`. A warp rolls its star's planets while
it charges. The Deep names and colours each ball from the same roll as the map, so a planet looks the same in both.

A planet's id is `primordia:galaxy/<star address>/<index>`. Other code that lands ships should call `Landings.open(pilot,
star, index)`; the refusal it returns is a `Notify` key.

**Landing pays no DNA.** The brief asked for a small reward on the first ten. Badges took that place, so there is one
source of it. The firsts (landed, species, apex) are recorded as they are for the story planets, and badges count them.

## Life

About four planets in ten are dead: their biome has no spawns and no habitat. The rest take one of the six part families
the story planets brought (`PlanetFamily`), one whose parts cover the planet's hazard if any does, and two to four of
its habitat's niches. The creatures are designed from the planet's own seed, so two Mycel planets have different ones.
One in four planets with life has an apex at a lair 160 to 320 blocks from the first pad. There is no Waymark on a
generated planet; the Survey Lens points to the lair instead.

Heat, cold, pressure and dark are dealt too ([Generated planets](generated-planets.md#character)), before life, so
a planet with one of them takes the family that keeps it off. A planet somebody has landed on keeps the hazards it had.

## Character on planets kept from before

The recipe keeps its character (`runtime_planets` v2). A recipe saved before there were characters has none, and with
`upgradeSavedPlanets` on (the default) it is given one the first time it opens, once, on the server thread while its
files are still closed (`RuntimePlanets.upgraded`, `Landings.upgrade`): the people, day, sky and weather its star would
deal it today, fitted to the ground it has, but never a standing sun (a locked day becomes a turning one of the home world's length). Its hazards, grade, giant and ecology stay `PlanetCharacter.none`'s, and its
ground, sites and life never change. A people's place within 64 blocks of a claim, a colony or a chunk `PlanetChanges`
marked (read from the closed planet's files) is left out; with none left the planet is wild. If its star's planets are
still being rolled the planet opens as it was and is given its character the next time it opens. A character that doesn't read (a later version's, or a broken file) is logged and dropped, never the planet: the recipe loads with none.

## Sky, fog and water

Colours belong to a biome, and a client learns its biomes at login. A client is only ever in one world, so on
arrival the server sends the planet's colours, region by region ([Generated planets](generated-planets.md#regions)), and
the client puts them in its own copies of the planet's biomes. The game blends one region's air into the next. A planet with no air has its own dimension type, with no clouds.

A generated planet's own day, sun, moons, ring and giant are in [A planet's sky and day](planet-sky.md): its sun goes
by the planet's own time of day (`PlanetLevel.getTimeOfDay`), while `getDayTime`, and so every timer, stays the
world's. The planet's sky is drawn by the `primordia:planet` and `primordia:airless` sky effects, from a small message
(`PlanetSkyMsg`) sent on arrival. Both planet dimension types (`planet_air`, `planet_airless`) are `natural`, so beds
work there. That reaches every planet on those types, story planets among them: they gain working beds, clocks and
compasses too, and a nether portal lit on one of them can now spawn zombified piglins, as in the overworld.
Creatures keep the planet's hours (`PlanetDays.hours`): herds' rhythms, which species come out at which time of day,
and their looks by night.

## Ores

`PlanetOresFeature` lays iron, copper, coal or redstone, and one or two of gold, lapis, diamond and emerald. Which ones,
and where, comes from the planet's seed. A vein stops at its chunk's edge.

## What counts as a change

Each chunk of a generated planet carries a mark, saved inside the chunk itself, so the two can't disagree after a crash.
(The brief asked for a separate world file for each planet.) The mark is set by any block change that someone or
something they own caused, including an explosion or a machine. It is not set by what the planet does by itself: water
finding its level, leaves falling, sand settling, grass spreading, wild creatures, or the ground turning with a
colony's climate (`PlanetChanges.byItself`). If a change someone made spreads into
the next chunk (a dam broken, lava let out), that chunk is kept too. A mark is never taken off, so a chunk where someone
broke a block and put it back is kept.

Chunks saved before there were marks go by the old rule: kept if anyone spent time near them.

## The rule prune puts on later phases

**A planet's biome may only place features that stay inside their own chunk.** Vanilla ores and geodes spill into the
chunks next door. If a chunk is pruned and its neighbour kept, the neighbour's spill does not come back, so the ground
would differ. The `rolled_*` biomes place only `stamp_paint` (which lays rocks and plants too) and `planet_ores`, and
both hold to this.

## What each side sees

- **Dedicated server.** One more dimension: it ticks, saves and shows in `/execute in` like any other. Its files are in
  `dimensions/primordia/galaxy/<star>/<index>/`. Saving and stopping need nothing special.
- **A client with Primordia.** No relog, from the code: the game sends a dimension's key, type and seed with every
  change of dimension, and the client builds its world from those. The type and biome must already be known to the
  client, so they come from the data pack, one of each per archetype. A small message (`PlanetListed`) keeps the
  client's list of dimensions right for command suggestions.
- **A client without Primordia.** It can't join a Primordia server at all, because of the mod's blocks and items.
  Nothing about runtime planets needs the mod on the client beyond that.

## Measured

`./gradlew runGameTestServer -PplanetProbe`, on the cloud container (Java 21, 22 December 2026), four planets at once:

| | |
|---|---|
| An open planet with no chunks | 0.4 MB |
| With 441 chunks loaded round the landing (one player at view distance 10) | 109 MB |
| Making a chunk, one at a time | 23 ms |
| Closing all four, 441 chunks each | 139 ticks |
| Levels still in memory once closed | 0 of 4 |
| Kept by a prune after a landing where nobody touched anything | 0 chunks of 1,949 (140 before chunks were marked) |
| The same after a quick flight of 320 blocks | 0 of 2,900 (194 before) |

`-PplanetProbe=crowd` (23 December 2026): living planets of the galaxy with a player on each, one server thread, a 4 GB heap. A
tick has 50 ms. The game test server spawns no wildlife, so on a real one a tick takes longer than this.

| Planets, view distance | Tick, mean | Tick, 95% | Memory on top |
|---|---|---|---|
| 1, 10 | 0.6 ms | 0.9 ms | 111 MB |
| 6, 10 | 3.6 ms | 7.1 ms | 601 MB |
| 16, 10 | 14.5 ms | 18.6 ms | 1,592 MB |
| 6, 6 | 1.9 ms | 5.4 ms | 420 MB |
| 16, 6 | 6.3 ms | 15.1 ms | 1,027 MB |

So a planet costs what its chunks cost, and an empty one costs almost nothing. The same command run a second time
checks a real restart: the server was stopped with a planet open, and on the next start its recipe, a placed block and
the fingerprint of a whole chunk were the same.

## Nether portals

The design says a portal lit on a planet leads to the Nether, and from there to the overworld. Half of that is wrong.

- **A portal can't be lit on a planet.** `BaseFireBlock.inPortalDimension` allows only the overworld and the Nether. A
  game test lights a good frame on a planet and gets only fire. This holds for the story planets too.
- **If one were there anyway,** `NetherPortalBlock.getPortalDestination` sends anything outside the Nether to the
  Nether, and anything in the Nether to the overworld. From code reading, not a test. So the design's route is right
  once a portal is lit, and it is one way: the Nether never leads back to the planet.

To have portals on planets we would have to light them ourselves. That is a design choice for a later phase.

## Libraries looked at

Our own code was chosen: it is small, it needs no mixins, and neither library offers prune.

| | Infiniverse | DynamicDimensions (Team Galacticraft) |
|---|---|---|
| Licence | MIT (its CurseForge page) | MIT (its `LICENSE` file) |
| Build for 1.21.1 | 2.0.1.0, published for 1.21 in June 2024; not tried on 1.21.1 | Its `minecraft/1.21` branch is version 0.10.0 for 1.21.1 and NeoForge 21.1; its Maven listing could not be read |
| After a restart | Kept in the level file and loaded at start | Left to the mod using it |
| Unload without deleting | Yes, but the dimension is then forgotten until it is made again | Yes |

Infiniverse's source was read: it opens a level by the same steps as ours, but always with the overworld's seed, which
would make every planet's noise the same. DynamicDimensions' source was not read. Nothing in our code is taken from
either.

## Known limits

- **Outposts on a closed planet** are not opened for their daily work. Nothing stops a town founding one on a
  generated planet, so the colonies phase has to settle this.
- **Level data is home's.** Every planet's level data is derived from the overworld's. A planet's own day and weather
  are worked out on top of it instead (`PlanetDays`, `PlanetWeathers`, [A planet's sky, day and weather](planet-sky.md)):
  `PlanetLevel` answers for its own light, rain and thunder, so the overworld's rain never reaches a planet.
- **A respawn point on a closed planet** is opened when its owner dies, but not when they leave the End by its exit
  portal. They come out at the overworld's spawn instead. The respawn point itself is kept. From code reading.
- **Opening a planet while it is being pruned** makes the prune stop at the end of the region file it is on, and the
  server waits for that. What was pruned stays pruned.
- **Force-loaded chunks** hold a planet open but do not open it after a restart; a visit does.
- **An unknown block id** in a recipe becomes stone, as in the story planets' scripts.
- **A crash before the first save** can leave a new planet's folder with no recipe in the world data. A planet made at
  that address later picks those chunks up. That is right for a star that rolls the same recipe again, and it means a
  lost recipe file does not cost anyone their buildings.
- **A dropped planet's Landing Beacons** stay in the voyage records. They lead nowhere and do no harm.

## Also changed

`Jumps` tried once, three ticks after a jump, to seat the riders in the new ship, and gave up if the ground there was
still being made. On a planet nobody had visited that left the pilot falling beside their ship. It now keeps trying for
ten seconds. This applies to the story planets as well.

## Tests

`RuntimePlanetGameTests` (made from its recipe; closes and comes back; pruned chunks regrow the same beside kept ones;
two planets of one archetype differ; a dead one spawns nothing and each family has a place to live; the seventh is
refused), `TownGameTests.aPilotLandsOnAPlanetOfAnOrdinaryStar` (hop, scan, land, survey, home),
`TownGameTests.aPilotJumpsToAPlanetMadeWhileTheServerRuns` (ship, pilot, passenger and cargo, there and back), and
`VoyageTests.generatedPlanets` and `GalaxyTests` (planets and life from a star).
